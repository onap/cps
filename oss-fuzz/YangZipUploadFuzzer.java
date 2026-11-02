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

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import org.onap.cps.api.exceptions.CpsException;
import org.onap.cps.rest.utils.MultipartFileUtil;
import org.springframework.web.multipart.MultipartFile;

/**
 * Fuzz test for the YANG zip upload of the CPS admin REST interface.
 * Jazzer calls fuzzerTestOneInput many times, each time with different bytes.
 * The bytes are given to CPS as the content of an uploaded '.zip' file.
 * A CpsException is the expected way for CPS to reject bad input.
 * Any other exception, a hang or running out of memory is reported by Jazzer as a finding.
 */
public class YangZipUploadFuzzer {

    /**
     * Fuzz entry point that Jazzer calls for every generated input.
     *
     * @param data the fuzzed bytes, used as the uploaded file content
     */
    public static void fuzzerTestOneInput(final byte[] data) {
        final MultipartFile uploadedFile = new FuzzedZipFile(data);
        try {
            MultipartFileUtil.extractYangResourcesMap(uploadedFile);
        } catch (final CpsException expectedRejection) {
            // CPS rejected the input in a controlled way. This is not a bug.
        }
    }

    /**
     * Minimal in-memory upload. It replaces the MockMultipartFile from spring-test,
     * which is not on the runtime classpath of cps-rest.
     */
    private static class FuzzedZipFile implements MultipartFile {

        private final byte[] content;

        FuzzedZipFile(final byte[] content) {
            this.content = content;
        }

        @Override
        public String getName() {
            return "file";
        }

        @Override
        public String getOriginalFilename() {
            return "fuzz.zip";
        }

        @Override
        public String getContentType() {
            return "application/zip";
        }

        @Override
        public boolean isEmpty() {
            return content.length == 0;
        }

        @Override
        public long getSize() {
            return content.length;
        }

        @Override
        public byte[] getBytes() {
            return content;
        }

        @Override
        public InputStream getInputStream() {
            return new ByteArrayInputStream(content);
        }

        @Override
        public void transferTo(final File destination) {
            throw new UnsupportedOperationException("Not needed for fuzzing");
        }
    }
}
