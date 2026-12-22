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

package org.onap.cps.utils

import com.fasterxml.jackson.core.JsonLocation
import com.fasterxml.jackson.core.JsonProcessingException
import spock.lang.Specification

class ParsingErrorMessageUtilSpec extends Specification {

    def 'Build parsing error message with location.'() {
        given: 'an exception with a location'
            def exception = new JsonProcessingException('some problem', new JsonLocation(null, 0, 3, 7))
        expect: 'the message contains the line and column'
            ParsingErrorMessageUtil.buildMessage('JSON', exception) == 'JSON parsing error at line: 3, column: 7'
    }

    def 'Build parsing error message without location.'() {
        given: 'an exception without a location'
            def exception = new JsonProcessingException('some problem')
        expect: 'the message does not contain line and column'
            ParsingErrorMessageUtil.buildMessage('XML', exception) == 'XML parsing error'
    }
}
