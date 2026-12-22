/*
 *  ============LICENSE_START=======================================================
 *  Copyright (C) 2025-2026 Deutsche Telekom AG.
 *  Modifications Copyright (C) 2026 OpenInfra Foundation Europe. All rights reserved.
 *  ================================================================================
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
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

import com.fasterxml.jackson.dataformat.xml.XmlMapper
import org.onap.cps.api.exceptions.DataValidationException
import org.testcontainers.shaded.com.fasterxml.jackson.databind.ObjectWriter
import spock.lang.Specification

class XmlObjectMapperSpec extends Specification {

    def objectUnderTest = new XmlObjectMapper()

    def 'Map a structured object to Xml'() {
        given: 'an object model'
            def object = [bookstore: [['bookstore-name': 'Chapters',categories: [code: '1', name: 'SciFi']]]]
            def expectedResult = '<stores><bookstore><bookstore-name>Chapters</bookstore-name><categories><code>1</code><name>SciFi</name></categories></bookstore></stores>'
        when: 'the object is mapped to string'
            def result = objectUnderTest.asXmlString(object, "stores")
        then: 'the result is a valid xml string'
            assert result == expectedResult
    }

    def 'Map a structured object with exception during mapping.'() {
        given: 'some object'
            def object = new Object();
        and: 'the XmlMapper chain throws an exception'
            def spiedXmlMapper = Spy(XmlMapper)
            def writer = Mock(ObjectWriter)
            spiedXmlMapper.writer() >> writer
            writer.withRootName('stores') >> writer
            writer.writeValueAsString(_) >> { throw new Exception() }
        when: 'attempt to build XML'
            objectUnderTest.asXmlString(object, 'stores')
        then: 'the exception has correct message'
            def thrownException = thrown(DataValidationException)
            assert thrownException.message == 'Data Validation Failed'
    }

    def 'Convert valid XML content to JsonNode'() {
        given: 'a valid XML content'
            def validXmlContent = '<stores><bookstore><bookstore-name>Chapters</bookstore-name></bookstore></stores>'
        when: 'the XML content is converted to JsonNode'
            objectUnderTest.validateXml(validXmlContent)
        then: 'no exception thrown'
            noExceptionThrown()
    }

    def 'Attempt to convert invalid XML.'() {
        given: 'an invalid XML content'
            def invalidXmlContent = '<stores><bookstore><bookstore-name>Chapters</bookstore-name>'
        when: 'the XML content is converted to JsonNode'
            objectUnderTest.validateXml(invalidXmlContent)
        then: 'a DataValidationException is thrown'
            def thrownException = thrown(DataValidationException)
            assert thrownException.message.contains('XML parsing error at line')
    }

    def 'Attempt to convert XML with a malformed attribute (exception without location).'() {
        given: 'XML with a malformed attribute'
            def invalidXmlContent = '<?xml version="1.0" encoding="UTF-8"?><data attrl""v=a><nested>text</nested></data>'
        when: 'the XML content is validated'
            objectUnderTest.validateXml(invalidXmlContent)
        then: 'a DataValidationException is thrown without line and column'
            def thrownException = thrown(DataValidationException)
            assert thrownException.message == 'XML parsing error'
    }

    def 'Attempt to validate XML with only a newline and a tilde (exception without location).'() {
        when: 'the smallest XML input found by the fuzzer is validated'
            objectUnderTest.validateXml('\n~')
        then: 'a DataValidationException is thrown without line and column'
            def thrownException = thrown(DataValidationException)
            assert thrownException.message == 'XML parsing error'
    }

    def 'Attempt to convert XML with a malformed attribute to class object (exception without location).'() {
        given: 'XML with a malformed attribute'
            def invalidXmlContent = '<?xml version="1.0" encoding="UTF-8"?><data attrl""v=a><nested>text</nested></data>'
        when: 'an attempt to convert XML content to the target class type'
            objectUnderTest.convertToXmlArray(invalidXmlContent, Map)
        then: 'a DataValidationException is thrown without line and column'
            def thrownException = thrown(DataValidationException)
            assert thrownException.message == 'XML parsing error'
    }

    def 'Attempt to convert invalid XML to class object of specific class type T'() {
        given: 'An invalid XML string'
            def xmlContent = '<key>value1</key><key>value2</key>'
        when: 'an attempt to convert XML content to the target class type'
            objectUnderTest.convertToXmlArray(xmlContent, Map)
        then: 'a DataValidationException is thrown'
            def thrown = thrown(DataValidationException)
            assert thrown.message.contains('XML parsing error at line: 1, column: 20')
    }
}
