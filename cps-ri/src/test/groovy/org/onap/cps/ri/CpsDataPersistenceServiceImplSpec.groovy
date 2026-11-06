/*
 * ============LICENSE_START=======================================================
 * Copyright (c) 2021 Bell Canada.
 * Modifications Copyright (C) 2021-2026 OpenInfra Foundation Europe.
 * Modifications Copyright (C) 2022-2026 Deutsche Telekom AG
 * ================================================================================
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * ============LICENSE_END=========================================================
*/

package org.onap.cps.ri

import org.onap.cps.api.exceptions.AnchorNotFoundException

import static org.onap.cps.api.parameters.PaginationOption.NO_PAGINATION

import com.fasterxml.jackson.databind.ObjectMapper
import org.onap.cps.api.exceptions.ConcurrencyException
import org.onap.cps.api.exceptions.DataNodeNotFoundExceptionBatch
import org.onap.cps.api.exceptions.DataValidationException
import org.onap.cps.api.model.DataNode
import org.onap.cps.api.model.DataNodeOperation
import org.onap.cps.api.parameters.FetchDescendantsOption
import org.onap.cps.impl.DataNodeBuilder
import org.onap.cps.ri.models.AnchorEntity
import org.onap.cps.ri.models.DataspaceEntity
import org.onap.cps.ri.models.FragmentEntity
import org.onap.cps.ri.repository.AnchorRepository
import org.onap.cps.ri.repository.DataspaceRepository
import org.onap.cps.ri.repository.FragmentRepository
import org.onap.cps.ri.utils.SessionManager
import org.onap.cps.utils.JsonObjectMapper
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.orm.ObjectOptimisticLockingFailureException
import spock.lang.Specification

import java.util.stream.Collectors

class CpsDataPersistenceServiceImplSpec extends Specification {

    def mockDataspaceRepository = Mock(DataspaceRepository)
    def mockAnchorRepository = Mock(AnchorRepository)
    def mockFragmentRepository = Mock(FragmentRepository)
    def jsonObjectMapper = new JsonObjectMapper(new ObjectMapper())
    def mockSessionManager = Mock(SessionManager)
    def someCause = Mock(Throwable)

    def objectUnderTest = Spy(new CpsDataPersistenceServiceImpl(mockDataspaceRepository, mockAnchorRepository,
            mockFragmentRepository, jsonObjectMapper, mockSessionManager))

    static def anchorEntity = new AnchorEntity(id: 123, dataspace: new DataspaceEntity(id: 1))

    def setup() {
        mockAnchorRepository.getByDataspaceAndName(_, _) >> anchorEntity
        mockFragmentRepository.prefetchDescendantsOfFragmentEntities(_, _) >> { fetchDescendantsOption, fragmentEntities -> fragmentEntities }
        mockFragmentRepository.findListByAnchorAndXpath(_, [] as Set) >> []
    }

    def 'Storing data nodes individually when batch operation fails'(){
        given: 'two data nodes and supporting repository mock behavior'
            def dataNode1 = createDataNodeAndMockRepositoryMethodSupportingIt('xpath1','OK')
            def dataNode2 = createDataNodeAndMockRepositoryMethodSupportingIt('xpath2','OK')
        and: 'the batch store operation will fail'
            mockFragmentRepository.saveAll(*_) >> { throw new DataIntegrityViolationException("Exception occurred") }
        when: 'trying to store data nodes'
            objectUnderTest.storeDataNodes('dataSpaceName', 'anchorName', [dataNode1, dataNode2])
        then: 'the two data nodes are saved individually'
            2 * mockFragmentRepository.save(_)
    }

    def 'Handling of ObjectOptimisticLockingFailureException (caused by concurrent updates) during patch operation for data nodes.'() {
        given: 'the system can update one datanode and has two more datanodes that throw an exception while updating'
            def dataNodes = createDataNodesAndMockRepositoryMethodSupportingThem([
                    '/node1': 'OK',
                    '/node2': 'EXCEPTION',
                    '/node3': 'EXCEPTION'])
            def updatedLeavesPerXPath = dataNodes.stream()
                    .collect(Collectors.toMap(DataNode::getXpath, DataNode::getLeaves))
        and: 'the batch update will therefore also fail'
            mockFragmentRepository.saveAll(*_) >> { throw new ObjectOptimisticLockingFailureException('concurrent updates', someCause) }
        when: 'attempt batch update data nodes'
            objectUnderTest.batchUpdateDataLeaves('some-dataspace', 'some-anchor', updatedLeavesPerXPath)
        then: 'concurrency exception is thrown'
            def thrown = thrown(ConcurrencyException)
            assert thrown.message.startsWith('Concurrent Transactions: 2 data node(s)')
        and: 'the details do not contain the successful datanode'
            assert !thrown.details.contains('/node1')
        and: 'the details contain all the failed datanodes'
            assert thrown.details.contains('/node2')
            assert thrown.details.contains('/node3')
    }

