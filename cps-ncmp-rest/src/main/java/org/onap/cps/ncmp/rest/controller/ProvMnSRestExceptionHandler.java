/*
 *  ============LICENSE_START=======================================================
 *  Modifications Copyright (C) 2025-2026 OpenInfra Foundation Europe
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

package org.onap.cps.ncmp.rest.controller;

import static org.onap.cps.ncmp.impl.provmns.ParameterHelper.NO_OP;

import java.util.Map;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.onap.cps.ncmp.api.exceptions.ProvMnSException;
import org.onap.cps.ncmp.provmns.model.ErrorResponseDefault;
import org.onap.cps.ncmp.provmns.model.ErrorResponseGet;
import org.onap.cps.ncmp.provmns.model.ErrorResponsePatch;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Exception handler for ProvMnS Controller only.
 */
@Slf4j
@RestControllerAdvice(assignableTypes = {ProvMnSController.class, ProvMnSExtensionsController.class})
@NoArgsConstructor(access = AccessLevel.PACKAGE)
public class ProvMnSRestExceptionHandler {

    private static final String DEFAULT_ERROR_TYPE = "APPLICATION_LAYER_ERROR";

    private static final Map<Integer, String> PROVMNS_ERROR_TYPE_PER_ERROR_CODE = Map.of(
        HttpStatus.BAD_REQUEST.value(), "VALIDATION_ERROR",
        HttpStatus.CONFLICT.value(), DEFAULT_ERROR_TYPE,
        HttpStatus.GATEWAY_TIMEOUT.value(), DEFAULT_ERROR_TYPE,
        HttpStatus.INTERNAL_SERVER_ERROR.value(), DEFAULT_ERROR_TYPE,
        HttpStatus.NOT_ACCEPTABLE.value(), DEFAULT_ERROR_TYPE,
        HttpStatus.NOT_FOUND.value(), "IE_NOT_FOUND",
        HttpStatus.CONTENT_TOO_LARGE.value(), "SERVER_LIMITATION",
        HttpStatus.UNPROCESSABLE_CONTENT.value(), "SERVER_LIMITATION"
    );

    /**
     * Exception handler for ProvMnS exceptions with method-specific error responses.
     *
     * @param provMnSException the ProvMnS exception to handle
     * @return response with appropriate HTTP status and method-specific error format
     */
    @ExceptionHandler({ProvMnSException.class})
    public static ResponseEntity<Object> handleProvMnsExceptions(final ProvMnSException provMnSException) {
        switch (provMnSException.getHttpMethodName()) {
            case "PATCH":
                if (Objects.equals(provMnSException.getBadOp(), NO_OP)) {
                    return provMnSErrorResponseDefault(provMnSException.getHttpStatus(), provMnSException.getTitle());
                }
                return provMnSErrorResponsePatch(provMnSException.getHttpStatus(), provMnSException.getTitle(),
                        provMnSException.getBadOp());
            case "GET":
                return provMnSErrorResponseGet(provMnSException.getHttpStatus(), provMnSException.getTitle());
            default:
                return provMnSErrorResponseDefault(provMnSException.getHttpStatus(), provMnSException.getTitle());
        }
    }

    private static String getErrorType(final HttpStatus httpStatus) {
        return PROVMNS_ERROR_TYPE_PER_ERROR_CODE.getOrDefault(httpStatus.value(), DEFAULT_ERROR_TYPE);
    }

    private static ResponseEntity<Object> provMnSErrorResponsePatch(final HttpStatus httpStatus,
                                                                    final String title,
                                                                    final String badOp) {
        final String errorType = getErrorType(httpStatus);
        final ErrorResponsePatch errorResponsePatch = new ErrorResponsePatch(errorType, badOp);
        errorResponsePatch.setStatus(String.valueOf(httpStatus.value()));
        errorResponsePatch.setTitle(title);
        return new ResponseEntity<>(errorResponsePatch, httpStatus);
    }

    private static ResponseEntity<Object> provMnSErrorResponseGet(final HttpStatus httpStatus, final String title) {
        final String errorType = getErrorType(httpStatus);
        final ErrorResponseGet errorResponseGet = new ErrorResponseGet(errorType);
        errorResponseGet.setStatus(String.valueOf(httpStatus.value()));
        errorResponseGet.setTitle(title);
        return new ResponseEntity<>(errorResponseGet, httpStatus);
    }

    private static ResponseEntity<Object> provMnSErrorResponseDefault(final HttpStatus httpStatus, final String title) {
        final String errorType = getErrorType(httpStatus);
        final ErrorResponseDefault errorResponseDefault = new ErrorResponseDefault(errorType);
        errorResponseDefault.setStatus(String.valueOf(httpStatus.value()));
        errorResponseDefault.setTitle(title);
        return new ResponseEntity<>(errorResponseDefault, httpStatus);
    }

}
