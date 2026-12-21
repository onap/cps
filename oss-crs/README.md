# OSS-CRS setup for CPS

This folder holds what you need to generate new CPS fuzz tests with
[OSS-CRS](https://github.com/ossf/oss-crs) and the `crs-harness-gen-claude-code` CRS
(an AI agent based on Claude Code).
The fuzz project itself is in [`../oss-fuzz`](../oss-fuzz).

This folder is not inside `oss-fuzz/` on purpose: the fuzz project Dockerfile copies that whole
folder into the image, and the agent would then see these files.

## Files

| File | Purpose |
|---|---|
| `crs-harness-gen-claude-code.patch` | Our changes to the CRS. Apply them to a clone of the CRS (see below). |
| `cps-harness-gen.yaml` | OSS-CRS compose file for CPS (CRS from a local path, model, resources, LiteLLM). |
| `cps-litellm-config.yaml` | LiteLLM model list used by the compose file. The API key comes from the environment. |

## What the patch changes, and why

1. **JVM section in the agent prompt** (`agents/sections/workflow_harness.md`).
   The original prompt is written for C/C++ projects. The new section tells the agent how to
   choose targets in a Java service (start from the REST interfaces), how to write a Jazzer
   harness, which exceptions to catch, and to read `oss-fuzz/FUZZING.md` first.
   With this section the agent chose clearly better, CPS-specific targets.
2. **Newer Claude Code version** (`oss-crs/docker-bake.hcl` and `oss-crs/base.Dockerfile`).
   The CRS installs Claude Code 2.1.92. Current models (for example `claude-opus-5-5`) need
   2.1.280 or newer. The version that counts is the one in `docker-bake.hcl`; the value in
   `base.Dockerfile` is overridden. The patch sets 2.1.337 in both and switches off the
   auto-updater, so the version stays fixed.

The patch applies to CRS commit `c18a23ff5319182b27ff4aa87058396a5843996b`.
We tested it with OSS-CRS commit `39592dc`.
We reported both problems as feedback to the OSS-CRS project. When the CRS contains these
changes, this patch is no longer needed.

## Prerequisites

- Linux, or WSL 2 on Windows, with Docker (Docker Desktop with WSL integration on Windows).
- About 8 CPU cores and 24 GB of memory for Docker.
- Git, Python 3 and [`uv`](https://docs.astral.sh/uv/).
- An Anthropic API key. One generation run costs about 2 to 3 USD.
- OSS-Fuzz set up for CPS, see [`../oss-fuzz/README.md`](../oss-fuzz/README.md).

## Steps

```bash
# 1. Get OSS-CRS and the CRS, and apply our patch to the CRS.
git clone https://github.com/ossf/oss-crs.git ~/git/oss-crs
git clone https://github.com/Team-Atlanta/crs-harness-gen-claude-code ~/git/crs-harness-gen-claude-code
cd ~/git/crs-harness-gen-claude-code
git checkout c18a23ff5319182b27ff4aa87058396a5843996b
git apply <cps-checkout>/oss-crs/crs-harness-gen-claude-code.patch

# 2. Copy the compose file and the LiteLLM config into OSS-CRS.
#    Then set local_path in cps-harness-gen.yaml to your CRS clone (CHANGE_ME).
cp <cps-checkout>/oss-crs/cps-harness-gen.yaml <cps-checkout>/oss-crs/cps-litellm-config.yaml ~/git/oss-crs/

# 3. Make a new OSS-Fuzz project for this run, from the CPS fuzz project.
mkdir -p ~/git/oss-fuzz/projects/cps-gen
cp -r <cps-checkout>/oss-fuzz/. ~/git/oss-fuzz/projects/cps-gen/

# 4. Build the CRS images.
cd ~/git/oss-crs
uv run oss-crs prepare --compose-file ./cps-harness-gen.yaml

# 5. Check the Claude Code version in the base image. It must be 2.1.337.
docker run --rm claude-code-base:latest claude --version

# 6. Build the target project.
uv run oss-crs build-target --compose-file ./cps-harness-gen.yaml --fuzz-proj-path ~/git/oss-fuzz/projects/cps-gen

# 7. Set the API key (input is hidden, and it is not stored in the shell history).
read -rs ANTHROPIC_API_KEY && export ANTHROPIC_API_KEY

# 8. Run the agent. This takes about 10 to 15 minutes.
uv run oss-crs run --compose-file ./cps-harness-gen.yaml --fuzz-proj-path ~/git/oss-fuzz/projects/cps-gen --run-id cps-gen-1 --timeout 4500
```

## Check the result

OSS-CRS reports **Success** even when every call to the model failed. Always check the agent log
in the run folder (the run ID gets a random suffix, for example `cps-gen-1-1ab923`):

```bash
grep -o '"claude_code_version":"[^"]*"' <run-folder>/.../agent/claude_stdout.log | sort -u
grep -o '"is_error":[a-z]*' <run-folder>/.../agent/claude_stdout.log | sort | uniq -c
```

The new fuzz project is in `SUBMIT_DIR/.../harnesses/<project>/fuzz-proj/`.
Review each new harness before you copy it into `../oss-fuzz`, and add a note in
`../oss-fuzz/README.md` that it was generated.

## Known problems

- **Old Claude Code version after `prepare`** (step 5 shows 2.1.92):
  `prepare` first tries to pull the base image from the registry and uses a local image with the
  same tag if there is one. Remove the old image and the cached CRS copy, then run `prepare` again:
  ```bash
  docker rmi claude-code-base:latest ghcr.io/team-atlanta/claude-code-base:1.0.0 ghcr.io/team-atlanta/claude-code-base:latest
  rm -rf ~/git/oss-crs/.oss-crs-workdir/crs_compose/crs_src/crs-harness-gen-claude-code
  ```
- **`ANTHROPIC_API_KEY` not set**: the key is set per shell. Do step 7 again in a new shell.
  OSS-CRS only checks that the key is set, not that it is valid. A run that ends after a few
  seconds usually means an invalid key (look for `401` in `claude_stdout.log`).
