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

class ParsingErrorMessagesSpec extends Specification {

    def 'Parsing error message with location.'() {
        given: 'a json processing exception with a location'
            def jsonProcessingException = new JsonProcessingException('some problem', new JsonLocation(null, 0, 3, 7))
        when: 'an error message is created for the exception'
            def result = ParsingErrorMessages.forJsonProcessingException('JSON', jsonProcessingException)
        then: 'the message contains the line and column'
            assert result == 'JSON parsing error at line: 3, column: 7'
    }

    def 'Parsing error message without location.'() {
        given: 'a json processing exception without a location'
            def jsonProcessingException = new JsonProcessingException('some problem')
        when: 'an error message is created for the exception'
            def result = ParsingErrorMessages.forJsonProcessingException('XML', jsonProcessingException)
        then: 'the message does not contain line and column'
            assert result == 'XML parsing error'
    }
}