    def 'Batch update data node leaves and descendants: #scenario'(){
        given: 'the fragment repository returns fragment entities related to the xpath inputs'
            mockFragmentRepository.findByAnchorAndXpathIn(_, ['/test/xpath'] as Set) >> [
                    new FragmentEntity(1, '/test/xpath', null, "{\"id\":\"testId\"}", anchorEntity, [] as Set)
            ]
            mockFragmentRepository.findByAnchorAndXpathIn(_, ['/test/xpath1', '/test/xpath2'] as Set) >> [
                    new FragmentEntity(1, '/test/xpath1', null, "{\"id\":\"testId1\"}", anchorEntity, [] as Set),
                    new FragmentEntity(2, '/test/xpath2', null, "{\"id\":\"testId2\"}", anchorEntity, [] as Set)
            ]
        when: 'replace data node tree'
            objectUnderTest.batchUpdateDataLeaves('dataspaceName', 'anchorName',
                    dataNodes.stream().collect(Collectors.toMap(DataNode::getXpath, DataNode::getLeaves)))
        then: 'call fragment repository save all method'
            1 * mockFragmentRepository.saveAll({fragmentEntities ->
                assert fragmentEntities.sort() == expectedFragmentEntities.sort()
                assert fragmentEntities.size() == expectedSize
            })
        where: 'the following Data Type is passed'
            scenario                         | dataNodes                                                                                                                              | expectedSize || expectedFragmentEntities
            'one data node in list'          | [new DataNode(xpath: '/test/xpath', leaves: ['id': 'testId'])]                                                                         | 1            || [new FragmentEntity(xpath: '/test/xpath', attributes: '{"id":"testId"}', anchor: anchorEntity)]
            'multiple data nodes'            | [new DataNode(xpath: '/test/xpath1', leaves: ['id': 'newTestId1']), new DataNode(xpath: '/test/xpath2', leaves: ['id': 'newTestId2'])] | 2            || [new FragmentEntity(xpath: '/test/xpath2', attributes: '{"id":"newTestId2"}', anchor: anchorEntity), new FragmentEntity(xpath: '/test/xpath1', attributes: '{"id":"newTestId1"}', anchor: anchorEntity)]
    }

    def 'Batch update data node leaves and descendants fails when fragment entity is not found'() {
        given: 'leaf nodes to update'
            def leafNodes = ['/test/xpath': ['id': 'invalid-id']]
        and: 'the fragment repository returns no fragment entities'
            mockFragmentRepository.findByAnchorAndXpathIn(anchorEntity, ['/test/xpath'] as Set) >> []
        and: 'the fragment repository returns no fragments for list nodes'
            mockFragmentRepository.findListByAnchorAndXpath(anchorEntity, '/test/xpath') >> []
        when: 'attempt to batch update data node leaves'
            objectUnderTest.batchUpdateDataLeaves('dataspaceName', 'anchorName', leafNodes)
        then: 'expected exception is thrown with correct message'
            def thrown = thrown(DataNodeNotFoundExceptionBatch)
            assert thrown.message == 'DataNode not found'
    }

    def 'Batch update data node leaves with delta merges source and target leaves'() {
        given: 'the fragment repository returns a fragment entity with existing attributes'
            mockFragmentRepository.findByAnchorAndXpathIn(_, ['/test/xpath'] as Set) >> [
                    new FragmentEntity(1, '/test/xpath', null, '{"title":"Matilda","price":20,"lang":"English"}', anchorEntity, [] as Set)
            ]
        when: 'batch update data node leaves with delta is invoked with a changed price, leaving lang untouched'
            objectUnderTest.batchUpdateDataLeavesWithDelta('dataspaceName', 'anchorName',
                    ['/test/xpath': ['title': 'Matilda', 'price': 20]],
                    ['/test/xpath': ['title': 'Matilda', 'price': 25]])
        then: 'the fragment is saved with the target leaf value applied and unrelated existing leaves preserved'
            1 * mockFragmentRepository.saveAll({ fragmentEntities ->
                def updatedAttributes = jsonObjectMapper.convertJsonString(fragmentEntities[0].attributes, Map)
                assert updatedAttributes == ['title': 'Matilda', 'price': 25, 'lang': 'English']
            })
    }

