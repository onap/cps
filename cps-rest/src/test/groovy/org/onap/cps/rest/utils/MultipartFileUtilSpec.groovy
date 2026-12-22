/*
 *  ============LICENSE_START=======================================================
 *  Copyright (C) 2020 Pantheon.tech
 *  Modifications Copyright (C) 2023-2026 OpenInfra Foundation Europe.
 *  ================================================================================
 *  Licensed under the Apache License, Version 2.0 (the 'License');
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an 'AS IS' BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 *
 *  SPDX-License-Identifier: Apache-2.0
 *  ============LICENSE_END=========================================================
 */

package org.onap.cps.rest.utils

import static org.onap.cps.utils.ContentType.JSON
import static org.onap.cps.utils.ContentType.XML

import com.fasterxml.jackson.databind.ObjectMapper
import org.onap.cps.api.exceptions.CpsException
import org.onap.cps.api.exceptions.DataValidationException
import org.onap.cps.api.exceptions.ModelValidationException
import org.onap.cps.utils.JsonObjectMapper
import org.onap.cps.utils.XmlObjectMapper
import org.springframework.mock.web.MockMultipartFile
import org.springframework.web.multipart.MultipartFile
import spock.lang.Shared
import spock.lang.Specification

import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MultipartFileUtilSpec extends Specification {

    @Shared
    static def NESTED_TOO_DEEP_JSON = '[' * 1001
    @Shared
    static def MALFORMED_ATTRIBUTE_XML = '<?xml version="1.0" encoding="UTF-8"?><data attrl""v=a><nested>text</nested></data>'

    def 'Extract yang resource from yang file.'() {
        given: 'uploaded yang file'
            def multipartFile = new MockMultipartFile('file', 'filename.yang', 'text/plain', 'content'.getBytes())
        when: 'resources are extracted from the file'
            def result = MultipartFileUtil.extractYangResourcesMap(multipartFile)
        then: 'the expected name and content are extracted as result'
            assert result.size() == 1
            assert result.get('filename.yang') == 'content'
    }

    def 'Extract yang resources from zip archive.'() {
        given: 'uploaded zip archive containing 2 yang files and 1 not yang (json) file'
            def multipartFile = ZipTestUtil.yangFilesSetZip()
        when: 'resources are extracted from zip file'
            def result = MultipartFileUtil.extractYangResourcesMap(multipartFile)
        then: 'information from yang files is extracted, not yang file (json) is ignored'
            assert result.size() == 2
            assert result['assembly.yang'] == 'fake assembly content 1\n'
            assert result['component.yang'] == 'fake component content 1\n'
    }

    def 'Extract resources from zip archive having #caseDescriptor.'() {
        when: 'attempt to extract resources from zip file is performed'
            MultipartFileUtil.extractYangResourcesMap(multipartFile)
        then: 'the validation exception is thrown indicating invalid zip file content'
            thrown(ModelValidationException)
        where: 'following cases are tested'
            caseDescriptor                      | multipartFile
            'text files only'                   | ZipTestUtil.noYangFilesZip()
            'multiple yang file with same name' | ZipTestUtil.multipleYangFileSetsZip()
            'a malformed file name'             | multipartZipFileWithMalformedFileName()
    }

    def 'Extract yang resource from a file with invalid filename extension.'() {
        given: 'uploaded file with unsupported (.doc) exception'
            def multipartFile = new MockMultipartFile('file', 'filename.doc', 'text/plain', 'content'.getBytes())
        when: 'attempt to extract resources from the file is performed'
            MultipartFileUtil.extractYangResourcesMap(multipartFile)
        then: 'validation exception is thrown indicating the file type is not supported'
            thrown(ModelValidationException)
    }

    def 'Extract file content with #scenario (exception without location).'() {
        given: 'an uploaded file with the invalid content'
            def multipartFile = new MockMultipartFile('file', 'data', 'text/plain', content.getBytes())
        when: 'attempt to extract the content of the uploaded file'
            MultipartFileUtil.extractFileContent(multipartFile, contentType, new JsonObjectMapper(new ObjectMapper()), new XmlObjectMapper())
        then: 'a DataValidationException is thrown'
            thrown(DataValidationException)
        where: 'following invalid contents are used'
            scenario                  | content                  | contentType
            'JSON nested too deep'    | NESTED_TOO_DEEP_JSON     | JSON
            'XML malformed attribute' | MALFORMED_ATTRIBUTE_XML  | XML
    }

    def 'IOException thrown during yang resources extraction from #fileType file.'() {
        when: 'attempt to extract resources from the file is performed'
            MultipartFileUtil.extractYangResourcesMap(multipartFileForIOException(fileType))
        then: 'CpsException is thrown indicating the internal error occurrence'
            thrown(CpsException)
        where: 'following file types are used'
            fileType << ['YANG', 'ZIP']
    }

    def 'Resource name extension checks, with #scenario.'() {
        expect: 'extension check returns expected result'
            assert MultipartFileUtil.resourceNameEndsWithExtension(resourceName, '.test') == expectedResult
        where: 'following resource names are tested'
            scenario           | resourceName  || expectedResult
            'correct extension'| 'file.test'   || true
            'mixed case'       | 'file.TesT'   || true
            'other extension'  | 'file.other'  || false
            'no extension'     | 'file'        || false
            'null'             | null          || false
    }

    def 'Extract resourcename, with #scenario.'() {
        expect: 'extension check returns expected result'
            assert MultipartFileUtil.extractResourceNameFromPath(path) == expectedResoureName
        where: 'following resource names are tested'
            scenario           | path                || expectedResoureName
            'no folder'        | 'file.test'         || 'file.test'
            'single folder'    | 'folder/file.test'  || 'file.test'
            'multiple folders' | 'f1/f2/file.test'   || 'file.test'
            'with root'        | '/f1/f2/file.test'  || 'file.test'
            'windows notation' | 'c:\\f2\\file.test' || 'file.test'
            'empty path'       | ''                  || ''
            'null path'        | null                || ''
    }

    def multipartZipFileWithMalformedFileName() {
        def byteArrayOutputStream = new ByteArrayOutputStream()
        def zipOutputStream = new ZipOutputStream(byteArrayOutputStream)
        zipOutputStream.putNextEntry(new ZipEntry('a.yang'))
        zipOutputStream.write('some content'.getBytes())
        zipOutputStream.closeEntry()
        zipOutputStream.close()
        def zipBytes = byteArrayOutputStream.toByteArray()
        // The file name starts at byte 30, after the fixed part of the zip local file header.
        // 0xFF is never valid in UTF-8.
        zipBytes[30] = (byte) 0xFF
        return new MockMultipartFile('file', 'TEST.ZIP', 'application/zip', zipBytes)
    }

    def multipartFileForIOException(extension) {
        def multipartFile = Mock(MultipartFile)
        multipartFile.getOriginalFilename() >> 'TEST.' + extension
        multipartFile.getBytes() >> { throw new IOException() }
        multipartFile.getInputStream() >> { throw new IOException() }
        return multipartFile
    }

}
