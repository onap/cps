# OSS-Fuzz project for CPS

This folder uses the OSS-Fuzz project format (`oss-fuzz/projects/<name>`).
OSS-Fuzz and OSS-CRS use it to build and run the CPS fuzz tests.

More information, including how to read the fuzzer output and an example of a finding, is on the wiki:
[CPS Fuzz Testing](https://lf-onap.atlassian.net/wiki/spaces/DW/pages/1476132939/Fuzz+Testing)

## What fuzzing is

A fuzz test (also called a harness) is a small class with one method: `fuzzerTestOneInput(byte[] data)`.
The fuzzing engine (Jazzer for Java) calls this method millions of times, with different bytes each time.
It starts from example inputs (the *seed corpus*), changes them (mutation), and watches which code
lines each input reaches (coverage). An input that reaches new code is kept and mutated further.
The fuzzer reports a *finding* when the code under test:

- throws an exception that the harness does not catch,
- runs too long (hang) or uses too much memory,
- does something dangerous that Jazzer detects (for example path traversal or deserialization).

The harness catches the exceptions that are the normal way to reject bad input.
Everything else is a possible bug.

## Files

| File | Purpose |
|---|---|
| `project.yaml` | Project metadata: language, contacts, fuzzing engine. |
| `Dockerfile` | Build image: Jazzer toolchain, JDK 21, Maven, CPS source. |
| `build.sh` | Builds `cps-rest`, compiles each `*Fuzzer.java`, writes runnable fuzzers into `$OUT`. |
| `YangZipUploadFuzzer.java` | Fuzzes the YANG `.zip` upload of the CPS admin REST interface (`MultipartFileUtil`). |

## Run it locally

Prerequisites: Docker, Python 3 and Git. On Windows, use WSL2.

```bash
git clone https://github.com/google/oss-fuzz
mkdir -p oss-fuzz/projects/cps
cp -r <cps-checkout>/oss-fuzz/. oss-fuzz/projects/cps/
cd oss-fuzz

# 1. Build the Docker build image.
python3 infra/helper.py build_image cps

# 2. Build the fuzzers. Without a path, the CPS source cloned in the Dockerfile is used.
#    Add a path to build a local checkout instead.
python3 infra/helper.py build_fuzzers cps <cps-checkout>

# 3. Check that the fuzzers start and run.
python3 infra/helper.py check_build cps

# 4. Run the fuzz test. Stop it with Ctrl+C.
python3 infra/helper.py run_fuzzer cps YangZipUploadFuzzer
```

The build output is in `build/out/cps/`.
A finding writes a `crash-<hash>` file with the input that caused it.
To replay a finding: `python3 infra/helper.py reproduce cps YangZipUploadFuzzer <crash-file>`.
