/*
 *  ============LICENSE_START=======================================================
 *  Copyright (C) 2023-2025 Nordix Foundation
 *  Modifications Copyright (C) 2024-2026 Deutsche Telekom AG
 *  ================================================================================
 *  Licensed under the Apache License, Version 2.0 (the 'License');
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an 'AS IS' BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 *
 *  SPDX-License-Identifier: Apache-2.0
 *  ============LICENSE_END=========================================================
 */

package org.onap.cps.integration.functional.cps

import java.time.OffsetDateTime
import org.onap.cps.api.CpsAnchorService
import org.onap.cps.integration.base.FunctionalSpecBase
import org.onap.cps.api.parameters.FetchDescendantsOption
import org.onap.cps.api.exceptions.AlreadyDefinedException
import org.onap.cps.api.exceptions.AnchorNotFoundException
import org.onap.cps.utils.ContentType


class AnchorServiceIntegrationSpec extends FunctionalSpecBase {

    CpsAnchorService objectUnderTest

    def setup() { objectUnderTest = cpsAnchorService }

    def 'Anchor CRUD operations.'() {
        when: 'an anchor is created'
            objectUnderTest.createAnchor(GENERAL_TEST_DATASPACE, BOOKSTORE_SCHEMA_SET, 'newAnchor')
        then: 'the anchor be read'
            assert objectUnderTest.getAnchor(GENERAL_TEST_DATASPACE, 'newAnchor').name == 'newAnchor'
        and: 'it can be deleted'
            objectUnderTest.deleteAnchor(GENERAL_TEST_DATASPACE,'newAnchor')
        then: 'the anchor no longer exists i.e. an exception is thrown if an attempt is made to retrieve it'
            def thrown = null
            try {
                objectUnderTest.getAnchor(GENERAL_TEST_DATASPACE, 'newAnchor')
            } catch(Exception exception) {
                thrown = exception
            }
            assert thrown instanceof AnchorNotFoundException
    }

    def 'Filtering multiple anchors.'() {
        when: '2 anchors with bookstore schema set are created'
            objectUnderTest.createAnchor(GENERAL_TEST_DATASPACE, BOOKSTORE_SCHEMA_SET, 'anchor1')
            objectUnderTest.createAnchor(GENERAL_TEST_DATASPACE, BOOKSTORE_SCHEMA_SET, 'anchor2')
        and: '1 anchor with "other" schema set is created'
            createStandardBookStoreSchemaSet(GENERAL_TEST_DATASPACE, 'otherSchemaSet')
            objectUnderTest.createAnchor(GENERAL_TEST_DATASPACE, 'otherSchemaSet', 'anchor3')
        then: 'there are 3 anchors in the general test database'
            assert objectUnderTest.getAnchors(GENERAL_TEST_DATASPACE).size() == 3
        and: 'there are 2 anchors associated with bookstore schema set'
            assert objectUnderTest.getAnchorsBySchemaSetName(GENERAL_TEST_DATASPACE, BOOKSTORE_SCHEMA_SET).size() == 2
        and: 'there is 1 anchor associated with other schema set'
            assert objectUnderTest.getAnchorsBySchemaSetName(GENERAL_TEST_DATASPACE, 'otherSchemaSet').size() == 1
    }

    def 'Get anchors returns all anchors'() {
        when: 'anchor service is invoked'
            def result = objectUnderTest.getAnchors(GENERAL_TEST_DATASPACE, null, null, null)
        then: 'all 3 anchors are returned'
            assert result.size() == 3
    }

    def 'Get anchors with pagination returns anchors with #scenario.'() {
        when: 'anchor service is called with the given schema set names and page parameters'
            def result = objectUnderTest.getAnchors(GENERAL_TEST_DATASPACE, schemaSetNames, pageIndex, pageSize)
        then: 'the expected number of anchors is returned'
            assert result.size() == expectedAnchors
        where: 'the following pagination and schema set name combinations are used'
            scenario                          | schemaSetNames         | pageIndex | pageSize || expectedAnchors
            'no schema set name, page 1 of 2' | null                   | 1         | 2        || 2
            'schema set name, page 1'         | ['bookstoreSchemaSet'] | 1         | 2        || 2
    }

