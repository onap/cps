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

package org.onap.cps.ncmp.provmns.model;

import java.net.URI;
import java.util.Objects;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonCreator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.onap.cps.ncmp.provmns.model.ErrorResponsePatchOtherProblemsInner;
import org.springframework.lang.Nullable;
import com.fasterxml.jackson.annotation.JsonTypeName;
import java.time.OffsetDateTime;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import io.swagger.v3.oas.annotations.media.Schema;


import java.util.*;
import jakarta.annotation.Generated;

/**
 * Default schema for the response message body in case the patch is not successful.
 */

@Schema(name = "ErrorResponsePatch", description = "Default schema for the response message body in case the patch is not successful.")
@Generated(value = "org.openapitools.codegen.languages.SpringCodegen", date = "2026-11-30T11:11:33.788927800Z[Europe/Dublin]", comments = "Generator version: 7.12.0")
public class ErrorResponsePatch implements ClassNameIdPatchDefaultResponse {

  private @Nullable String status;

  private String type;

  private @Nullable String reason;

  private @Nullable String title;

  private String badOp;

  @Valid
  private List<@Valid ErrorResponsePatchOtherProblemsInner> otherProblems = new ArrayList<>();

  public ErrorResponsePatch() {
    super();
  }

  /**
   * Constructor with only required parameters
   */
  public ErrorResponsePatch(String type, String badOp) {
    this.type = type;
    this.badOp = badOp;
  }

  public ErrorResponsePatch status(String status) {
    this.status = status;
    return this;
  }

  /**
   * Get status
   * @return status
   */
  
  @Schema(name = "status", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
  @JsonProperty("status")
  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public ErrorResponsePatch type(String type) {
    this.type = type;
    return this;
  }

  /**
   * Get type
   * @return type
   */
  @NotNull 
  @Schema(name = "type", requiredMode = Schema.RequiredMode.REQUIRED)
  @JsonProperty("type")
  public String getType() {
    return type;
  }

  public void setType(String type) {
    this.type = type;
  }

  public ErrorResponsePatch reason(String reason) {
    this.reason = reason;
    return this;
  }

  /**
   * Get reason
   * @return reason
   */
  
  @Schema(name = "reason", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
  @JsonProperty("reason")
  public String getReason() {
    return reason;
  }

  public void setReason(String reason) {
    this.reason = reason;
  }

  public ErrorResponsePatch title(String title) {
    this.title = title;
    return this;
  }

  /**
   * Get title
   * @return title
   */
  
  @Schema(name = "title", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
  @JsonProperty("title")
  public String getTitle() {
    return title;
  }

  public void setTitle(String title) {
    this.title = title;
  }

  public ErrorResponsePatch badOp(String badOp) {
    this.badOp = badOp;
    return this;
  }

  /**
   * Get badOp
   * @return badOp
   */
  @NotNull 
  @Schema(name = "badOp", requiredMode = Schema.RequiredMode.REQUIRED)
  @JsonProperty("badOp")
  public String getBadOp() {
    return badOp;
  }

  public void setBadOp(String badOp) {
    this.badOp = badOp;
  }

  public ErrorResponsePatch otherProblems(List<@Valid ErrorResponsePatchOtherProblemsInner> otherProblems) {
    this.otherProblems = otherProblems;
    return this;
  }

  public ErrorResponsePatch addOtherProblemsItem(ErrorResponsePatchOtherProblemsInner otherProblemsItem) {
    if (this.otherProblems == null) {
      this.otherProblems = new ArrayList<>();
    }
    this.otherProblems.add(otherProblemsItem);
    return this;
  }

  /**
   * Get otherProblems
   * @return otherProblems
   */
  @Valid 
  @Schema(name = "otherProblems", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
  @JsonProperty("otherProblems")
  public List<@Valid ErrorResponsePatchOtherProblemsInner> getOtherProblems() {
    return otherProblems;
  }

  public void setOtherProblems(List<@Valid ErrorResponsePatchOtherProblemsInner> otherProblems) {
    this.otherProblems = otherProblems;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    ErrorResponsePatch errorResponsePatch = (ErrorResponsePatch) o;
    return Objects.equals(this.status, errorResponsePatch.status) &&
        Objects.equals(this.type, errorResponsePatch.type) &&
        Objects.equals(this.reason, errorResponsePatch.reason) &&
        Objects.equals(this.title, errorResponsePatch.title) &&
        Objects.equals(this.badOp, errorResponsePatch.badOp) &&
        Objects.equals(this.otherProblems, errorResponsePatch.otherProblems);
  }

  @Override
  public int hashCode() {
    return Objects.hash(status, type, reason, title, badOp, otherProblems);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class ErrorResponsePatch {\n");
    sb.append("    status: ").append(toIndentedString(status)).append("\n");
    sb.append("    type: ").append(toIndentedString(type)).append("\n");
    sb.append("    reason: ").append(toIndentedString(reason)).append("\n");
    sb.append("    title: ").append(toIndentedString(title)).append("\n");
    sb.append("    badOp: ").append(toIndentedString(badOp)).append("\n");
    sb.append("    otherProblems: ").append(toIndentedString(otherProblems)).append("\n");
    sb.append("}");
    return sb.toString();
  }

  /**
   * Convert the given object to string with each line indented by 4 spaces
   * (except the first line).
   */
  private String toIndentedString(Object o) {
    if (o == null) {
      return "null";
    }
    return o.toString().replace("\n", "\n    ");
  }
}

