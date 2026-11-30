<!--
  ============LICENSE_START=======================================================
   Copyright (C) 2026 OpenInfra Foundation Europe. All rights reserved.
  ================================================================================
  Licensed under the Apache License, Version 2.0 (the "License");
  you may not use this file except in compliance with the License.
  You may obtain a copy of the License at

       http://www.apache.org/licenses/LICENSE-2.0

  Unless required by applicable law or agreed to in writing, software
  distributed under the License is distributed on an "AS IS" BASIS,
  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
  See the License for the specific language governing permissions and
  limitations under the License.

  SPDX-License-Identifier: Apache-2.0
  ============LICENSE_END=========================================================
-->



# provmns-api

This module holds the ProvMnS (3GPP TS28532) model classes that CPS uses.

- `src/main/java`: hand-written classes (`Resource`, `ClassNameIdGetDataNodeSelectorParameter`).
- `src/main/pre-generated-sources`: generated classes. They are committed to git. Do not edit them by hand.

## Regenerating the classes

Do this when `provmns.spec.version` in `pom.xml` changes:

1. Run `./provmns-api/generate.sh` (needs Java 21 and network access to forge.3gpp.org).
2. The script generates all models, then copies only the 12 models that CPS uses to `src/main/pre-generated-sources`.
3. Review and commit the changed files.

To use another model, add its file name to the `copy` list in the `generate-provmns-api` profile in `pom.xml`
and to `.openapi-generator-ignore`.