    def 'Batch update root leaves with delta and existing descendants'() {
        given: 'a bookstore root with an existing book'
            def bookFragment = new FragmentEntity(xpath: "/bookstore/book[@title='Matilda']",
                    attributes: '{"title":"Matilda","price":20}', anchor: anchorEntity, childFragments: [] as Set)
            def rootFragment = new FragmentEntity(xpath: '/bookstore', attributes: '{"name":"Easons"}',
                    anchor: anchorEntity, childFragments: [bookFragment] as Set)
            mockFragmentRepository.findByAnchorAndXpathIn(anchorEntity, ['/bookstore'] as Set) >> [rootFragment]
        when: 'the delta updates the bookstore name'
            objectUnderTest.batchUpdateDataLeavesWithDelta('dataspaceName', 'anchorName',
                    ['/bookstore': ['name': 'Easons']], ['/bookstore': ['name': 'Waterstones']])
        then: 'the root is saved with the target name and its original book unchanged'
            1 * mockFragmentRepository.saveAll({ fragmentEntities ->
                assert fragmentEntities.size() == 1
                assert fragmentEntities[0].is(rootFragment)
                assert jsonObjectMapper.convertJsonString(rootFragment.attributes, Map) == [name: 'Waterstones']
                assert rootFragment.childFragments.size() == 1
                assert rootFragment.childFragments.iterator().next().is(bookFragment)
                assert bookFragment.attributes == '{"title":"Matilda","price":20}'
            })
    }

    def 'Batch update data node leaves with delta removes a leaf that is absent from the target'() {
        given: 'the fragment repository returns a fragment entity whose leaves match the delta source side'
            mockFragmentRepository.findByAnchorAndXpathIn(_, ['/test/xpath'] as Set) >> [
                    new FragmentEntity(1, '/test/xpath', null, '{"title":"Matilda","price":20,"lang":"English"}', anchorEntity, [] as Set)
            ]
        when: 'batch update data node leaves with delta removes the lang leaf and updates price'
            objectUnderTest.batchUpdateDataLeavesWithDelta('dataspaceName', 'anchorName',
                    ['/test/xpath': ['title': 'Matilda', 'price': 20, 'lang': 'English']],
                    ['/test/xpath': ['title': 'Matilda', 'price': 25]])
        then: 'the fragment is saved without the removed leaf'
            1 * mockFragmentRepository.saveAll({ fragmentEntities ->
                def updatedAttributes = jsonObjectMapper.convertJsonString(fragmentEntities[0].attributes, Map)
                assert !updatedAttributes.containsKey('lang')
                assert updatedAttributes['title'] == 'Matilda'
                assert updatedAttributes['price'] == 25
            })
    }

    def 'Batch update data node leaves with delta with every leaf removed'() {
        given: 'the fragment repository returns a fragment entity with a single leaf'
            mockFragmentRepository.findByAnchorAndXpathIn(_, ['/test/xpath'] as Set) >> [
                    new FragmentEntity(1, '/test/xpath', null, '{"name":"Easons"}', anchorEntity, [] as Set)
            ]
        when: 'batch update data node leaves with delta removes that leaf'
            objectUnderTest.batchUpdateDataLeavesWithDelta('dataspaceName', 'anchorName', ['/test/xpath': ['name': 'Easons']], [:])
        then: 'the fragment is saved with an empty JSON object as attributes'
            1 * mockFragmentRepository.saveAll({ fragmentEntities -> fragmentEntities[0].attributes == '{}' })
    }

