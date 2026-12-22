/*
 *  ============LICENSE_START=======================================================
 *  Copyright (C) 2026 OpenInfra Foundation Europe. All rights reserved.
 *  ================================================================================
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 *
 *  SPDX-License-Identifier: Apache-2.0
 *  ============LICENSE_END=========================================================
 */

package org.onap.cps.utils;

import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonProcessingException;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ParsingErrorMessages {

    /**
     * Creates the message for a parsing error. Some Jackson exceptions (for example a nesting depth violation)
     * have no location, in that case the line and column are left out.
     *
     * @param dataFormat              the data format that failed to parse, for example 'JSON' or 'XML'
     * @param jsonProcessingException the Jackson exception
     * @return message with the line and column when they are available
     */
    static String forJsonProcessingException(final String dataFormat,
                                             final JsonProcessingException jsonProcessingException) {
        final JsonLocation jsonLocation = jsonProcessingException.getLocation();
        if (jsonLocation == null) {
            return dataFormat + " parsing error";
        }
        return dataFormat + " parsing error at line: " + jsonLocation.getLineNr()
            + ", column: " + jsonLocation.getColumnNr();
    }
}
