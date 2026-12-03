/*
 *  ============LICENSE_START=======================================================
 *  Copyright (C) 2023-2026 OpenInfra Foundation Europe. All rights reserved.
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

package org.onap.cps.ncmp.impl.inventory.trustlevel

import com.fasterxml.jackson.databind.ObjectMapper
import io.cloudevents.CloudEvent
import io.cloudevents.core.builder.CloudEventBuilder
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.onap.cps.ncmp.api.inventory.models.TrustLevel
import org.onap.cps.ncmp.events.trustlevel.DeviceTrustLevel
import org.onap.cps.utils.JsonObjectMapper
import org.springframework.boot.test.context.SpringBootTest
import spock.lang.Specification

@SpringBootTest(classes = [ObjectMapper, JsonObjectMapper])
class DeviceTrustLevelMessageConsumerSpec extends Specification {

    def mockTrustLevelManager = Mock(TrustLevelManager)

    def objectUnderTest = new DeviceTrustLevelMessageConsumer(mockTrustLevelManager)
    def objectMapper = new ObjectMapper()
    def jsonObjectMapper = new JsonObjectMapper(objectMapper)

    def 'Consume a trust level event'() {
        given: 'an event from dmi with trust level complete'
            def payload = jsonObjectMapper.convertJsonString('{"data":{"trustLevel": "COMPLETE"}}', DeviceTrustLevel.class)
            def eventFromDmi = createTrustLevelEvent(payload)
        and: 'transformed to a consumer record with a cloud event id (ce_id)'
            def consumerRecord = new ConsumerRecord<String, CloudEvent>('test-device-heartbeat', 0, 0, 'sample-message-key', eventFromDmi)
            consumerRecord.headers().add('ce_id', objectMapper.writeValueAsBytes('ch-1'))
        when: 'the event is consumed'
            objectUnderTest.deviceTrustLevelListener(consumerRecord)
        then: 'cm handles are stored with correct trust level'
            1 * mockTrustLevelManager.updateCmHandleTrustLevel('"ch-1"', TrustLevel.COMPLETE)
    }

    def 'Consume a trust level event with an invalid or missing trust level'() {
        given: 'an event from dmi with a trust level value that is not valid'
            def payload = jsonObjectMapper.convertJsonString(payloadAsJson, DeviceTrustLevel.class)
            def eventFromDmi = createTrustLevelEvent(payload)
        and: 'transformed to a consumer record with a cloud event id (ce_id)'
            def consumerRecord = new ConsumerRecord<String, CloudEvent>('test-device-heartbeat', 0, 0, 'sample-message-key', eventFromDmi)
            consumerRecord.headers().add('ce_id', objectMapper.writeValueAsBytes('ch-1'))
        when: 'the event is consumed'
            objectUnderTest.deviceTrustLevelListener(consumerRecord)
        then: 'the event is skipped without an exception and no trust level is updated'
            noExceptionThrown()
            0 * mockTrustLevelManager.updateCmHandleTrustLevel(*_)
        where: 'the following payloads are used'
            scenario              | payloadAsJson
            'unknown trust level' | '{"data":{"trustLevel": "SOMETHING"}}'
            'no trust level'      | '{"data":{}}'
            'no data'             | '{}'
    }

    def 'Consume a trust level event without a cloud event id'() {
        given: 'an event from dmi with a valid trust level'
            def payload = jsonObjectMapper.convertJsonString('{"data":{"trustLevel": "COMPLETE"}}', DeviceTrustLevel.class)
            def consumerRecord = new ConsumerRecord<String, CloudEvent>('test-device-heartbeat', 0, 0, 'sample-message-key', createTrustLevelEvent(payload))
        when: 'the event is consumed without a ce_id header'
            objectUnderTest.deviceTrustLevelListener(consumerRecord)
        then: 'the event is skipped without an exception'
            noExceptionThrown()
            0 * mockTrustLevelManager.updateCmHandleTrustLevel(*_)
    }

    def createTrustLevelEvent(eventPayload) {
        return CloudEventBuilder.v1().withData(objectMapper.writeValueAsBytes(eventPayload))
            .withId('ch-1')
            .withSource(URI.create('DMI'))
            .withDataSchema(URI.create('test'))
            .withType('org.onap.cps.ncmp.events.trustlevel.DeviceTrustLevel')
            .build()
    }

}