    def 'Batch update data node leaves with delta with #scenario'() {
        given: 'the fragment repository returns a fragment entity'
            mockFragmentRepository.findByAnchorAndXpathIn(_, ['/test/xpath'] as Set) >> [
                    new FragmentEntity(1, '/test/xpath', null, existingAttributes, anchorEntity, [] as Set)
            ]
        when: 'batch update data node leaves with delta removes the price leaf'
            objectUnderTest.batchUpdateDataLeavesWithDelta('dataspaceName', 'anchorName',
                    ['/test/xpath': ['title': 'Matilda', 'price': sourcePrice]], ['/test/xpath': ['title': 'Matilda']])
        then: 'the fragment is saved with the expected leaves'
            1 * mockFragmentRepository.saveAll({ fragmentEntities ->
                jsonObjectMapper.convertJsonString(fragmentEntities[0].attributes, Map) == expectedLeaves
            })
        where: 'the following data was used'
            scenario                            | existingAttributes    | sourcePrice || expectedLeaves
            'the leaf has already been removed' | '{"title":"Matilda"}' | 20          || ['title': 'Matilda']
            'the stored attributes are blank'   | ''                    | 20          || ['title': 'Matilda']
            'the stored attributes are null'    | null                  | 20          || ['title': 'Matilda']
    }

    def 'Batch update data node leaves with delta fails when a fragment entity is not found'() {
        given: 'the fragment repository returns no fragment entities for the requested xpath'
            mockFragmentRepository.findByAnchorAndXpathIn(_, ['/test/xpath'] as Set) >> []
        and: 'the fragment repository returns no fragments for list nodes'
            mockFragmentRepository.findListByAnchorAndXpath(_, '/test/xpath') >> []
        when: 'attempt to batch update data node leaves with delta'
            objectUnderTest.batchUpdateDataLeavesWithDelta('dataspaceName', 'anchorName',
                    ['/test/xpath': ['title': 'Matilda']], ['/test/xpath': ['title': 'Matilda']])
        then: 'expected exception is thrown'
            def thrown = thrown(DataNodeNotFoundExceptionBatch)
            assert thrown.message == 'DataNode not found'
    }

    def 'Batch update data node leaves with delta and a partially missing batch'() {
        given: 'one requested fragment exists and the other is missing'
            def existingFragment = new FragmentEntity(xpath: '/test/xpath1', attributes: '{"price":20}',
                    anchor: anchorEntity, childFragments: [] as Set)
            mockFragmentRepository.findByAnchorAndXpathIn(anchorEntity, ['/test/xpath1', '/test/xpath2'] as Set) >>
                    [existingFragment]
            mockFragmentRepository.findListByAnchorAndXpath(anchorEntity, '/test/xpath2') >> []
        when: 'the delta requests updates to both fragments'
            objectUnderTest.batchUpdateDataLeavesWithDelta('dataspaceName', 'anchorName',
                    ['/test/xpath1': [price: 20]], ['/test/xpath1': [price: 25], '/test/xpath2': [price: 30]])
        then: 'only the missing xpath is reported'
            def result = thrown(DataNodeNotFoundExceptionBatch)
            assert result.notFoundXpaths == ['/test/xpath2'] as Set
        and: 'the existing fragment is neither modified nor saved'
            assert existingFragment.attributes == '{"price":20}'
            0 * mockFragmentRepository.saveAll(_)
            0 * mockFragmentRepository.save(_)
    }

    def 'Handling of ObjectOptimisticLockingFailureException (caused by concurrent updates) during update data nodes and descendants.'() {
        given: 'the system can update one datanode and has two more datanodes that throw an exception while updating'
            def dataNodes = createDataNodesAndMockRepositoryMethodSupportingThem([
                '/node1': 'OK',
                '/node2': 'EXCEPTION',
                '/node3': 'EXCEPTION'])
        and: 'the batch update will therefore also fail'
            mockFragmentRepository.saveAll(*_) >> { throw new ObjectOptimisticLockingFailureException('concurrent updates', someCause) }
        when: 'attempt batch update data nodes'
            objectUnderTest.updateDataNodesAndDescendants('some-dataspace', 'some-anchor', dataNodes)
        then: 'concurrency exception is thrown'
            def thrown = thrown(ConcurrencyException)
            assert thrown.message.startsWith('Concurrent Transactions: 2 data node(s)')
        and: 'the details do not contain the successful datanode'
            assert !thrown.details.contains('/node1')
        and: 'the details contain all the failed datanodes'
            assert thrown.details.contains('/node2')
            assert thrown.details.contains('/node3')
    }

