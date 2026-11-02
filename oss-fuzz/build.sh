#!/bin/bash -eu
# ============LICENSE_START=======================================================
#  Copyright (C) 2026 OpenInfra Foundation Europe. All rights reserved.
# ================================================================================
#  Licensed under the Apache License, Version 2.0 (the "License");
#  you may not use this file except in compliance with the License.
#  You may obtain a copy of the License at
#
#        http://www.apache.org/licenses/LICENSE-2.0
#
#  Unless required by applicable law or agreed to in writing, software
#  distributed under the License is distributed on an "AS IS" BASIS,
#  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
#  See the License for the specific language governing permissions and
#  limitations under the License.
#
#  SPDX-License-Identifier: Apache-2.0
# ============LICENSE_END=========================================================

# OSS-Fuzz build script for CPS.
# Builds CPS with Maven, then compiles each fuzz harness and writes a runnable
# Jazzer wrapper script for it into $OUT.
# The OSS-Fuzz base images only provide JDK 17. CPS needs JDK 21, so the JDK 21
# from the Dockerfile is used for the build and is also bundled into $OUT for runtime.

JDK_DIR_NAME="open-jdk-21"
export JAVA_HOME="/usr/lib/jvm/java-21-openjdk-amd64"
export PATH="$JAVA_HOME/bin:$PATH"

FUZZ_SRC_DIR="$SRC/cps-oss-fuzz"
CPS_REST_DIR="$SRC/cps/cps-rest"

# 1. Build cps-rest and the modules it depends on. Tests are not needed.
#    The BOMs cps-dependencies and cps-bom are imported by cps-parent. They are not found by -am,
#    so they are listed explicitly. Step 2 needs them in the local Maven repository.
#    -Dexec.skip skips the copyright check script, which needs git committer details.
#    -ntp shows the module progress without the dependency download log.
mvn -B -ntp -DskipTests -Dcheckstyle.skip -Dspotbugs.skip -Djacoco.skip -Dexec.skip \
    -pl cps-dependencies,cps-bom,cps-rest -am install

# 2. Resolve the runtime dependency jars of cps-rest.
mvn -B -q -f "$CPS_REST_DIR/pom.xml" dependency:build-classpath \
    -DincludeScope=runtime -Dmdep.outputFile=/tmp/cps-rest-cp.txt

# 3. Find the cps-rest jar of this build. The version comes from the pom, because a local
#    checkout can contain older cps-rest jars in its target directory.
cps_version="$(mvn -B -q -f "$CPS_REST_DIR/pom.xml" help:evaluate \
    -Dexpression=project.version -DforceStdout)"
cps_rest_jar="$CPS_REST_DIR/target/cps-rest-$cps_version.jar"
if [ ! -f "$cps_rest_jar" ]; then
  echo "cps-rest jar not found: $cps_rest_jar" >&2
  exit 1
fi

# 4. Copy all jars into $OUT and build two classpaths:
#    - BUILD_CLASSPATH uses the paths in $OUT, for javac.
#    - RUNTIME_CLASSPATH uses $this_dir, which the wrapper script sets at runtime.
#    A directory on the classpath does not load the jars inside it, so every jar is listed.
BUILD_CLASSPATH="$JAZZER_API_PATH"
RUNTIME_CLASSPATH='$this_dir'
# The here-string adds the newline that the Maven output file does not have.
# Without it, 'read' returns an error code and the script stops.
dependency_classpath="$(cat /tmp/cps-rest-cp.txt)"
IFS=':' read -r -a dependency_jars <<< "$dependency_classpath"
for jar in "${dependency_jars[@]}" "$cps_rest_jar"; do
  jar_name="$(basename "$jar")"
  cp "$jar" "$OUT/$jar_name"
  BUILD_CLASSPATH="$BUILD_CLASSPATH:$OUT/$jar_name"
  RUNTIME_CLASSPATH="$RUNTIME_CLASSPATH:\$this_dir/$jar_name"
done

# 5. Bundle the JDK 21 runtime, because the OSS-Fuzz runner image only has JDK 17.
#    The Ubuntu JDK uses symbolic links (for example to /etc/java-21-openjdk), so links are
#    followed (--dereference). lib/src.zip is a broken link and jmods is not needed at runtime.
mkdir -p "$OUT/$JDK_DIR_NAME"
tar -C "$JAVA_HOME" --dereference --exclude=./lib/src.zip --exclude=./jmods -cf - . \
    | tar -C "$OUT/$JDK_DIR_NAME" -xf -

# 6. Compile each harness and write its wrapper script.
shopt -s nullglob
harness_sources=("$FUZZ_SRC_DIR"/*Fuzzer.java)
if [ "${#harness_sources[@]}" -eq 0 ]; then
  echo "No *Fuzzer.java harness found in $FUZZ_SRC_DIR" >&2
  exit 1
fi

for harness_src in "${harness_sources[@]}"; do
  harness_name="$(basename "$harness_src" .java)"
  javac --release 21 -cp "$BUILD_CLASSPATH" -d "$OUT" "$harness_src"

  # The comment 'LLVMFuzzerTestOneInput' lets OSS-Fuzz detect the script as a fuzzer.
  cat > "$OUT/$harness_name" <<WRAPPER
#!/bin/bash
# LLVMFuzzerTestOneInput for fuzzer detection.
this_dir=\$(dirname "\$0")
if [[ "\$@" =~ (^| )-runs=[0-9]+(\$| ) ]]; then
  mem_settings='-Xmx1900m:-Xss900k'
else
  mem_settings='-Xmx2048m:-Xss1024k'
fi
JAVA_HOME="\$this_dir/$JDK_DIR_NAME" \\
LD_LIBRARY_PATH="\$this_dir/$JDK_DIR_NAME/lib/server":\$this_dir \\
\$this_dir/jazzer_driver --agent_path=\$this_dir/jazzer_agent_deploy.jar \\
  --cp=$RUNTIME_CLASSPATH \\
  --target_class=$harness_name \\
  --jvm_args="\$mem_settings" \\
  \$@
WRAPPER
  chmod +x "$OUT/$harness_name"
done

# 7. Seed corpus: real example inputs the fuzzer starts from and then mutates.
#    OSS-Fuzz picks up '<harness>_seed_corpus.zip' from $OUT automatically.
#    The repository has no zip files, so each seed is made here: a zip file that contains
#    YANG files from the cps-service tests. Each seed is a valid upload.
YANG_DIR="$SRC/cps/cps-service/src/test/resources"
seed_dir="$(mktemp -d)"
zip -q -j "$seed_dir/bookstore.zip" "$YANG_DIR/bookstore.yang"
zip -q -j "$seed_dir/test-tree.zip" "$YANG_DIR/test-tree.yang"
zip -q -j "$seed_dir/multiple-files.zip" "$YANG_DIR/bookstore.yang" "$YANG_DIR/test-tree.yang"
zip -q -j "$OUT/YangZipUploadFuzzer_seed_corpus.zip" "$seed_dir"/*.zip
