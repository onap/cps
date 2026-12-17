/*
 *  ============LICENSE_START=======================================================
 *  Copyright (C) 2020-2021 Pantheon.tech
 *  Modifications Copyright (C) 2020-2026 OpenInfra Foundation Europe.
 *  Modifications Copyright (C) 2021 Bell Canada.
 *  Modifications Copyright (C) 2022 Deutsche Telekom AG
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

package org.onap.cps.yang

import org.onap.cps.TestUtils
import org.onap.cps.api.exceptions.ModelValidationException
import org.opendaylight.yangtools.yang.common.Revision
import org.opendaylight.yangtools.yang.model.api.source.SourceIdentifier
import spock.lang.Specification

class YangTextSchemaSourceSetBuilderSpec extends Specification {

    def 'Building a valid YangTextSchemaSourceSet using #filenameCase filename.'() {
        given: 'a yang model (file)'
            def yangResourceNameToContent = [filename: TestUtils.getResourceFileContent('bookstore.yang')]
        when: 'the content is parsed'
            def result = YangTextSchemaSourceSetBuilder.of(yangResourceNameToContent).schemaContext()
        then: 'it can be validated successfully'
            YangTextSchemaSourceSetBuilder.validate(yangResourceNameToContent)
        and: 'the result contains 1 module of the correct name and revision'
            result.modules.size() == 1
            def optionalModule = result.findModule('stores', Revision.of('2020-09-15'))
            optionalModule.isPresent()
        where:
            filenameCase           | filename
            'generic'              | 'bookstore'
            'RFC-6020 recommended' | 'bookstore-test@2020-09-15.YANG'
    }

    def 'Building YangTextSchemaSourceSet error case: #description.'() {
        given: 'a file with #description'
            def yangResourceNameToContent = TestUtils.getYangResourcesAsMap(filename)
        when: 'the content is parsed'
            YangTextSchemaSourceSetBuilder.of(yangResourceNameToContent)
        then: 'an exception is thrown'
            thrown(expectedException)
        where: 'the following parameters are used'
            filename                      | description            || expectedException
            'invalid.yang'                | 'invalid content'      || ModelValidationException
            'invalid-empty.yang'          | 'no valid content'     || ModelValidationException
            'invalid-missing-import.yang' | 'no dependency module' || ModelValidationException
    }

    def 'Building YangTextSchemaSourceSet with invalid resource name: #description.'() {
        when: 'a schema source set is built using the invalid resource name'
            YangTextSchemaSourceSetBuilder.of([(resourceName): 'some content'])
        then: 'a model validation exception is thrown'
            def exception = thrown(ModelValidationException)
        and: 'the details name the invalid resource'
            assert exception.details.contains(resourceName)
        where: 'the following resource names are used'
            resourceName           | description
            'my model.yang'        | 'name with a space'
            'bad$name.yang'        | 'name with a special character'
            'test@2020-13-45.yang' | 'name with invalid revision date'
    }

    def 'Convert yang source to a YangTextSchemaSource.'() {
        given: 'a yang source text'
            def yangSourceText = TestUtils.getResourceFileContent('bookstore.yang')
        and: 'a source identifier'
            def sourceIdentifier = new SourceIdentifier('bookstore')
        when: 'convert it to a YangTextSchemaSource'
            def result = YangTextSchemaSourceSetBuilder.getYangTextSource(yangSourceText, sourceIdentifier)
        then: 'the converted object has correct source identifier'
            assert result.sourceId().name().getLocalName() == 'bookstore'
        and: 'the result can be read as an input stream'
            assert result.read() != null
    }
}
