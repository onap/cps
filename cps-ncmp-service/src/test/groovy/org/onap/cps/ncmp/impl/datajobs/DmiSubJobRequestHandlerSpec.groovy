/*
 *  ============LICENSE_START=======================================================
 *  Copyright (C) 2024-2026 OpenInfra Foundation Europe. All rights reserved.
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


package org.onap.cps.ncmp.impl.datajobs

import com.fasterxml.jackson.databind.ObjectMapper
import org.onap.cps.ncmp.api.data.models.OperationType
import org.onap.cps.ncmp.api.datajobs.models.DataJobMetadata
import org.onap.cps.ncmp.api.datajobs.models.DmiWriteOperation
import org.onap.cps.ncmp.api.datajobs.models.ProducerKey
import org.onap.cps.ncmp.api.exceptions.ServerNcmpException
import org.onap.cps.ncmp.impl.dmi.DmiServiceAuthenticationProperties
import org.onap.cps.ncmp.impl.dmi.DmiRestClient
import org.onap.cps.ncmp.impl.models.RequiredDmiService
import org.onap.cps.ncmp.impl.utils.http.UrlTemplateParameters
import org.onap.cps.utils.JsonObjectMapper
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import spock.lang.Specification

class DmiSubJobRequestHandlerSpec extends Specification {

    def mockDmiRestClient = Mock(DmiRestClient)
    def jsonObjectMapper = new JsonObjectMapper(new ObjectMapper())
    def mockDmiServiceAuthenticationProperties = Mock(DmiServiceAuthenticationProperties)
    def objectUnderTest = new DmiSubJobRequestHandler(mockDmiRestClient, mockDmiServiceAuthenticationProperties, jsonObjectMapper)

    def 'Send a sub-job request to the DMI Plugin.'() {
        given: 'a data job id, metadata and a map of producer keys and write operations to create a request'
            def dataJobId = 'some-job-id'
            def dataJobMetadata = new DataJobMetadata('d1', 't1', 't2')
            def dmiWriteOperation = new DmiWriteOperation('p', 'operation', 'tag', null, 'o1')
            def dmiWriteOperationsPerProducerKey = [(new ProducerKey('dmi1', 'prod1')): [dmiWriteOperation]]
            def authorization = 'my authorization header'
        and: 'the dmi rest client will return a response (for the correct parameters)'
            def responseAsKeyValuePairs = [subJobId:'my-sub-job-id']
            def responseEntity = new ResponseEntity<>(responseAsKeyValuePairs, HttpStatus.OK)
            def expectedJson = '{"destination":"d1","dataAcceptType":"t1","dataContentType":"t2","dataProducerId":"prod1","dataJobId":"some-job-id","data":[{"path":"p","op":"operation","moduleSetTag":"tag","value":null,"operationId":"o1"}]}'
            mockDmiRestClient.synchronousPostOperationWithErrorMapping(RequiredDmiService.DATAJOBS_WRITE, _ as UrlTemplateParameters, expectedJson, OperationType.CREATE, authorization) >> responseEntity
        when: 'sending request to DMI invoked'
            objectUnderTest.sendRequestsToDmi(authorization, dataJobId, dataJobMetadata, dmiWriteOperationsPerProducerKey)
        then: 'the result contains the expected sub-job id'
            assert responseEntity.body.get('subJobId') == 'my-sub-job-id'
    }

    def 'Send a sub-job request when the DMI Plugin response has no usable sub-job id.'() {
        given: 'a data job id, metadata and a map of producer keys and write operations to create a request'
            def dataJobMetadata = new DataJobMetadata('d1', 't1', 't2')
            def dmiWriteOperation = new DmiWriteOperation('p', 'operation', 'tag', null, 'o1')
            def dmiWriteOperationsPerProducerKey = [(new ProducerKey('dmi1', 'prod1')): [dmiWriteOperation]]
        and: 'the dmi rest client returns a response without a usable sub-job id'
            mockDmiRestClient.synchronousPostOperationWithErrorMapping(*_) >> new ResponseEntity<>(responseBody, HttpStatus.OK)
        when: 'sending request to DMI invoked'
            objectUnderTest.sendRequestsToDmi('some authorization', 'some-job-id', dataJobMetadata, dmiWriteOperationsPerProducerKey)
        then: 'a server exception is thrown instead of a null pointer exception'
            def exception = thrown(ServerNcmpException)
            assert exception.message == 'DMI plugin did not return a sub job id'
        where: 'the following response bodies are used'
            scenario            | responseBody
            'no body'           | null
            'no sub job id'     | [other: 'value']
    }
}
