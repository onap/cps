/*
 *  ============LICENSE_START=======================================================
 *  Copyright (C) 2025 Deutsche Telekom AG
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

package org.onap.cps.utils.deltareport

import static org.onap.cps.utils.ContentType.JSON
import static org.onap.cps.utils.ContentType.XML

import com.fasterxml.jackson.databind.ObjectMapper
import org.onap.cps.TestUtils
import org.onap.cps.api.CpsAnchorService
import org.onap.cps.api.DataNodeFactory
import org.onap.cps.api.exceptions.DataValidationException
import org.onap.cps.api.model.Anchor
import org.onap.cps.api.model.DataNode
import org.onap.cps.api.model.DeltaReport
import org.onap.cps.impl.DataNodeFactoryImpl
import org.onap.cps.impl.DeltaReportBuilder
import org.onap.cps.impl.YangTextSchemaSourceSetCache
import org.onap.cps.spi.CpsDataPersistenceService
import org.onap.cps.utils.ContentType
import org.onap.cps.utils.JsonObjectMapper
import org.onap.cps.utils.XmlObjectMapper
import org.onap.cps.utils.YangParser
import org.onap.cps.utils.YangParserHelper
import org.onap.cps.yang.TimedYangTextSchemaSourceSetBuilder
import org.onap.cps.yang.YangTextSchemaSourceSet
import org.onap.cps.yang.YangTextSchemaSourceSetBuilder
import spock.lang.Shared
import spock.lang.Specification

class DeltaReportExecutorSpec extends Specification {

    def mockCpsAnchorService = Mock(CpsAnchorService)
    def mockCpsDataPersistenceService = Mock(CpsDataPersistenceService)
    def mockYangTextSchemaSourceSetCache = Mock(YangTextSchemaSourceSetCache)
    def mockTimedYangTextSchemaSourceSetBuilder = Mock(TimedYangTextSchemaSourceSetBuilder)
    def yangParser = new YangParser(new YangParserHelper(), mockYangTextSchemaSourceSetCache, mockTimedYangTextSchemaSourceSetBuilder)
    def dataNodeFactory = new DataNodeFactoryImpl(yangParser)
    def jsonObjectMapper = new JsonObjectMapper(new ObjectMapper())
    def xmlObjectMapper = new XmlObjectMapper()
    def objectUnderTest = new DeltaReportExecutor(mockCpsAnchorService, mockCpsDataPersistenceService, dataNodeFactory, jsonObjectMapper, xmlObjectMapper)
    def mockDataNodeFactory = Mock(DataNodeFactory)
    def objectUnderTestWithMock = new DeltaReportExecutor(mockCpsAnchorService, mockCpsDataPersistenceService, mockDataNodeFactory, jsonObjectMapper, xmlObjectMapper)

    @Shared
    static def ANCHOR_NAME_1 = 'some-anchor-1'
    static def ANCHOR_NAME_2 = 'some-anchor-2'

    static def bookstoreCategoryNode = [new DataNode(xpath: '/bookstore/categories[@code=\'1\']', leaves: ['code': '1', 'name': 'Children'])]
    static def bookstoreBookNode = [new DataNode(xpath: '/bookstore/categories[@code=\'1\']/books[@title=\'Matilda\']', leaves: ['price': 20, 'title': 'Matilda'])]

    static def REMOVE_JSON = '[{"action":"remove","xpath":"/bookstore"}]'
    static def CREATE_JSON = '[{"action":"create","xpath":"/bookstore"}]'
    static def CREATE_LIST_JSON = '[{"action":"create","xpath":"/bookstore/categories[@code=\'1\']"}]'
    static def CREATE_PARENT_LIST_JSON = '[{"action":"create","xpath":"/bookstore-address[@bookstore-name=\'Easons\']"}]'
    static def REPLACE_JSON = '[{"action":"replace","xpath":"/bookstore/categories[@code=\'1\']","sourceData":{"categories":{"code":"1","name":"Children"}},"targetData":{"categories":{"code":"1","name":"Kids"}}}]'
    static def REPLACE_JSON_NO_SOURCE_DATA = '[{"action":"replace","xpath":"/bookstore/categories[@code=\'1\']","targetData":{"categories":{"code":"1","name":"Kids"}}}]'
    static def REPLACE_JSON_NO_TARGET_DATA = '[{"action":"replace","xpath":"/bookstore/categories[@code=\'1\']","sourceData":{"categories":{"code":"1","name":"Children"}}}]'

    static def REMOVE_XML = '<deltaReports><deltaReport><action>remove</action><xpath>/bookstore</xpath><sourceData><categories><code>1</code></categories></sourceData></deltaReport></deltaReports>'
    static def CREATE_XML = '<deltaReports><deltaReport><action>create</action><xpath>/bookstore</xpath><targetData><categories><code>1</code></categories></targetData></deltaReport></deltaReports>'
    static def CREATE_LIST_XML = '<deltaReports><deltaReport><action>create</action><xpath>/bookstore/categories[@code=\'1\']</xpath><targetData><books><price>20</price></books></targetData></deltaReport></deltaReports>'
    static def CREATE_PARENT_LIST_XML = '<deltaReports><deltaReport><action>create</action><xpath>/bookstore-address[@bookstore-name=\'Easons\']</xpath><targetData><bookstore-address><bookstore-name>Easons</bookstore-name></bookstore-address></targetData></deltaReport></deltaReports>'
    static def REPLACE_XML = '<deltaReports><deltaReport><action>replace</action><xpath>/bookstore/categories[@code=\'1\']</xpath><sourceData><categories><code>1</code><name>Children</name></categories></sourceData><targetData><categories><code>1</code><name>Kids</name></categories></targetData></deltaReport></deltaReports>'

    def dataspaceName = 'some-dataspace'
    def schemaSetName = 'some-schema-set'
    def anchor1 = Anchor.builder().name(ANCHOR_NAME_1).dataspaceName(dataspaceName).schemaSetName(schemaSetName).build()
    def anchor2 = Anchor.builder().name(ANCHOR_NAME_2).dataspaceName(dataspaceName).schemaSetName(schemaSetName).build()

    def setup() {
        mockCpsAnchorService.getAnchor(dataspaceName, ANCHOR_NAME_1) >> anchor1
        mockCpsAnchorService.getAnchor(dataspaceName, ANCHOR_NAME_2) >> anchor2
    }

    def 'Perform delete operation on existing data under an anchor using delta report'() {
        given: 'data nodes'
            def dataNodes = [new DataNode(xpath: '/bookstore/categories[@code=\'1\']',childDataNodes: [new DataNode(xpath: '/bookstore/categories[@code=\'1\']/books[@title=\'Matilda\']')])]
            def xpathsToDelete = dataNodes*.xpath
        when: 'attempt to apply delta using the delta report'
            objectUnderTestWithMock.applyChangesInDeltaReport(dataspaceName, ANCHOR_NAME_1, deltaReport, contentType)
        then: 'data nodes are built from the source data of delta report'
            mockDataNodeFactory.createDataNodesWithAnchorParentXpathAndNodeData(anchor1, '/bookstore', _, contentType) >> dataNodes
        and: 'appropriate cps data service method is invoked with expected parameters to delete data nodes'
            1 * mockCpsDataPersistenceService.deleteDataNodes(dataspaceName, ANCHOR_NAME_1, xpathsToDelete)
        where: 'the following content types are used'
            scenario | contentType | deltaReport
            'JSON'   | JSON        | REMOVE_JSON
            'XML'    | XML         | REMOVE_XML
    }

    def 'Perform delete operation with xpath of the deleted data node'() {
        given: 'a remove entry whose xpath is that of the removed data node, as in ungrouped delta reports'
            def sourceData = '{"categories":[{"code":"3","name":"Computing"}]}'
            def deltaReportJson = '[{"action":"remove","xpath":"/bookstore/categories[@code=\'3\']","sourceData":' + sourceData + '}]'
        and: 'data nodes built from the source data'
            def dataNodes = [new DataNode(xpath: "/bookstore/categories[@code='3']")]
        when: 'attempt to apply delta using the delta report'
            objectUnderTestWithMock.applyChangesInDeltaReport(dataspaceName, ANCHOR_NAME_1, deltaReportJson, JSON)
        then: 'data nodes are built under the parent of the removed data node'
            1 * mockDataNodeFactory.createDataNodesWithAnchorParentXpathAndNodeData(anchor1, '/bookstore', sourceData, JSON) >> dataNodes
        and: 'the removed data node is deleted'
            1 * mockCpsDataPersistenceService.deleteDataNodes(dataspaceName, ANCHOR_NAME_1, ["/bookstore/categories[@code='3']"])
    }

    def 'Perform delete operation with descendants of an already deleted data node'() {
        given: 'an ungrouped delta report that removes a category and, separately, a book in that category'
            def categoryData = '{"categories":[{"code":"3","name":"Computing"}]}'
            def bookData = '{"books":[{"title":"Excel"}]}'
            def deltaReportJson = '[{"action":"remove","xpath":"/bookstore/categories[@code=\'3\']","sourceData":' + categoryData + '},' +
                '{"action":"remove","xpath":"/bookstore/categories[@code=\'3\']/books[@title=\'Excel\']","sourceData":' + bookData + '}]'
        and: 'data nodes built from the source data of each entry'
            mockDataNodeFactory.createDataNodesWithAnchorParentXpathAndNodeData(anchor1, '/bookstore', categoryData, JSON) >> [new DataNode(xpath: "/bookstore/categories[@code='3']")]
            mockDataNodeFactory.createDataNodesWithAnchorParentXpathAndNodeData(anchor1, "/bookstore/categories[@code='3']", bookData, JSON) >> [new DataNode(xpath: "/bookstore/categories[@code='3']/books[@title='Excel']")]
        when: 'attempt to apply delta using the delta report'
            objectUnderTestWithMock.applyChangesInDeltaReport(dataspaceName, ANCHOR_NAME_1, deltaReportJson, JSON)
        then: 'the category is deleted, which also deletes its books'
            1 * mockCpsDataPersistenceService.deleteDataNodes(dataspaceName, ANCHOR_NAME_1, ["/bookstore/categories[@code='3']"])
        and: 'the book is not deleted a second time'
            0 * mockCpsDataPersistenceService.deleteDataNodes(dataspaceName, ANCHOR_NAME_1, ["/bookstore/categories[@code='3']/books[@title='Excel']"])
    }

    def 'Perform delete operation with data nodes in separate branches'() {
        given: 'a delta report that removes two categories in separate entries'
            def firstCategoryData = '{"categories":[{"code":"3"}]}'
            def secondCategoryData = '{"categories":[{"code":"4"}]}'
            def deltaReportJson = '[{"action":"remove","xpath":"/bookstore/categories[@code=\'3\']","sourceData":' + firstCategoryData + '},' +
                '{"action":"remove","xpath":"/bookstore/categories[@code=\'4\']","sourceData":' + secondCategoryData + '}]'
        and: 'data nodes built from the source data of each entry'
            mockDataNodeFactory.createDataNodesWithAnchorParentXpathAndNodeData(anchor1, '/bookstore', firstCategoryData, JSON) >> [new DataNode(xpath: "/bookstore/categories[@code='3']")]
            mockDataNodeFactory.createDataNodesWithAnchorParentXpathAndNodeData(anchor1, '/bookstore', secondCategoryData, JSON) >> [new DataNode(xpath: "/bookstore/categories[@code='4']")]
        when: 'attempt to apply delta using the delta report'
            objectUnderTestWithMock.applyChangesInDeltaReport(dataspaceName, ANCHOR_NAME_1, deltaReportJson, JSON)
        then: 'both categories are deleted'
            1 * mockCpsDataPersistenceService.deleteDataNodes(dataspaceName, ANCHOR_NAME_1, ["/bookstore/categories[@code='3']"])
            1 * mockCpsDataPersistenceService.deleteDataNodes(dataspaceName, ANCHOR_NAME_1, ["/bookstore/categories[@code='4']"])
    }

    def 'Perform create operation with xpath of the created data node for #scenario'() {
        given: 'a create entry whose xpath is that of the created data node, as in ungrouped delta reports'
            def deltaReportJson = '[{"action":"create","xpath":"' + xpath + '","targetData":' + targetData + '}]'
        and: 'data nodes built from the target data'
            def dataNodes = [new DataNode(xpath: '/some/xpath')]
        when: 'attempt to apply delta using the delta report'
            objectUnderTestWithMock.applyChangesInDeltaReport(dataspaceName, ANCHOR_NAME_1, deltaReportJson, JSON)
        then: 'data nodes are built under the parent of the created data node'
            1 * mockDataNodeFactory.createDataNodesWithAnchorParentXpathAndNodeData(anchor1, expectedParentXpath, targetData, JSON) >> dataNodes
        and: 'the data nodes are added under that parent, or stored as top-level data nodes'
            (expectedParentXpath == '/' ? 0 : 1) * mockCpsDataPersistenceService.addListElements(dataspaceName, ANCHOR_NAME_1, expectedParentXpath, dataNodes)
            (expectedParentXpath == '/' ? 1 : 0) * mockCpsDataPersistenceService.storeDataNodes(dataspaceName, ANCHOR_NAME_1, dataNodes)
        where: 'the following created data nodes were used'
            scenario                      | xpath                                          | targetData                                             || expectedParentXpath
            'a list element'              | "/bookstore/categories[@code='3']"             | '{"categories":[{"code":"3","name":"Computing"}]}'     || '/bookstore'
            'a top-level container'       | '/bookstore'                                   | '{"bookstore":{"bookstore-name":"Easons"}}'            || '/'
            'a key with a module prefix'  | '/bookstore'                                   | '{"stores:bookstore":{"bookstore-name":"Easons"}}'     || '/'
            'a top-level list element'    | "/bookstore-address[@bookstore-name='Easons']" | '{"bookstore-address":[{"bookstore-name":"Easons"}]}'  || '/'
    }

    def 'Perform replace operation with only a removed leaf of a list element'() {
        given: 'schema mocks for the bookstore model'
            setupSchemaSetMocks('bookstore.yang')
        and: 'a replace entry whose only change is a removed leaf, so only its source data has the list key'
            def deltaReportJson = '[{"action":"replace","xpath":"/bookstore/categories[@code=\'1\']","sourceData":{"categories":[{"code":"1","name":"Children"}]}}]'
        when: 'attempt to apply delta using the delta report'
            objectUnderTest.applyChangesInDeltaReport(dataspaceName, ANCHOR_NAME_1, deltaReportJson, JSON)
        then: 'only the removed leaf is passed on for removal, not the list key'
            1 * mockCpsDataPersistenceService.batchUpdateDataLeavesWithDelta(dataspaceName, ANCHOR_NAME_1,
                ["/bookstore/categories[@code='1']": ['name': 'Children']], [:])
    }

    def 'Perform create operation on existing data under an anchor using delta report to add a node with #scenario'() {
        when: 'attempt to apply delta using the delta report'
            objectUnderTestWithMock.applyChangesInDeltaReport(dataspaceName, ANCHOR_NAME_1, deltaReport, contentType)
        then: 'data nodes are built from the target data of delta report'
            mockDataNodeFactory.createDataNodesWithAnchorParentXpathAndNodeData(anchor1, expectedXpath, _, contentType) >> dataNodesInput
        and: 'appropriate cps data service method is invoked with expected parameters to create data nodes'
            1 * mockCpsDataPersistenceService.addListElements(dataspaceName, ANCHOR_NAME_1, expectedXpath, { it*.xpath == dataNodesInput*.xpath && it*.leaves == dataNodesInput*.leaves})
        where: 'the following data was used'
            scenario                   | contentType | deltaReport      | dataNodesInput        || expectedXpath
            'JSON and xpath'           | JSON        | CREATE_JSON      | bookstoreCategoryNode || '/bookstore'
            'JSON and list node xpath' | JSON        | CREATE_LIST_JSON | bookstoreBookNode     || '/bookstore/categories[@code=\'1\']'
            'XML and xpath'            | XML         | CREATE_XML       | bookstoreCategoryNode || '/bookstore'
            'XML and list node xpath'  | XML         | CREATE_LIST_XML  | bookstoreBookNode     || '/bookstore/categories[@code=\'1\']'
    }

    def 'Perform create operation on existing data under an anchor using delta report to add a parent list node with #scenario'() {
        given: 'data nodes'
            def dataNodes = [new DataNode(xpath: '/bookstore-address[@bookstore-name=\'Easons\']',leaves: ['bookstore-name': 'Easons'])]
        when: 'attempt to apply delta using the delta report'
            objectUnderTestWithMock.applyChangesInDeltaReport(dataspaceName, ANCHOR_NAME_1, deltaReport, contentType)
        then: 'data nodes are built from the target data of delta report'
            mockDataNodeFactory.createDataNodesWithAnchorParentXpathAndNodeData(anchor1, '/', _, contentType) >> dataNodes
        and: 'appropriate cps data service method is invoked with expected parameters to create data nodes'
            1 * mockCpsDataPersistenceService.storeDataNodes(dataspaceName, ANCHOR_NAME_1, dataNodesToBeStored -> {
                dataNodesToBeStored*.xpath == dataNodes*.xpath && dataNodesToBeStored*.leaves == dataNodes*.leaves })
        where: 'the following content type and delta report was used'
            scenario | contentType | deltaReport
            'JSON'   | JSON        | CREATE_PARENT_LIST_JSON
            'XML'    | XML         | CREATE_PARENT_LIST_XML
    }

    def 'Perform replace operation on existing data under an anchor using delta report'() {
        given: 'data nodes'
            def dataNodes = [new DataNode(xpath: "/bookstore/categories[@code='1']",leaves: ['code': '1', 'name': 'Children'])]
        when: 'attempt to apply delta using the delta report'
            objectUnderTestWithMock.applyChangesInDeltaReport(dataspaceName, ANCHOR_NAME_1, deltaReport, contentType)
        then: 'data nodes are built from the target data of delta report'
            mockDataNodeFactory.createDataNodesWithAnchorParentXpathAndNodeData(anchor1, '/bookstore', _, contentType) >> dataNodes
        and: 'cps data service is invoked to update only the leaves, leaving unchanged leaves and child nodes as they are'
            1 * mockCpsDataPersistenceService.batchUpdateDataLeavesWithDelta(dataspaceName, ANCHOR_NAME_1,
                ["/bookstore/categories[@code='1']": ['name': 'Children']],
                ["/bookstore/categories[@code='1']": ['code': '1', 'name': 'Children']])
        and: 'descendants are not replaced'
            0 * mockCpsDataPersistenceService.updateDataNodesAndDescendants(*_)
        where: 'following content tye and delta report was used'
            scenario | contentType | deltaReport
            'JSON'   | JSON        | REPLACE_JSON
            'XML'    | XML         | REPLACE_XML
    }

    def 'Perform replace operation via full delta report flow when #scenario is absent'() {
        given: 'data nodes built from the available delta data'
            def dataNodes = [new DataNode(xpath: "/bookstore/categories[@code='1']", leaves: dataNodeLeaves)]
        when: 'attempt to apply the delta report'
            objectUnderTestWithMock.applyChangesInDeltaReport(dataspaceName, ANCHOR_NAME_1, deltaReport, JSON)
        then: 'data nodes are built only from the present data'
            1 * mockDataNodeFactory.createDataNodesWithAnchorParentXpathAndNodeData(anchor1, '/bookstore', dataToBuild, JSON) >> dataNodes
        and: 'cps data service receives empty leaves for the absent source or target'
            1 * mockCpsDataPersistenceService.batchUpdateDataLeavesWithDelta(dataspaceName, ANCHOR_NAME_1,
                sourceLeaves, targetLeaves)
        where: 'source or target data may be absent from a replace report'
            scenario        | deltaReport                 | dataToBuild                                      | dataNodeLeaves                || sourceLeaves                                              | targetLeaves
            'source data'   | REPLACE_JSON_NO_SOURCE_DATA | '{"categories":{"code":"1","name":"Kids"}}'     | ['code': '1', 'name': 'Kids']  || [:]                                                       | ["/bookstore/categories[@code='1']": ['code': '1', 'name': 'Kids']]
            'target data'   | REPLACE_JSON_NO_TARGET_DATA | '{"categories":{"code":"1","name":"Children"}}' | ['code': '1', 'name': 'Children'] || ["/bookstore/categories[@code='1']": ['name': 'Children']] | [:]
    }

     def 'Perform replace operation falls back to full subtree replace when the replace payload contains child data nodes with #scenario'() {
         given: 'data nodes with a child data node, as would be built from a hand-written or grouped replace entry'
             def dataNodes = [new DataNode(xpath: "/bookstore/categories[@code='1']", leaves: ['code': '1', 'name': 'Children'],
                 childDataNodes: [new DataNode(xpath: "/bookstore/categories[@code='1']/books[@title='Matilda']", leaves: ['title': 'Matilda'])])]
         when: 'attempt to apply delta using the delta report'
             objectUnderTestWithMock.applyChangesInDeltaReport(dataspaceName, ANCHOR_NAME_1, deltaReport, contentType)
         then: 'data nodes are built from the target data of delta report, including a child node'
             mockDataNodeFactory.createDataNodesWithAnchorParentXpathAndNodeData(anchor1, '/bookstore', _, contentType) >> dataNodes
         and: 'the old full subtree replace is used instead of the leaf-delta merge, so backward compatibility is kept'
             1 * mockCpsDataPersistenceService.updateDataNodesAndDescendants(dataspaceName, ANCHOR_NAME_1, dataNodes)
         and: 'the leaf-delta merge path is not used'
             0 * mockCpsDataPersistenceService.batchUpdateDataLeavesWithDelta(*_)
         where: 'following content type and delta report was used'
             scenario | contentType | deltaReport
             'JSON'   | JSON        | REPLACE_JSON
             'XML'    | XML         | REPLACE_XML
     }

     def 'Perform replace operation falls back to full subtree replace when only source data contains child nodes with #scenario'() {
         given: 'source data nodes with a child data node and target data nodes without child nodes'
             def sourceDataNodes = [new DataNode(xpath: "/bookstore/categories[@code='1']", leaves: ['code': '1', 'name': 'Children'],
                 childDataNodes: [new DataNode(xpath: "/bookstore/categories[@code='1']/books[@title='Matilda']", leaves: ['title': 'Matilda'])])]
             def targetDataNodes = [new DataNode(xpath: "/bookstore/categories[@code='1']", leaves: ['code': '1', 'name': 'Kids'])]
         when: 'attempt to apply delta using the delta report'
             objectUnderTestWithMock.applyChangesInDeltaReport(dataspaceName, ANCHOR_NAME_1, deltaReport, contentType)
         then: 'data nodes are built from both source and target data, source with children returned on first call'
             mockDataNodeFactory.createDataNodesWithAnchorParentXpathAndNodeData(anchor1, '/bookstore', _, contentType) >>> [sourceDataNodes, targetDataNodes]
         and: 'the full subtree replace is used when source has children'
             1 * mockCpsDataPersistenceService.updateDataNodesAndDescendants(dataspaceName, ANCHOR_NAME_1, targetDataNodes)
         and: 'the leaf-delta merge path is not used'
             0 * mockCpsDataPersistenceService.batchUpdateDataLeavesWithDelta(*_)
         where: 'following content type and delta report was used'
             scenario | contentType | deltaReport
             'JSON'   | JSON        | REPLACE_JSON
             'XML'    | XML         | REPLACE_XML
     }

     def 'Perform replace operation falls back to full subtree replace when only target data contains child nodes with #scenario'() {
         given: 'source data nodes without child nodes and target data nodes with a child data node'
             def sourceDataNodes = [new DataNode(xpath: "/bookstore/categories[@code='1']", leaves: ['code': '1', 'name': 'Children'])]
             def targetDataNodes = [new DataNode(xpath: "/bookstore/categories[@code='1']", leaves: ['code': '1', 'name': 'Kids'],
                 childDataNodes: [new DataNode(xpath: "/bookstore/categories[@code='1']/books[@title='NewBook']", leaves: ['title': 'NewBook'])])]
         when: 'attempt to apply delta using the delta report'
             objectUnderTestWithMock.applyChangesInDeltaReport(dataspaceName, ANCHOR_NAME_1, deltaReport, contentType)
         then: 'data nodes are built from both source and target data, target with children returned on second call'
             mockDataNodeFactory.createDataNodesWithAnchorParentXpathAndNodeData(anchor1, '/bookstore', _, contentType) >>> [sourceDataNodes, targetDataNodes]
         and: 'the full subtree replace is used when target has children'
             1 * mockCpsDataPersistenceService.updateDataNodesAndDescendants(dataspaceName, ANCHOR_NAME_1, targetDataNodes)
         and: 'the leaf-delta merge path is not used'
             0 * mockCpsDataPersistenceService.batchUpdateDataLeavesWithDelta(*_)
         where: 'following content type and delta report was used'
             scenario | contentType | deltaReport
             'JSON'   | JSON        | REPLACE_JSON
             'XML'    | XML         | REPLACE_XML
     }

    def 'Perform replace operation using delta report on a root node'() {
        given: 'schema mocks for the bookstore model'
            setupSchemaSetMocks('bookstore.yang')
        and: 'a delta report with a replace action on the root node'
            def deltaReportJson = '[{"action":"replace","xpath":"/bookstore","sourceData":{"bookstore":{"bookstore-name":"Source Bookstore"}},"targetData":{"bookstore":{"bookstore-name":"Target Bookstore"}}}]'
        when: 'attempt to apply delta using the delta report'
            objectUnderTest.applyChangesInDeltaReport(dataspaceName, ANCHOR_NAME_1, deltaReportJson, JSON)
        then: 'only the leaves of the root node are updated, leaving child nodes as they are'
            1 * mockCpsDataPersistenceService.batchUpdateDataLeavesWithDelta(dataspaceName, ANCHOR_NAME_1,
                ['/bookstore': ['bookstore-name': 'Source Bookstore']],
                ['/bookstore': ['bookstore-name': 'Target Bookstore']])
        and: 'descendants are not replaced'
            0 * mockCpsDataPersistenceService.updateDataNodesAndDescendants(*_)
    }

    def 'Batch operation using delta report rolls back in case of a semantically invalid Delta Report'() {
        given: 'schema mocks and a semantically invalid delta report as JSON string (code: xxx is invalid value for key code)'
            setupSchemaSetMocks('bookstore.yang')
            def deltaReportJson = '[{"action":"create","xpath":"/bookstore","targetData":{"categories":[{"code":"xxx","name":"Funny"}]}},{"action":"remove","xpath":"/bookstore","sourceData":{"categorie":[{"code":"4","name":"Computing"}]}}]'
        and: 'delta report object with invalid data for remove operation (code: xxx is invalid value for key code)'
            def deltaReport = [new DeltaReportBuilder().actionCreate().withXpath('/bookstore').withTargetData(['categories': [['code': 'xxx', 'name': 'Funny']]]).build(), new DeltaReportBuilder().actionRemove().withXpath('/bookstore').withSourceData(['categorie': ['code': '4', 'name': 'Computing']]).build()]
        and: 'data nodes to be created'
            def dataNodesToAdd = [new DataNode(xpath: '/bookstore/categories[@code=\'100\']', leaves: ['code': '100', 'name': 'Funny'])]
        and: 'appropriate data is fetched from delta report'
            def xpathForCreateOperation = deltaReport[0].xpath
            def targetDataForCreateOperation = jsonObjectMapper.asJsonString(deltaReport[0].targetData)
            def xpathForDeleteOperation = deltaReport[1].xpath
            def sourceDataForDeleteOperation = jsonObjectMapper.asJsonString(deltaReport[1].sourceData)
        when: 'attempt to apply delta using the delta report'
            objectUnderTest.applyChangesInDeltaReport(dataspaceName, ANCHOR_NAME_1, deltaReportJson,ContentType.JSON)
        then: 'the delta report in JSON format is converted to DeltaReport objects'
            jsonObjectMapper.convertToJsonArray(deltaReportJson, DeltaReport) >> deltaReport
        and: 'data nodes are built from the target data of create operation in delta report'
            dataNodeFactory.createDataNodesWithAnchorParentXpathAndNodeData(anchor1, xpathForCreateOperation, targetDataForCreateOperation, ContentType.JSON) >> dataNodesToAdd
        and: 'the create operation is attempted and succeeds'
            1 * mockCpsDataPersistenceService.addListElements(dataspaceName, ANCHOR_NAME_1, xpathForCreateOperation, { it })
        and: 'the remove operation fails due to invalid data, causing rollback'
            dataNodeFactory.createDataNodesWithAnchorParentXpathAndNodeData(anchor1, xpathForDeleteOperation, sourceDataForDeleteOperation, ContentType.JSON) >> {throw new DataValidationException('Data Validation Failed')}
        and: 'a DataValidationException is thrown'
            thrown(DataValidationException)
    }

    def 'Apply delta report with an invalid xpath'() {
        given: 'delta report as JSON string with an invalid xpath for #action action'
            def deltaReportJson = '[{"action":"create","xpath":"/invalid[","targetData":{"data":[{"key":"value"}]}}]'
        when: 'attempt to apply delta'
            objectUnderTest.applyChangesInDeltaReport(dataspaceName, ANCHOR_NAME_1, deltaReportJson, ContentType.JSON)
        then: 'expected exception is thrown'
            def thrownException = thrown(DataValidationException)
            assert thrownException.message == 'Error while parsing xpath expression \'/invalid[\'.'
            assert thrownException.details == 'Failed to parse at line 1 due to no viable alternative at input \'[\''
    }

    def 'Apply delta report with an unsupported action'() {
        given: 'delta report as JSON string'
            def deltaReportJson = '[{"action":"invalidAction","xpath":"/bookstore","targetData":{"categories":[{"code":"1"}]}}]'
        when: 'attempt to apply delta report'
            objectUnderTest.applyChangesInDeltaReport(dataspaceName, ANCHOR_NAME_1, deltaReportJson, ContentType.JSON)
        then: 'expected exception is thrown with correct details'
            def thrownException = thrown(DataValidationException)
            assert thrownException.message == 'Invalid \'action\' in delta report.'
            assert thrownException.details.contains('invalidAction')
            assert thrownException.details.contains('/bookstore')
    }

    def setupSchemaSetMocks(yangResources) {
        def mockYangTextSchemaSourceSet = Mock(YangTextSchemaSourceSet)
        mockYangTextSchemaSourceSetCache.get(dataspaceName, schemaSetName) >> mockYangTextSchemaSourceSet
        def yangResourceNameToContent = TestUtils.getYangResourcesAsMap(yangResources)
        def schemaContext = YangTextSchemaSourceSetBuilder.of(yangResourceNameToContent).schemaContext()
        mockYangTextSchemaSourceSet.schemaContext() >> schemaContext
    }
}