    def 'Get anchors filtered by schema set names without pagination and #scenario.'() {
        when: 'anchor service is invoked'
            def result = objectUnderTest.getAnchors(GENERAL_TEST_DATASPACE, schemaSetNames, null, null)
        then: 'the expected number of anchors is returned'
            assert result.size() == expectedAnchors
        where: 'the following schema set filters are used'
            scenario              | schemaSetNames                           || expectedAnchors
            'single schema set'   | ['bookstoreSchemaSet']                   || 2
            'multiple schema set' | ['bookstoreSchemaSet', 'otherSchemaSet'] || 3
    }

    def 'Querying anchor(name)s (depends on previous test!).'() {
        expect: 'there are now 3 anchors using the "stores" module (both schema sets use the same modules)'
            assert objectUnderTest.queryAnchorNames(GENERAL_TEST_DATASPACE, ['stores', 'bookstore-types']).size() == 3
        and: 'there are no anchors using both "stores" and a "unused-model"'
            assert objectUnderTest.queryAnchorNames(GENERAL_TEST_DATASPACE, ['stores', 'unused-model']).size() == 0
    }

    def 'Duplicate anchors.'() {
        given: 'an anchor is created'
            objectUnderTest.createAnchor(GENERAL_TEST_DATASPACE, BOOKSTORE_SCHEMA_SET, 'newAnchor')
        when: 'attempt to create another anchor with the same name'
            objectUnderTest.createAnchor(GENERAL_TEST_DATASPACE, BOOKSTORE_SCHEMA_SET, 'newAnchor')
        then: 'an exception is thrown that the anchor already is defined'
            thrown(AlreadyDefinedException)
        cleanup:
            objectUnderTest.deleteAnchor(GENERAL_TEST_DATASPACE, 'newAnchor')
    }

    def 'Query anchors without any known modules'() {
        when: 'querying for anchors with #scenario'
            def result = objectUnderTest.queryAnchorNames(GENERAL_TEST_DATASPACE, ['unknownModule'])
        then: 'an empty result is returned (no error)'
            assert result == []
    }

    def 'Update anchor schema set.'() {
        when: 'a new schema set with tree yang model is created'
            def newTreeYangModelAsString = readResourceDataFile('tree/new-test-tree.yang')
            cpsModuleService.createSchemaSet(GENERAL_TEST_DATASPACE, 'newTreeSchemaSet', [tree: newTreeYangModelAsString])
        then: 'an anchor with new schema set is created'
            objectUnderTest.createAnchor(GENERAL_TEST_DATASPACE, 'newTreeSchemaSet', 'anchor4')
        and: 'the new tree datanode is saved'
            def treeJsonData = readResourceDataFile('tree/new-test-tree.json')
            cpsDataService.saveData(GENERAL_TEST_DATASPACE, 'anchor4', treeJsonData, OffsetDateTime.now())
        and: 'saved tree data node can be retrieved by its normalized xpath'
            def branchName = cpsDataService.getDataNodes(GENERAL_TEST_DATASPACE, 'anchor4', "/test-tree/branch", FetchDescendantsOption.DIRECT_CHILDREN_ONLY)[0].leaves['name']
            assert branchName == 'left'
        and: 'a another schema set with updated tree yang model is created'
            def updatedTreeYangModelAsString = readResourceDataFile('tree/updated-test-tree.yang')
            cpsModuleService.createSchemaSet(GENERAL_TEST_DATASPACE, 'anotherTreeSchemaSet', [tree: updatedTreeYangModelAsString])
        and: 'anchor4 schema set is updated with another schema set successfully'
            objectUnderTest.updateAnchorSchemaSet(GENERAL_TEST_DATASPACE, 'anchor4', 'anotherTreeSchemaSet')
        when: 'updated tree data node with new leaves'
            def updatedTreeJsonData = readResourceDataFile('tree/updated-test-tree.json')
            cpsDataService.updateNodeLeaves(GENERAL_TEST_DATASPACE, "anchor4", "/test-tree/branch[@name='left']", updatedTreeJsonData, OffsetDateTime.now(), ContentType.JSON)
        then: 'updated tree data node can be retrieved by its normalized xpath'
            def birdsName = cpsDataService.getDataNodes(GENERAL_TEST_DATASPACE, 'anchor4',"/test-tree/branch[@name='left']/nest", FetchDescendantsOption.DIRECT_CHILDREN_ONLY)[0].leaves['birds'] as List
            assert birdsName.size() == 3
            assert birdsName.containsAll('Night Owl', 'Raven', 'Crow')
    }