    def 'Handling of ObjectOptimisticLockingFailureException (caused by concurrent updates) when individual retry is disabled.'() {
        given: 'the system can update one datanode and has two more datanodes that throw an exception while updating'
            def dataNodes = createDataNodesAndMockRepositoryMethodSupportingThem([
                '/node1': 'OK',
                '/node2': 'EXCEPTION',
                '/node3': 'EXCEPTION'])
        and: 'the batch update will fail'
            mockFragmentRepository.saveAll(*_) >> { throw new ObjectOptimisticLockingFailureException('concurrent updates', someCause) }
        when: 'attempt batch update data nodes without retry'
            objectUnderTest.updateDataNodesAndDescendantsWithoutRetry('some-dataspace', 'some-anchor', dataNodes)
        then: 'concurrency exception is thrown for the whole batch'
            def thrown = thrown(ConcurrencyException)
            assert thrown.message.startsWith('Concurrent Transactions: 3 data node(s)')
        and: 'the details contain all the data nodes of the batch'
            assert thrown.details.contains('/node1')
            assert thrown.details.contains('/node2')
            assert thrown.details.contains('/node3')
        and: 'no data node is saved individually'
            0 * mockFragmentRepository.save(_)
    }

    def 'Retrieving a data node with a property JSON value of #scenario'() {
        given: 'the db has a fragment with an attribute property JSON value of #scenario'
            mockFragmentWithJson("{\"some attribute\": ${dataString}}")
        when: 'getting the data node represented by this fragment'
            def dataNode = objectUnderTest.getDataNodes('my-dataspace', 'my-anchor',
                    '/parent-01', FetchDescendantsOption.INCLUDE_ALL_DESCENDANTS)
        then: 'the leaf is of the correct value and data type'
            def attributeValue = dataNode[0].leaves.get('some attribute')
            assert attributeValue == expectedValue
            assert attributeValue.class == expectedDataClass
        where: 'the following Data Type is passed'
            scenario                              | dataString            || expectedValue     | expectedDataClass
            'just numbers'                        | '15174'               || 15174             | Integer
            'number with dot'                     | '15174.32'            || 15174.32          | Double
            'number with 0 value after dot'       | '15174.0'             || 15174.0           | Double
            'number with 0 value before dot'      | '0.32'                || 0.32              | Double
            'number higher than max int'          | '2147483648'          || 2147483648        | Long
            'just text'                           | '"Test"'              || 'Test'            | String
            'number with exponent'                | '1.2345e5'            || 1.2345e5          | Double
            'number higher than max int with dot' | '123456789101112.0'   || 123456789101112.0 | Double
            'text and numbers'                    | '"String = \'1234\'"' || "String = '1234'" | String
            'number as String'                    | '"12345"'             || '12345'           | String
    }

    def 'Retrieving a data node with invalid JSON'() {
        given: 'a fragment with invalid JSON'
            mockFragmentWithJson('{invalid json')
        when: 'getting the data node represented by this fragment'
            objectUnderTest.getDataNodes('my-dataspace', 'my-anchor',
                    '/parent-01', FetchDescendantsOption.INCLUDE_ALL_DESCENDANTS)
        then: 'a data validation exception is thrown'
            thrown(DataValidationException)
    }

    def 'Retrieving multiple data nodes.'() {
        given: 'fragment repository returns a collection of fragments'
            mockFragmentRepository.findByAnchorAndXpathIn(anchorEntity, ['/xpath1', '/xpath2'] as Set) >> [
                new FragmentEntity(1, '/xpath1', null, null, anchorEntity, [] as Set),
                new FragmentEntity(2, '/xpath2', null, null, anchorEntity, [] as Set)
            ]
        when: 'getting data nodes for 2 xpaths'
            def result = objectUnderTest.getDataNodesForMultipleXpaths('some-dataspace', 'some-anchor', ['/xpath1', '/xpath2'], FetchDescendantsOption.INCLUDE_ALL_DESCENDANTS)
        then: '2 data nodes are returned'
            assert result.size() == 2
    }

