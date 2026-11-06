/*
 *  ============LICENSE_START=======================================================
 *  Copyright (C) 2025 Deutsche Telekom AG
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

package org.onap.cps.utils.deltareport;

import static org.onap.cps.api.model.DeltaReport.CREATE_ACTION;
import static org.onap.cps.api.model.DeltaReport.REMOVE_ACTION;
import static org.onap.cps.api.model.DeltaReport.REPLACE_ACTION;
import static org.onap.cps.cpspath.parser.CpsPathUtil.ROOT_NODE_XPATH;
import static org.onap.cps.utils.ContentType.JSON;
import static org.onap.cps.utils.ContentType.XML;
import static org.onap.cps.utils.XmlUtils.convertDataMapsToXml;

import java.io.Serializable;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.onap.cps.api.CpsAnchorService;
import org.onap.cps.api.DataNodeFactory;
import org.onap.cps.api.exceptions.DataValidationException;
import org.onap.cps.api.model.Anchor;
import org.onap.cps.api.model.DataNode;
import org.onap.cps.api.model.DeltaReport;
import org.onap.cps.cpspath.parser.CpsPathQuery;
import org.onap.cps.cpspath.parser.CpsPathUtil;
import org.onap.cps.cpspath.parser.PathParsingException;
import org.onap.cps.spi.CpsDataPersistenceService;
import org.onap.cps.utils.ContentType;
import org.onap.cps.utils.JsonObjectMapper;
import org.onap.cps.utils.XmlObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class DeltaReportExecutor {

    private static final OffsetDateTime NO_TIMESTAMP = null;

    private final CpsAnchorService cpsAnchorService;
    private final CpsDataPersistenceService cpsDataPersistenceService;
    private final DataNodeFactory dataNodeFactory;
    private final JsonObjectMapper jsonObjectMapper;
    private final XmlObjectMapper xmlObjectMapper;

    /**
     * Applies the delta report to the specified dataspace and anchor.
     *
     * @param dataspaceName       dataspace name
     * @param anchorName          anchor name
     * @param deltaReportAsString delta report in JSON or XML string format
     * @param contentType         content type of the delta report, currently supports:
     *                            {@link ContentType#JSON} and {@link ContentType#XML}
     */
    @Transactional
    public void applyChangesInDeltaReport(final String dataspaceName, final String anchorName,
                                          final String deltaReportAsString, final ContentType contentType) {
        final List<DeltaReport> deltaReports = parseDeltaReport(deltaReportAsString, contentType);
        final Anchor anchor = cpsAnchorService.getAnchor(dataspaceName, anchorName);
        final Collection<String> deletedXpaths = new ArrayList<>();
        for (final DeltaReport deltaReport : deltaReports) {
            final String xpath = validateXpath(deltaReport.getXpath());
            final String action = validateAction(deltaReport.getAction(), xpath);
            if (REPLACE_ACTION.equals(action)) {
                final String sourceData = serializeDataIfPresent(deltaReport.getSourceData(), contentType);
                final String targetData = serializeDataIfPresent(deltaReport.getTargetData(), contentType);
                updateDataNodes(dataspaceName, anchorName, anchor, xpath, sourceData, targetData, contentType);
            } else if (REMOVE_ACTION.equals(action)) {
                final String parentXpath = getParentXpathOfData(xpath, deltaReport.getSourceData());
                final String dataForDelete = serializeData(deltaReport.getSourceData(), contentType);
                deleteDataNodesUsingDelta(dataspaceName, anchorName, anchor, parentXpath, dataForDelete,
                    contentType, deletedXpaths);
            } else {
                final String parentXpath = isRootListNodeXpath(xpath) ? ROOT_NODE_XPATH
                    : getParentXpathOfData(xpath, deltaReport.getTargetData());
                final String dataForCreate = serializeData(deltaReport.getTargetData(), contentType);
                addDataNodesUsingDelta(dataspaceName, anchorName, anchor, parentXpath, dataForCreate, contentType);
            }
        }
    }

    private List<DeltaReport> parseDeltaReport(final String deltaReportAsString, final ContentType contentType) {
        if (XML.equals(contentType)) {
            return xmlObjectMapper.convertToXmlArray(deltaReportAsString, DeltaReport.class);
        } else {
            return jsonObjectMapper.convertToJsonArray(deltaReportAsString, DeltaReport.class);
        }
    }

    private String serializeData(final Map<String, Serializable> dataFromDeltaReport, final ContentType contentType) {
        return JSON.equals(contentType) ? jsonObjectMapper.asJsonString(dataFromDeltaReport)
                : convertDataMapsToXml(dataFromDeltaReport);
    }

    private String serializeDataIfPresent(final Map<String, Serializable> dataFromDeltaReport,
                                           final ContentType contentType) {
        return (dataFromDeltaReport == null || dataFromDeltaReport.isEmpty()) ? null
            : serializeData(dataFromDeltaReport, contentType);
    }

    private void    updateDataNodes(final String dataspaceName, final String anchorName, final Anchor anchor,
                         final String xpath, final String sourceData, final String targetData,
                         final ContentType contentType) {
        final String parentNodeXpath = CpsPathUtil.getNormalizedParentXpath(xpath);
        final String xpathToBuildNodes = parentNodeXpath.isEmpty() ? ROOT_NODE_XPATH : parentNodeXpath;
        final boolean hasSourceData = sourceData != null && !sourceData.isBlank();
        final boolean hasTargetData = targetData != null && !targetData.isBlank();

        final Collection<DataNode> sourceDataNodes = hasSourceData
                ? createDataNodes(anchor, xpathToBuildNodes, sourceData, contentType) : List.of();
        final Collection<DataNode> targetDataNodes = hasTargetData
                ? createDataNodes(anchor, xpathToBuildNodes, targetData, contentType) : List.of();

        if (hasAnyChildDataNodes(sourceDataNodes) || hasAnyChildDataNodes(targetDataNodes)) {
            cpsDataPersistenceService.updateDataNodesAndDescendants(dataspaceName, anchorName, targetDataNodes);
            return;
        }

        cpsDataPersistenceService.batchUpdateDataLeavesWithDelta(dataspaceName, anchorName,
                toLeavesWithoutListKeysPerXpath(sourceDataNodes), toLeavesPerXpath(targetDataNodes));
    }

    private static boolean hasAnyChildDataNodes(final Collection<DataNode> dataNodes) {
        return dataNodes.stream().anyMatch(dataNode -> !dataNode.getChildDataNodes().isEmpty());
    }

    /**
     * Returns the leaves per xpath without the list key leaves. A list key identifies its data node, so it is never
     * removed, also when the delta report only includes it in the source data.
     */
    private static Map<String, Map<String, Serializable>> toLeavesWithoutListKeysPerXpath(
                                                                            final Collection<DataNode> dataNodes) {
        final Map<String, Map<String, Serializable>> leavesPerXpath =
                LinkedHashMap.newLinkedHashMap(dataNodes.size());
        for (final DataNode dataNode : dataNodes) {
            final Map<String, Serializable> leaves = new HashMap<>(dataNode.getLeaves());
            final CpsPathQuery cpsPathQuery = CpsPathUtil.getCpsPathQuery(dataNode.getXpath());
            if (cpsPathQuery.isPathToListElement()) {
                for (final CpsPathQuery.LeafCondition leafCondition : cpsPathQuery.getLeafConditions()) {
                    leaves.remove(leafCondition.name());
                }
            }
            leavesPerXpath.put(dataNode.getXpath(), leaves);
        }
        return leavesPerXpath;
    }

    private static Map<String, Map<String, Serializable>> toLeavesPerXpath(final Collection<DataNode> dataNodes) {
        final Map<String, Map<String, Serializable>> leavesPerXpath =
                LinkedHashMap.newLinkedHashMap(dataNodes.size());
        for (final DataNode dataNode : dataNodes) {
            leavesPerXpath.put(dataNode.getXpath(), dataNode.getLeaves());
        }
        return leavesPerXpath;
    }

    /**
     * Deletes the data nodes described by a 'remove' entry. Ungrouped reports have a separate 'remove' entry for
     * each descendant of a removed data node; those descendants are already deleted together with their ancestor,
     * so they are skipped.
     */
    private void deleteDataNodesUsingDelta(final String dataspaceName, final String anchorName, final Anchor anchor,
                                           final String parentXpath, final String dataToDelete,
                                           final ContentType contentType, final Collection<String> deletedXpaths) {
        final Collection<DataNode> dataNodesToDelete = createDataNodes(anchor, parentXpath, dataToDelete, contentType);
        final Collection<String> xpathsToDelete = new ArrayList<>(dataNodesToDelete.size());
        for (final DataNode dataNodeToDelete : dataNodesToDelete) {
            if (!isDescendantOfDeletedDataNode(dataNodeToDelete.getXpath(), deletedXpaths)) {
                xpathsToDelete.add(dataNodeToDelete.getXpath());
            }
        }
        if (!xpathsToDelete.isEmpty()) {
            cpsDataPersistenceService.deleteDataNodes(dataspaceName, anchorName, xpathsToDelete);
            deletedXpaths.addAll(xpathsToDelete);
        }
    }

    private static boolean isDescendantOfDeletedDataNode(final String xpath, final Collection<String> deletedXpaths) {
        for (final String deletedXpath : deletedXpaths) {
            if (xpath.startsWith(deletedXpath + "/")) {
                return true;
            }
        }
        return false;
    }

    private void addDataNodesUsingDelta(final String dataspaceName, final String anchorName, final Anchor anchor,
                                        final String parentXpath, final String dataToAdd,
                                        final ContentType contentType) {
        final Collection<DataNode> dataNodesToAdd = createDataNodes(anchor, parentXpath, dataToAdd, contentType);
        if (ROOT_NODE_XPATH.equals(parentXpath)) {
            cpsDataPersistenceService.storeDataNodes(dataspaceName, anchorName, dataNodesToAdd);
        } else {
            cpsDataPersistenceService.addListElements(dataspaceName, anchorName, parentXpath, dataNodesToAdd);
        }
    }

    /**
     * Returns the xpath of the parent under which the data of a 'create' or 'remove' entry must be built.
     * Grouped reports give the xpath of the parent of the data, except for top-level data nodes.
     * Ungrouped reports, and top-level data nodes in grouped reports, give the xpath of the data node itself:
     * that is the case when the data contains the data node named by the last part of the xpath.
     */
    private static String getParentXpathOfData(final String xpath, final Map<String, Serializable> data) {
        if (containsDataNodeNamedInXpath(xpath, data)) {
            final String parentXpath = CpsPathUtil.getNormalizedParentXpath(xpath);
            return parentXpath.isEmpty() ? ROOT_NODE_XPATH : parentXpath;
        }
        return xpath;
    }

    private static boolean containsDataNodeNamedInXpath(final String xpath, final Map<String, Serializable> data) {
        if (data == null) {
            return false;
        }
        final List<String> nodeNamesInXpath = CpsPathUtil.getXpathNodeIdSequence(xpath);
        final String lastNodeNameInXpath = nodeNamesInXpath.get(nodeNamesInXpath.size() - 1);
        for (final String dataNodeName : data.keySet()) {
            final String dataNodeNameWithoutPrefix = dataNodeName.substring(dataNodeName.indexOf(':') + 1);
            if (lastNodeNameInXpath.equals(dataNodeNameWithoutPrefix)) {
                return true;
            }
        }
        return false;
    }

    private boolean isRootListNodeXpath(final String xpath) {
        return CpsPathUtil.getNormalizedParentXpath(xpath).isEmpty() && CpsPathUtil.isPathToListElement(xpath);
    }

    private Collection<DataNode> createDataNodes(final Anchor anchor, final String xpath, final String nodeData,
                                                 final ContentType contentType) {
        return dataNodeFactory.createDataNodesWithAnchorParentXpathAndNodeData(anchor, xpath, nodeData, contentType);
    }

    private String validateXpath(final String xpath) {
        try {
            return CpsPathUtil.getNormalizedXpath(xpath);
        } catch (final PathParsingException pathParsingException) {
            throw new DataValidationException(String.format("Error while parsing xpath expression '%s'.", xpath),
                pathParsingException.getMessage());
        }
    }

    private String validateAction(final String action, final String xpath) {
        if (CREATE_ACTION.equals(action) || REMOVE_ACTION.equals(action) || REPLACE_ACTION.equals(action)) {
            return action;
        }
        throw new DataValidationException("Invalid 'action' in delta report.",
            String.format(
                "Unsupported action '%s' at xpath: %s. Valid actions are: '%s', '%s' or '%s'.",
                action, xpath, CREATE_ACTION, REMOVE_ACTION, REPLACE_ACTION
            ));
    }
}
