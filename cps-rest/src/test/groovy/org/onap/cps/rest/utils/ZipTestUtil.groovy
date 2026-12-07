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

package org.onap.cps.rest.utils

import org.springframework.mock.web.MockMultipartFile

import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Creates zip archives for tests, so no binary zip files need to be kept in the repository.
 */
class ZipTestUtil {

    private static final def ASSEMBLY_JSON = '{ "module-container": { "name": "module name" } }'

    static MockMultipartFile yangFilesSetZip() {
        return createZipMultipartFile(yangFilesSet('yang-files-set', 1))
    }

    static MockMultipartFile noYangFilesZip() {
        return createZipMultipartFile(['no-yang-files/test1.text': 'content1', 'no-yang-files/test2.test': 'content2'])
    }

    static MockMultipartFile multipleYangFileSetsZip() {
        return createZipMultipartFile(yangFilesSet('yang-files-set', 1) + yangFilesSet('yang-files-set-2', 2))
    }

    private static Map<String, String> yangFilesSet(final String directoryName, final int setNumber) {
        return [(directoryName + '/assembly.json') : ASSEMBLY_JSON,
                (directoryName + '/assembly.yang') : "fake assembly content ${setNumber}\n".toString(),
                (directoryName + '/component.yang'): "fake component content ${setNumber}\n".toString()]
    }

    private static MockMultipartFile createZipMultipartFile(final Map<String, String> entries) {
        return new MockMultipartFile('file', 'test.zip', 'application/zip', createZipBytes(entries))
    }

    private static byte[] createZipBytes(final Map<String, String> entries) {
        def byteArrayOutputStream = new ByteArrayOutputStream()
        def zipOutputStream = new ZipOutputStream(byteArrayOutputStream)
        entries.each { name, content ->
            zipOutputStream.putNextEntry(new ZipEntry(name))
            zipOutputStream.write(content.getBytes('UTF-8'))
            zipOutputStream.closeEntry()
        }
        zipOutputStream.close()
        return byteArrayOutputStream.toByteArray()
    }

}