    def 'Query data nodes across anchors.'() {
        given: 'the fragment repository returns three fragments on two anchors (as unloaded anchors)'
            mockFragmentRepository.findByDataspaceAndCpsPath(_, _, []) >> [
                new FragmentEntity(1, '/xpath1', null, null, new AnchorEntity(id: 11), [] as Set),
                new FragmentEntity(2, '/xpath2', null, null, new AnchorEntity(id: 11), [] as Set),
                new FragmentEntity(3, '/xpath3', null, null, new AnchorEntity(id: 22), [] as Set)
            ]
        when: 'data nodes are queried across all anchors'
            def result = objectUnderTest.queryDataNodesAcrossAnchors('my-dataspace', '/xpath', FetchDescendantsOption.OMIT_DESCENDANTS, NO_PAGINATION)
        then: 'both anchors are fetched with a single repository call'
            1 * mockAnchorRepository.findAllById([11L, 22L] as Set) >> [
                new AnchorEntity(id: 11, name: 'anchor-1', dataspace: new DataspaceEntity(name: 'my-dataspace')),
                new AnchorEntity(id: 22, name: 'anchor-2', dataspace: new DataspaceEntity(name: 'my-dataspace'))
            ]
        and: 'each data node carries the name of its fetched anchor and dataspace'
            assert result.collect { it.anchorName } == ['anchor-1', 'anchor-1', 'anchor-2']
            assert result.every { it.dataspace == 'my-dataspace' }
    }

    def 'Query data nodes across anchors with missing anchor in repository.'() {
        given: 'the fragment repository returns three fragments referencing two anchors'
            mockFragmentRepository.findByDataspaceAndCpsPath(_, _, []) >> [
                new FragmentEntity(1, '/xpath1', null, null, new AnchorEntity(id: 11), [] as Set),
                new FragmentEntity(2, '/xpath2', null, null, new AnchorEntity(id: 11), [] as Set),
                new FragmentEntity(3, '/xpath3', null, null, new AnchorEntity(id: 22), [] as Set)
            ]
        when: 'data nodes are queried but findAllById returns only one anchor (simulating deleted anchor or concurrent issue)'
            def result = objectUnderTest.queryDataNodesAcrossAnchors('my-dataspace', '/xpath', FetchDescendantsOption.OMIT_DESCENDANTS, NO_PAGINATION)
        then: 'the anchor repository returns only the first anchor (missing the second)'
            1 * mockAnchorRepository.findAllById([11L, 22L] as Set) >> [
                new AnchorEntity(id: 11, name: 'anchor-1', dataspace: new DataspaceEntity(name: 'my-dataspace'))
            ]
        and: 'expected exception is thrown'
            thrown(AnchorNotFoundException)
    }

    def 'start session'() {
        when: 'start session'
            objectUnderTest.startSession()
        then: 'the session manager method to start session is invoked'
            1 * mockSessionManager.startSession()
    }

    def 'close session'() {
        given: 'session ID'
            def someSessionId = 'someSessionId'
        when: 'close session method is called with session ID as parameter'
            objectUnderTest.closeSession(someSessionId)
        then: 'the session manager method to close session is invoked with parameter'
            1 * mockSessionManager.closeSession(someSessionId, mockSessionManager.WITH_COMMIT)
    }

    def 'Lock anchor.'(){
        when: 'lock anchor method is called with anchor entity details'
            objectUnderTest.lockAnchor('mySessionId', 'myDataspaceName', 'myAnchorName', 123L)
        then: 'the session manager method to lock anchor is invoked with same parameters'
            1 * mockSessionManager.lockAnchor('mySessionId', 'myDataspaceName', 'myAnchorName', 123L)
    }

    def 'Replace data node and descendants: #scenario'(){
        given: 'the fragment repository returns fragment entities related to the xpath inputs'
            mockFragmentRepository.findByAnchorAndXpathIn(_, [] as Set) >> []
            mockFragmentRepository.findByAnchorAndXpathIn(_, ['/test/xpath'] as Set) >> [
                new FragmentEntity(1, '/test/xpath', null, '{"id":"testId"}', anchorEntity, [] as Set)
            ]
        when: 'replace data node tree'
            objectUnderTest.updateDataNodesAndDescendants('dataspaceName', 'anchorName', dataNodes)
        then: 'call fragment repository save all method'
            1 * mockFragmentRepository.saveAll({fragmentEntities -> assert fragmentEntities as List == expectedFragmentEntities})
        where: 'the following Data Type is passed'
            scenario                         | dataNodes                                                                          || expectedFragmentEntities
            'empty data node list'           | []                                                                                 || []
            'one data node in list'          | [new DataNode(xpath: '/test/xpath', leaves: ['id': 'testId'], childDataNodes: [])] || [new FragmentEntity(xpath: '/test/xpath', attributes: '{"id":"testId"}', anchor: anchorEntity, childFragments: [])]
    }