    def 'Get anchors ordering with pagination.'() {
        given: 'five anchors are created in reverse alphabetical order across two schema sets'
        def orderingTestDataspace = 'BOOKSTORE_DATASPACE_ORDERING_' + System.currentTimeMillis()
        cpsDataspaceService.createDataspace(orderingTestDataspace)
        createStandardBookStoreSchemaSet(orderingTestDataspace, 'schemaSetA')
        createStandardBookStoreSchemaSet(orderingTestDataspace, 'schemaSetB')
        def anchorsBySchemaSet = [
                'anchor-e': 'schemaSetA',
                'anchor-d': 'schemaSetB',
                'anchor-c': 'schemaSetA',
                'anchor-b': 'schemaSetB',
                'anchor-a': 'schemaSetA'
        ]
        anchorsBySchemaSet.each { anchorName, schemaSetName ->
            objectUnderTest.createAnchor(orderingTestDataspace, schemaSetName, anchorName)
        }
        when: 'anchors are retrieved across multiple pages and with schema set filtering'
        def page1 = objectUnderTest.getAnchors(orderingTestDataspace, null, 1, 2)
        def page2 = objectUnderTest.getAnchors(orderingTestDataspace, null, 2, 2)
        def page3 = objectUnderTest.getAnchors(orderingTestDataspace, null, 3, 2)
        def filteredPage1 = objectUnderTest.getAnchors(orderingTestDataspace, ['schemaSetA'], 1, 2)
        def filteredPage2 = objectUnderTest.getAnchors(orderingTestDataspace, ['schemaSetA'], 2, 2)
        then: 'each page contains the expected number of anchors'
        assert page1.size() == 2
        assert page2.size() == 2
        assert page3.size() == 1
        assert filteredPage1.size() == 2
        assert filteredPage2.size() == 1
        and: 'anchors are returned in ascending name order'
        assert page1*.name == ['anchor-a', 'anchor-b']
        assert page2*.name == ['anchor-c', 'anchor-d']
        assert page3*.name == ['anchor-e']
        and: 'schema set filtered pagination preserves ascending order'
        assert filteredPage1*.name == ['anchor-a', 'anchor-c']
        assert filteredPage2*.name == ['anchor-e']
        assert (filteredPage1 + filteredPage2)*.schemaSetName == ['schemaSetA', 'schemaSetA', 'schemaSetA']
        and: 'all pages together contain the five anchors in ascending order'
        assert (page1 + page2 + page3)*.name == [
                'anchor-a', 'anchor-b', 'anchor-c', 'anchor-d', 'anchor-e'
        ]
        cleanup: 'the test schema sets, anchors and dataspace are removed'
        cpsModuleService.deleteSchemaSetsWithCascade(orderingTestDataspace, ['schemaSetA', 'schemaSetB'])
        cpsDataspaceService.deleteDataspace(orderingTestDataspace)
    }
}
