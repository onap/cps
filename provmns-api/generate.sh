#!/bin/bash
# ============LICENSE_START=======================================================
#  Copyright (C) 2026 OpenInfra Foundation Europe. All rights reserved.
# ================================================================================
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#        http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.
#
# SPDX-License-Identifier: Apache-2.0
# ============LICENSE_END=========================================================
#
# Regenerates the ProvMnS model sources from the 3GPP TS28532 ProvMnS spec and
# copies the classes that CPS uses to provmns-api/src/main/pre-generated-sources.
# Run this script when the upstream spec version changes, then commit the changed files.
#
# Prerequisites:
#   - Java 21 (the same Java version as the rest of the project)
#   - Network access to forge.3gpp.org
#
# Usage:
#   ./provmns-api/generate.sh

set -e

# Absolute path to this script's directory (provmns-api/)
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# Absolute path to the repo root (parent of provmns-api/)
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"

echo ">>> Cleaning previous build artifacts..."
rm -rf "$SCRIPT_DIR/target"

echo ">>> Generating sources from 3GPP spec and copying the used classes..."
mvn generate-sources -Pgenerate-provmns-api -pl provmns-api -f "$REPO_ROOT/pom.xml"

echo ""
echo ">>> Done. Generated sources are in:"
echo "    provmns-api/src/main/pre-generated-sources"
echo ">>> Review and commit the changed files."