    def 'Replace data nodes on an empty anchor with a top-level xpath.'() {
        given: 'the fragment repository finds no existing data nodes'
            mockFragmentRepository.findByAnchorAndXpathIn(_, ['/bookstore'] as Set) >> []
            mockFragmentRepository.findListByAnchorAndXpath(_, '/bookstore') >> []
            mockFragmentRepository.findRootsByAnchorId(_) >> []
        and: 'a top-level data node to be created'
            def dataNode = new DataNode(xpath: '/bookstore', leaves: ['id': 'newId'], childDataNodes: [])
        when: 'the data node tree is replaced'
            def result = objectUnderTest.updateDataNodesAndDescendants('some-dataspace', 'some-anchor', [dataNode])
        then: 'the data-node operation is creation'
            assert result == DataNodeOperation.CREATE
        and: 'the new data node is persisted'
            1 * mockFragmentRepository.saveAll({ fragmentEntities ->
                assert fragmentEntities*.xpath == ['/bookstore']
            })
    }

    def 'Replace data nodes on an empty anchor with a non-top-level xpath.'() {
        given: 'the fragment repository finds no existing data nodes and no anchor roots'
            mockFragmentRepository.findByAnchorAndXpathIn(_, ['/bookstore/categories'] as Set) >> []
            mockFragmentRepository.findListByAnchorAndXpath(_, '/bookstore/categories') >> []
            mockFragmentRepository.findRootsByAnchorId(_) >> []
        and: 'a data node whose xpath implies a missing, non-root parent'
            def dataNode = new DataNode(xpath: '/bookstore/categories', leaves: ['id': 'newId'], childDataNodes: [])
        when: 'the data node tree is updated'
            objectUnderTest.updateDataNodesAndDescendants('some-dataspace', 'some-anchor', [dataNode])
        then: 'a data node not found batch exception is thrown'
            thrown(DataNodeNotFoundExceptionBatch)
        and: 'no data node is persisted'
            0 * mockFragmentRepository.saveAll(_)
    }

    def 'Replace data nodes on a populated anchor with a new xpath.'() {
        given: 'the fragment repository finds no data for the requested xpath'
            mockFragmentRepository.findByAnchorAndXpathIn(_, ['/new/xpath'] as Set) >> []
            mockFragmentRepository.findListByAnchorAndXpath(_, '/new/xpath') >> []
        and: 'the anchor contains data at another xpath'
            mockFragmentRepository.findRootsByAnchorId(_) >> [new FragmentEntity(xpath: '/existing')]
        and: 'a data node to update'
            def dataNode = new DataNode(xpath: '/new/xpath', leaves: ['id': 'newId'], childDataNodes: [])
        when: 'the data node tree is updated'
            objectUnderTest.updateDataNodesAndDescendants('some-dataspace', 'some-anchor', [dataNode])
        then: 'a data node not found batch exception is thrown'
            thrown(DataNodeNotFoundExceptionBatch)
        and: 'no new data node is persisted'
            0 * mockFragmentRepository.saveAll(_)
    }

    def 'Replace data nodes and descendants'() {
        given: 'the fragment repository returns fragment entities related to the xpath inputs'
            mockFragmentRepository.findByAnchorAndXpathIn(_, ['/test/xpath1', '/test/xpath2'] as Set) >> [
                new FragmentEntity(1, '/test/xpath1', null, null, anchorEntity, [] as Set),
                new FragmentEntity(2, '/test/xpath2', null, null, anchorEntity, [] as Set)
            ]
        and: 'some data nodes with descendants'
            def dataNode1 = new DataNode(xpath: '/test/xpath1', leaves: ['id': 'testId1'], childDataNodes: [new DataNode(xpath: '/test/xpath1/child', leaves: ['id': 'childTestId1'])])
            def dataNode2 = new DataNode(xpath: '/test/xpath2', leaves: ['id': 'testId2'], childDataNodes: [new DataNode(xpath: '/test/xpath2/child', leaves: ['id': 'childTestId2'])])
        when: 'the fragment entities are update by the data nodes'
            def result = objectUnderTest.updateDataNodesAndDescendants('dataspace', 'anchor', [dataNode1, dataNode2])
        then: 'call fragment repository save all method is called with the updated fragments'
            1 * mockFragmentRepository.saveAll({fragmentEntities -> {
                assert fragmentEntities.size() == 2
                def fragmentEntityPerXpath = fragmentEntities.collectEntries { [it.xpath, it] }
                assert fragmentEntityPerXpath.get('/test/xpath1').childFragments.first().attributes == '{"id":"childTestId1"}'
                assert fragmentEntityPerXpath.get('/test/xpath2').childFragments.first().attributes == '{"id":"childTestId2"}'
            }})
        and: 'the data-node operation is replacement'
            assert result == DataNodeOperation.REPLACE
    }

