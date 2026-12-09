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

package org.onap.cps.ncmp.rest.controller

import org.onap.cps.ncmp.api.exceptions.ProvMnSException
import org.springframework.http.HttpStatus
import spock.lang.Specification

class ProvMnSRestExceptionHandlerSpec extends Specification {

    def 'Handle a #method ProvMnS exception with status #httpStatus.'() {
        given: 'a ProvMnS exception'
            def provMnSException = new ProvMnSException(method, httpStatus, 'some title', badOp)
        when: 'the exception is handled'
            def result = ProvMnSRestExceptionHandler.handleProvMnsExceptions(provMnSException)
        then: 'the response has the same http status'
            assert result.statusCode == httpStatus
        and: 'the error type is the one mapped for the status'
            assert result.body.type == expectedType
        and: 'the status, title and bad operation are included'
            assert result.body.status == httpStatus.value().toString()
            assert result.body.title == 'some title'
            assert result.body.properties.badOp == badOp
        where: 'the following methods and statuses are used'
            method  | httpStatus                       | badOp || expectedType
            'GET'   | HttpStatus.NOT_FOUND             | null  || 'IE_NOT_FOUND'
            'PUT'   | HttpStatus.BAD_REQUEST           | null  || 'VALIDATION_ERROR'
            'PATCH' | HttpStatus.UNPROCESSABLE_CONTENT | 'add' || 'SERVER_LIMITATION'
    }

    def 'Handle a #method ProvMnS exception with a status that has no specific error type.'() {
        given: 'a ProvMnS exception with a status that is not in the error type mapping'
            def provMnSException = new ProvMnSException(method, HttpStatus.SERVICE_UNAVAILABLE, 'some title', badOp)
        when: 'the exception is handled'
            def result = ProvMnSRestExceptionHandler.handleProvMnsExceptions(provMnSException)
        then: 'the error type falls back to the default instead of null'
            assert result.body.type == 'APPLICATION_LAYER_ERROR'
        and: 'the original http status is kept'
            assert result.statusCode == HttpStatus.SERVICE_UNAVAILABLE
        where: 'all response variants are checked'
            method  | badOp
            'GET'   | null
            'PUT'   | null
            'PATCH' | 'add'
    }

}
