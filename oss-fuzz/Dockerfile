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

# OSS-Fuzz build-environment image for CPS.
# base-builder-jvm provides the JVM fuzzing toolchain (Jazzer).
FROM gcr.io/oss-fuzz-base/base-builder-jvm:ubuntu-24-04

# The base image only provides JDK 17. CPS needs JDK 21 and Maven to build.
RUN apt-get update && \
    apt-get install -y --no-install-recommends openjdk-21-jdk-headless maven && \
    rm -rf /var/lib/apt/lists/*

# Clone the CPS source into $SRC/cps (OSS-Fuzz convention).
# To build a local checkout instead, OSS-Fuzz tooling can mount it over this directory,
# for example: python infra/helper.py build_fuzzers cps /path/to/local/cps
RUN git clone --depth 1 https://github.com/onap/cps $SRC/cps

# Build cps-rest once while the image is built. This fills the Maven repository (/root/.m2)
# with all dependencies and plugins. Docker caches this layer, so build.sh does not have to
# download them again for every fuzzer build. Keep the Maven options the same as in build.sh.
RUN cd $SRC/cps && \
    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 && \
    mvn -B -ntp -DskipTests -Dcheckstyle.skip -Dspotbugs.skip -Djacoco.skip -Dexec.skip \
        -pl cps-dependencies,cps-bom,cps-rest -am install && \
    mvn -B -q -f cps-rest/pom.xml dependency:build-classpath help:evaluate \
        -DincludeScope=runtime -Dmdep.outputFile=/tmp/cps-rest-cp.txt \
        -Dexpression=project.version -DforceStdout

# Copy this project folder (build script and *Fuzzer.java harnesses) into the image.
COPY build.sh $SRC/
COPY . $SRC/cps-oss-fuzz/

WORKDIR $SRC/cps