    def 'Replace all child data nodes of a list element with multiple child types.'() {
        given: 'a parent fragment with two existing children of different list types'
            def existingTypeA = new FragmentEntity(id: 10, xpath: "/test/parent/ListItemA[@key='1']", anchor: anchorEntity, childFragments: [] as Set)
            def existingTypeB = new FragmentEntity(id: 11, xpath: "/test/parent/ListItemB[@key='1']", anchor: anchorEntity, childFragments: [] as Set)
            def parentFragment = new FragmentEntity(id: 1, xpath: '/test/parent', anchor: anchorEntity, childFragments: [existingTypeA, existingTypeB] as Set)
            mockFragmentRepository.findByAnchorIdAndXpath(_, '/test/parent') >> parentFragment
        and: 'new children of ListItemA with a new list item under ListItemA without ListItemB'
            def updatedTypeA = new DataNode(xpath: "/test/parent/ListItemA[@key='1']", leaves: ['key': '1', 'value': 'updated'])
            def newTypeA     = new DataNode(xpath: "/test/parent/ListItemA[@key='2']", leaves: ['key': '2', 'value': 'new'])
        when: 'attempt to replace child nodes'
            objectUnderTest.replaceAllChildDataNodes('my-dataspace', 'my-anchor', '/test/parent', [updatedTypeA, newTypeA])
        then: 'the parent is saved with exactly the two ListItemA children and ListItemB     is deleted'
            1 * mockFragmentRepository.save({ FragmentEntity saved ->
                assert saved.childFragments.size() == 2
                assert saved.childFragments.collect { it.xpath }.toSet() ==
                    ["/test/parent/ListItemA[@key='1']", "/test/parent/ListItemA[@key='2']"].toSet()
            })
    }

    def createDataNodeAndMockRepositoryMethodSupportingIt(xpath, scenario) {
        def dataNode = new DataNodeBuilder().withXpath(xpath).build()
        def fragmentEntity = new FragmentEntity(xpath: xpath, childFragments: [])
        mockFragmentRepository.findByAnchorIdAndXpath(_, xpath) >> fragmentEntity
        if ('EXCEPTION' == scenario) {
            mockFragmentRepository.save(fragmentEntity) >> { throw new ObjectOptimisticLockingFailureException('concurrent updates', someCause) }
        }
        return dataNode
    }

    def createDataNodesAndMockRepositoryMethodSupportingThem(Map<String, String> xpathToScenarioMap) {
        def dataNodes = []
        def fragmentEntities = []
        def fragmentId = 1
        xpathToScenarioMap.each {
            def xpath = it.key
            def scenario = it.value
            def dataNode = new DataNodeBuilder().withXpath(xpath).build()
            dataNodes.add(dataNode)
            def fragmentEntity = new FragmentEntity(id: fragmentId, anchor: anchorEntity, xpath: xpath, childFragments: [])
            fragmentEntities.add(fragmentEntity)
            if ('EXCEPTION' == scenario) {
                mockFragmentRepository.save(fragmentEntity) >> { throw new ObjectOptimisticLockingFailureException('concurrent updates', someCause) }
            }
            fragmentId++
        }
        mockFragmentRepository.findByAnchorAndXpathIn(_, xpathToScenarioMap.keySet()) >> fragmentEntities
        return dataNodes
    }

    def mockFragmentWithJson(json) {
        def fragmentEntity = new FragmentEntity(456, '/parent-01', null, json, anchorEntity, [] as Set)
        mockFragmentRepository.findByAnchorAndXpathIn(_, ['/parent-01'] as Set) >> [fragmentEntity]
    }

}
