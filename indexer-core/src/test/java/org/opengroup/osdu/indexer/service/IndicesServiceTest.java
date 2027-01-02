// Copyright 2017-2019, Schlumberger
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package org.opengroup.osdu.indexer.service;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.ElasticsearchException;
import co.elastic.clients.elasticsearch._types.ErrorCause;
import co.elastic.clients.elasticsearch._types.ErrorResponse;
import co.elastic.clients.elasticsearch._types.analysis.Analyzer;
import co.elastic.clients.elasticsearch._types.analysis.CharFilter;
import co.elastic.clients.elasticsearch.indices.*;
import co.elastic.clients.transport.endpoints.BooleanResponse;
import co.elastic.clients.transport.rest_client.RestClientTransport;
import tools.jackson.databind.ObjectMapper;
import com.google.common.reflect.TypeToken;
import com.google.gson.Gson;
import org.apache.http.HttpEntity;
import org.apache.http.HttpStatus;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.StringEntity;
import org.elasticsearch.client.Request;
import org.elasticsearch.client.Response;
import org.elasticsearch.client.RestClient;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.opengroup.osdu.core.common.logging.JaxRsDpsLog;
import org.opengroup.osdu.core.common.model.http.AppException;
import org.opengroup.osdu.core.common.model.search.IndexInfo;
import org.opengroup.osdu.core.common.search.ElasticIndexNameResolver;
import org.opengroup.osdu.indexer.cache.partitionsafe.IndexCache;
import org.opengroup.osdu.indexer.service.exception.ElasticsearchMappingException;
import org.opengroup.osdu.indexer.util.CustomIndexAnalyzerSetting;
import org.opengroup.osdu.indexer.util.ElasticAliasUtil;
import org.opengroup.osdu.indexer.util.RequestScopedElasticsearchClient;
import org.springframework.context.annotation.Lazy;
import org.springframework.test.context.junit4.SpringRunner;

import java.io.IOException;
import java.lang.reflect.Type;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static junit.framework.TestCase.assertTrue;
import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.*;
import static org.mockito.MockitoAnnotations.initMocks;
import static org.opengroup.osdu.indexer.testutils.ReflectionTestUtil.setFieldValueForClass;

@RunWith(SpringRunner.class)
public class IndicesServiceTest {
    @Mock
    private RequestScopedElasticsearchClient requestScopedClient;
    @Mock
    private ElasticIndexNameResolver elasticIndexNameResolver;
    @Mock
    private IndexCache indicesExistCache;
    @Mock
    @Lazy
    private JaxRsDpsLog log;
    @Mock
    private RestClient restClient;
    @Mock
    private Response response;
    @Mock
    private HttpEntity httpEntity;
    @Mock
    private IndexAliasService indexAliasService;
    @Mock
    private CustomIndexAnalyzerSetting customIndexAnalyzerSetting;
    @Mock
    private ElasticAliasUtil aliasUtil;
    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();
    @InjectMocks
    private IndicesServiceImpl sut;

    private ElasticsearchClient restHighLevelClient;
    private ElasticsearchIndicesClient indicesClient;
    private RestClientTransport restClientTransport;

    @Before
    public void setup() throws IOException {
        initMocks(this);
        indicesClient = mock(ElasticsearchIndicesClient.class);
        restHighLevelClient = mock(ElasticsearchClient.class);
        restClientTransport = mock(RestClientTransport.class);
        when(requestScopedClient.getClient()).thenReturn(restHighLevelClient);
        setFieldValueForClass(sut, "healthRetryThreshold", 1);
        setFieldValueForClass(sut, "healthRetrySleepPeriodInMilliseconds", 1);

        // Setup alias util mock
        when(aliasUtil.getPhysicalIndexNameForCreation(anyString())).thenAnswer(invocation -> {
            String indexName = invocation.getArgument(0);
            return indexName + "-r1";
        });
    }

    @Test
    public void create_elasticIndex() throws Exception {
        String index = "common-welldb-wellbore-1.2.0";
        CreateIndexResponse indexResponse = CreateIndexResponse.of(builder -> builder.index(index).acknowledged(true).shardsAcknowledged(true));
        ArgumentCaptor<CreateIndexRequest> createIndexRequestArgumentCaptor = ArgumentCaptor.forClass(CreateIndexRequest.class);

        when(elasticIndexNameResolver.getIndexNameFromKind(any())).thenReturn(index);
        when(restHighLevelClient.indices()).thenReturn(indicesClient);
        when(indicesClient.create(any(CreateIndexRequest.class))).thenReturn(indexResponse);
        when(customIndexAnalyzerSetting.isEnabled()).thenReturn(false);
        when(aliasUtil.createAlias(any(), anyString(), anyString())).thenReturn(true);

        // Mock the exists check
        BooleanResponse existsResponse = mock(BooleanResponse.class);
        when(existsResponse.value()).thenReturn(false);
        when(indicesClient.exists(any(ExistsRequest.class))).thenReturn(existsResponse);

        boolean response = this.sut.createIndex(restHighLevelClient, index, null,  new HashMap<>());
        assertTrue(response);
        when(this.indicesExistCache.get(index)).thenReturn(true);
        verify(this.indexAliasService, times(1)).createIndexAlias(any(), any());
        verify(indicesClient).create(createIndexRequestArgumentCaptor.capture());

        CreateIndexRequest request = createIndexRequestArgumentCaptor.getValue();
        IndexSettingsAnalysis analysis =request.settings().analysis();
        Assert.assertNull(analysis);

        // Verify the physical index is created with -r1 suffix
        assertEquals(index + "-r1", request.index());

        // Verify alias is created
        verify(aliasUtil).createAlias(any(), eq(index), eq(index + "-r1"));
    }

    @Test
    public void create_elasticIndex_with_custom_analyzer() throws Exception {
        String index = "common-welldb-wellbore-1.2.0";
        CreateIndexResponse indexResponse = CreateIndexResponse.of(builder -> builder.index(index).acknowledged(true).shardsAcknowledged(true));
        ArgumentCaptor<CreateIndexRequest> createIndexRequestArgumentCaptor = ArgumentCaptor.forClass(CreateIndexRequest.class);

        // Mock the exists check
        BooleanResponse existsResponse = mock(BooleanResponse.class);
        when(existsResponse.value()).thenReturn(false);
        when(indicesClient.exists(any(ExistsRequest.class))).thenReturn(existsResponse);

        when(elasticIndexNameResolver.getIndexNameFromKind(any())).thenReturn(index);
        when(restHighLevelClient.indices()).thenReturn(indicesClient);
        when(indicesClient.create(any(CreateIndexRequest.class))).thenReturn(indexResponse);
        when(aliasUtil.createAlias(eq(restHighLevelClient), eq(index), startsWith(index))).thenReturn(true);
        when(customIndexAnalyzerSetting.isEnabled()).thenReturn(true);

        boolean response = this.sut.createIndex(restHighLevelClient, index, null,  new HashMap<>());
        assertTrue(response);
        when(this.indicesExistCache.get(index)).thenReturn(true);
        verify(this.indexAliasService, times(1)).createIndexAlias(any(), any());
        verify(indicesClient).create(createIndexRequestArgumentCaptor.capture());

        CreateIndexRequest request = createIndexRequestArgumentCaptor.getValue();
        IndexSettingsAnalysis analysis =request.settings().analysis();
        Assert.assertNotNull(analysis);
        /*
        {
            "analyzer": {
                "osdu_custom_analyzer": {
                    "type": "custom",
                    "char_filter": ["osdu_mapping_charFilter_for_underscore", "osdu_patternReplace_charFilter_for_dot"],
                    "filter": ["lowercase"],
                    "tokenizer": "standard"
                }
            },
            "char_filter": {
                "osdu_mapping_charFilter_for_underscore": {
                    "type": "mapping",
                    "mappings": ["_=>\\\\u0020"]
                },
                "osdu_patternReplace_charFilter_for_dot": {
                    "type": "pattern_replace",
                    "pattern": "(\\\\D)\\\\.|\\\\.(?=\\\\D)",
                    "replacement": "$1 "
                }
            }
         }
         */
        Assert.assertTrue(analysis.analyzer().containsKey("osdu_custom_analyzer"));
        Analyzer analyzer = analysis.analyzer().get("osdu_custom_analyzer");
        Assert.assertTrue(analyzer.isCustom());
        Assert.assertEquals("standard", analyzer.custom().tokenizer());
        Assert.assertEquals(List.of("lowercase"), analyzer.custom().filter());
        Assert.assertEquals(List.of("osdu_mapping_charFilter_for_underscore", "osdu_patternReplace_charFilter_for_dot"),
                analyzer.custom().charFilter().stream().sorted().toList());

        Assert.assertTrue(analysis.charFilter().containsKey("osdu_mapping_charFilter_for_underscore"));
        CharFilter mappingCharFilter = analysis.charFilter().get("osdu_mapping_charFilter_for_underscore");
        Assert.assertTrue(mappingCharFilter.definition().isMapping());
        Assert.assertEquals(List.of("_=>\\u0020"), mappingCharFilter.definition().mapping().mappings());

        Assert.assertTrue(analysis.charFilter().containsKey("osdu_patternReplace_charFilter_for_dot"));
        CharFilter patternReplaceCharFilter = analysis.charFilter().get("osdu_patternReplace_charFilter_for_dot");
        Assert.assertTrue(patternReplaceCharFilter.definition().isPatternReplace());
        Assert.assertEquals("(\\D)\\.|\\.(?=\\D)", patternReplaceCharFilter.definition().patternReplace().pattern());
        Assert.assertEquals("$1 ", patternReplaceCharFilter.definition().patternReplace().replacement());
    }

    @Test
    public void custom_analyzer_comprehensive_char_filters() {
        String matchRegex = "(\\D)\\.|\\.(?=\\D)";
        String replacement = "$1 ";
        String input = "dev_tools_console.pdf";
        String output = input.replaceAll("_", " ").replaceAll(matchRegex, replacement);
        Assert.assertEquals("dev tools console pdf", output);

        // Replace dot with whitespace for non-number string
        input = "AAA.BBB";
        output = input.replaceAll("_", " ").replaceAll(matchRegex, replacement);
        Assert.assertEquals("AAA BBB", output);

        input = "AAA.12";
        output = input.replaceAll("_", " ").replaceAll(matchRegex, replacement);
        Assert.assertEquals("AAA 12", output);

        input = "100.BBB";
        output = input.replaceAll("_", " ").replaceAll(matchRegex, replacement);
        Assert.assertEquals("100 BBB", output);

        // No replacement for number string
        input = "100.12";
        output = input.replaceAll("_", " ").replaceAll(matchRegex, replacement);
        Assert.assertEquals(input, output);
    }

    @Test
    public void create_elasticIndex_fail() throws Exception {
        String index = "common-welldb-wellbore-1.2.0";
        CreateIndexResponse indexResponse = CreateIndexResponse.of(builder -> builder.shardsAcknowledged(false).acknowledged(false).index(index));

        // Mock the exists check
        BooleanResponse existsResponse = mock(BooleanResponse.class);
        when(existsResponse.value()).thenReturn(false);
        when(indicesClient.exists(any(ExistsRequest.class))).thenReturn(existsResponse);

        when(restHighLevelClient.indices()).thenReturn(indicesClient);
        when(indicesClient.create(any(CreateIndexRequest.class))).thenReturn(indexResponse);
        when(customIndexAnalyzerSetting.isEnabled()).thenReturn(false);
        boolean response = this.sut.createIndex(restHighLevelClient, index, null, new HashMap<>());
        assertFalse(response);
        verify(this.indicesExistCache, times(0)).put(any(), any());
        verify(this.aliasUtil, times(0)).createAlias(any(), any(), any());
    }

    @Test
    public void create_existingElasticIndex() throws Exception {
        String index = "common-welldb-wellbore-1.2.0";
        ErrorResponse errorResponse = ErrorResponse.of(
            responseBuilder -> responseBuilder.error(
                ErrorCause.of(errorBuilder -> errorBuilder.reason("resource_already_exists_exception")))
                .status(HttpStatus.SC_BAD_REQUEST)
        );

        ElasticsearchException existsException = new ElasticsearchException(null, errorResponse);

        // Mock the exists check - should return true since index already exists
        BooleanResponse existsResponse = mock(BooleanResponse.class);
        when(existsResponse.value()).thenReturn(true);
        when(indicesClient.exists(any(ExistsRequest.class))).thenReturn(existsResponse);

        when(restHighLevelClient.indices()).thenReturn(indicesClient);
        when(indicesClient.create(any(CreateIndexRequest.class))).thenThrow(existsException);
        when(customIndexAnalyzerSetting.isEnabled()).thenReturn(false);
        boolean response = this.sut.createIndex(restHighLevelClient, index, null, new HashMap<>());
        assertTrue(response);
        verify(this.indicesExistCache, times(1)).put(any(), any());
        verify(this.aliasUtil, times(0)).createAlias(any(), any(), any());
    }

    @Test
    public void delete_existingElasticIndex() throws Exception {
        DeleteIndexResponse deleteIndexResponse = DeleteIndexResponse.of(builder -> builder.acknowledged(true));
        GetIndexResponse getIndexResponse = mock(GetIndexResponse.class);
        Map<String, IndexState> indices = Map.of("anyIndex", IndexState.of(builder -> builder));

        doReturn(indicesClient).when(restHighLevelClient).indices();
        doReturn(deleteIndexResponse).when(indicesClient).delete(any(DeleteIndexRequest.class));
        doReturn(getIndexResponse).when(indicesClient).get(any(GetIndexRequest.class));
        doReturn(indices).when(getIndexResponse).indices();
        boolean response = this.sut.deleteIndex("anyIndex");
        assertTrue(response);
    }

    @Test
    public void delete_existingElasticIndex_usingSameClient() throws Exception {
        DeleteIndexResponse deleteIndexResponse =  DeleteIndexResponse.of(builder -> builder.acknowledged(true));
        GetIndexResponse getIndexResponse = mock(GetIndexResponse.class);
        Map<String, IndexState> indices = Map.of("anyIndex", IndexState.of(builder -> builder));

        doReturn(indicesClient).when(restHighLevelClient).indices();
        doReturn(deleteIndexResponse).when(indicesClient).delete(any(DeleteIndexRequest.class));
        doReturn(getIndexResponse).when(indicesClient).get(any(GetIndexRequest.class));
        doReturn(indices).when(getIndexResponse).indices();
        boolean response = this.sut.deleteIndex(restHighLevelClient, "anyIndex");
        assertTrue(response);
    }

    @Test
    public void delete_alias_invalidatesPhysicalAndAllAliasCaches() throws Exception {
        assertDeletionInvalidatesCaches("logical-index");
    }

    @Test
    public void delete_physicalIndex_invalidatesLogicalAliasCaches() throws Exception {
        assertDeletionInvalidatesCaches("logical-index-r1");
    }

    @Test
    public void delete_multipleIndices_invalidatesSuccessfulDeletesBeforeLaterFailure() throws Exception {
        IndexState state = IndexState.of(builder -> builder.aliases("logical-index", alias -> alias));
        when(restHighLevelClient.indices()).thenReturn(indicesClient);
        when(indicesClient.get(any(GetIndexRequest.class))).thenReturn(GetIndexResponse.of(builder ->
            builder.indices("logical-index-r1", state).indices("logical-index-r2", state)));
        String[] deletedIndex = new String[1];
        when(indicesClient.delete(any(DeleteIndexRequest.class))).thenAnswer(invocation -> {
            if (deletedIndex[0] != null) {
                throw new IOException("Second index deletion failed");
            }
            DeleteIndexRequest request = invocation.getArgument(0);
            deletedIndex[0] = request.index().get(0);
            return DeleteIndexResponse.of(builder -> builder.acknowledged(true));
        });

        assertThrows(IOException.class, () -> sut.deleteIndex(restHighLevelClient, "logical-index"));

        verify(indicesExistCache).delete(deletedIndex[0]);
        verify(indicesExistCache, atLeastOnce()).delete("logical-index");
        verify(indicesExistCache, atLeastOnce()).delete("metaAttributeMappingSynced-logical-index");
    }

    @Test
    public void create_legacyIndexWithoutAlias_isKeptAndNoPhysicalIndexOrAliasIsCreated() throws Exception {
        String index = "legacy-index";
        BooleanResponse existsResponse = mock(BooleanResponse.class);
        when(existsResponse.value()).thenReturn(true);
        when(indicesClient.exists(any(ExistsRequest.class))).thenReturn(existsResponse);
        when(restHighLevelClient.indices()).thenReturn(indicesClient);

        assertTrue(sut.createIndex(restHighLevelClient, index, null, new HashMap<>()));

        // isIndexExist checks the logical name directly via indices().exists(), which matches both
        // a legacy non-aliased physical index and an existing alias without probing -r1 or alias APIs
        ArgumentCaptor<ExistsRequest> existsCaptor = ArgumentCaptor.forClass(ExistsRequest.class);
        verify(indicesClient, times(1)).exists(existsCaptor.capture());
        assertEquals(List.of(index), existsCaptor.getValue().index());
        verify(indicesExistCache).put(index, true);

        // an index that predates the alias architecture must keep serving under its own name
        verify(indicesClient, never()).create(any(CreateIndexRequest.class));
        verify(aliasUtil, never()).createAlias(any(), anyString(), anyString());
        verify(aliasUtil, never()).getPhysicalIndexNameForCreation(anyString());
        verify(indexAliasService, never()).createIndexAlias(any(), any());
    }

    @Test
    public void delete_alias_deletesOnlyTheBackingPhysicalIndex() throws Exception {
        IndexState state = IndexState.of(builder -> builder.aliases("logical-index", alias -> alias));
        when(restHighLevelClient.indices()).thenReturn(indicesClient);
        when(indicesClient.get(any(GetIndexRequest.class))).thenReturn(
            GetIndexResponse.of(builder -> builder.indices("logical-index-r1", state)));
        when(indicesClient.delete(any(DeleteIndexRequest.class))).thenReturn(
            DeleteIndexResponse.of(builder -> builder.acknowledged(true)));

        assertTrue(sut.deleteIndex(restHighLevelClient, "logical-index"));

        ArgumentCaptor<DeleteIndexRequest> deleted = ArgumentCaptor.forClass(DeleteIndexRequest.class);
        verify(indicesClient, times(1)).delete(deleted.capture());
        // deleting through the alias name must remove the physical index it points to, nothing else
        assertEquals(List.of("logical-index-r1"), deleted.getValue().index());
    }

    @Test
    public void delete_legacyIndexWithoutAlias_deletesItByItsOwnNameAndInvalidatesCaches() throws Exception {
        IndexState state = IndexState.of(builder -> builder);
        when(restHighLevelClient.indices()).thenReturn(indicesClient);
        when(indicesClient.get(any(GetIndexRequest.class))).thenReturn(
            GetIndexResponse.of(builder -> builder.indices("legacy-index", state)));
        when(indicesClient.delete(any(DeleteIndexRequest.class))).thenReturn(
            DeleteIndexResponse.of(builder -> builder.acknowledged(true)));

        assertTrue(sut.deleteIndex(restHighLevelClient, "legacy-index"));

        ArgumentCaptor<DeleteIndexRequest> deleted = ArgumentCaptor.forClass(DeleteIndexRequest.class);
        verify(indicesClient, times(1)).delete(deleted.capture());
        assertEquals(List.of("legacy-index"), deleted.getValue().index());
        verify(indicesExistCache, atLeastOnce()).delete("legacy-index");
        verify(indicesExistCache, atLeastOnce()).delete("metaAttributeMappingSynced-legacy-index");
    }

    private void assertDeletionInvalidatesCaches(String requestedIndex) throws Exception {
        String physicalIndex = "logical-index-r1";
        IndexState state = IndexState.of(builder -> builder
            .aliases("logical-index", alias -> alias)
            .aliases("kind-alias", alias -> alias));
        when(restHighLevelClient.indices()).thenReturn(indicesClient);
        when(indicesClient.get(any(GetIndexRequest.class))).thenReturn(
            GetIndexResponse.of(builder -> builder.indices(physicalIndex, state)));
        when(indicesClient.delete(any(DeleteIndexRequest.class))).thenReturn(
            DeleteIndexResponse.of(builder -> builder.acknowledged(true)));

        assertTrue(sut.deleteIndex(restHighLevelClient, requestedIndex));

        for (String name : List.of(physicalIndex, "logical-index", "kind-alias")) {
            verify(indicesExistCache, atLeastOnce()).delete(name);
            verify(indicesExistCache, atLeastOnce()).delete("metaAttributeMappingSynced-" + name);
            verify(indicesExistCache, atLeastOnce()).delete("metaCollaborationAttributeMappingSynced-" + name);
        }
    }

    @Test
    public void should_throw_internalServerException_delete_isNotAcknowledged() throws Exception {
        DeleteIndexResponse deleteIndexResponse =  DeleteIndexResponse.of(builder -> builder.acknowledged(false));
        GetIndexResponse getIndexResponse = mock(GetIndexResponse.class);
        Map<String, IndexState> indices = Map.of("anyIndex", IndexState.of(builder -> builder));

        doReturn(indicesClient).when(restHighLevelClient).indices();
        doReturn(deleteIndexResponse).when(indicesClient).delete(any(DeleteIndexRequest.class));
        doReturn(getIndexResponse).when(indicesClient).get(any(GetIndexRequest.class));
        doReturn(indices).when(getIndexResponse).indices();

        try {
            this.sut.deleteIndex("anyIndex");
            fail("Should not succeed!");
        } catch (AppException e) {
            assertEquals(HttpStatus.SC_INTERNAL_SERVER_ERROR, e.getError().getCode());
            assertEquals("Could not delete index anyIndex", e.getError().getMessage());
            assertEquals("Index deletion error", e.getError().getReason());
        } catch (Exception e) {
            fail("Should not throw this exception " + e.getMessage());
        }
    }

    @Test
    public void should_throwAppException_when_delete_existingElasticIndex_and_backupIsRunning() throws Exception {
        ErrorResponse errorResponse = ErrorResponse.of(
            responseBuilder -> responseBuilder.error(
                    ErrorCause.of(errorBuilder -> errorBuilder.reason("Cannot delete indices that are being snapshotted: [[anyIndex/8IXuPeFnTJGEu_LjjXrHwA]]. Try again after snapshot finishes or cancel the currently running snapshot.")))
                .status(HttpStatus.SC_BAD_REQUEST)
        );

        ElasticsearchException exception = new ElasticsearchException(null, errorResponse);

        GetIndexResponse getIndexResponse = mock(GetIndexResponse.class);
        Map<String, IndexState> indices = Map.of("anyIndex", IndexState.of(builder -> builder));

        doReturn(indicesClient).when(restHighLevelClient).indices();
        doThrow(exception).when(indicesClient).delete(any(DeleteIndexRequest.class));
        doReturn(getIndexResponse).when(indicesClient).get(any(GetIndexRequest.class));
        doReturn(indices).when(getIndexResponse).indices();

        try {
            this.sut.deleteIndex("anyIndex");
            fail("Should not succeed!");
        } catch (AppException e) {
            assertEquals(HttpStatus.SC_CONFLICT, e.getError().getCode());
            assertEquals("Unable to delete the index because it is currently locked. Try again in few minutes.", e.getError().getMessage());
            assertEquals("Index deletion error", e.getError().getReason());
        } catch (Exception e) {
            fail("Should not throw this exception " + e.getMessage());
        }
    }

    @Test
    public void should_throwAppException_when_delete_nonExistent_index() throws Exception {
        ErrorResponse errorResponse = ErrorResponse.of(
            responseBuilder -> responseBuilder.error(
                    ErrorCause.of(errorBuilder -> errorBuilder.reason("no such index")))
                .status(HttpStatus.SC_NOT_FOUND)
        );

        ElasticsearchException exception = new ElasticsearchException(null, errorResponse);
        doReturn(indicesClient).when(restHighLevelClient).indices();
        doThrow(exception).when(indicesClient).get(any(GetIndexRequest.class));

        try {
            this.sut.deleteIndex("anyIndex");
            fail("Should not succeed!");
        } catch (AppException e) {
            assertEquals(HttpStatus.SC_NOT_FOUND, e.getError().getCode());
            assertEquals("Index anyIndex not found", e.getError().getMessage());
            assertEquals("Index resolving error", e.getError().getReason());
        } catch (Exception e) {
            fail("Should not throw this exception " + e.getMessage());
        }
    }

    @Test
    public void should_get_valid_indexInfo() throws IOException {
        String responseJson = "[" +
                "  {" +
                "    \"index\": \"tenant1-aapg-file-1.0.0\"," +
                "    \"docs.count\": \"92\"," +
                "    \"creation.date\": \"1545912860994\"" +
                "  }" +
                "]";
        Request request = new Request("GET", "/_cat/indices/*,-.*?h=index,health,docs.count,creation.date&s=docs.count:asc&format=json");
        StringEntity entity = new StringEntity(responseJson, ContentType.APPLICATION_JSON);
        when(this.restHighLevelClient._transport()).thenReturn(this.restClientTransport);
        when(this.restClientTransport.restClient()).thenReturn(this.restClient);
        when(this.restClient.performRequest(request)).thenReturn(response);
        when(this.response.getEntity()).thenReturn(entity);

        List<IndexInfo> infos = this.sut.getIndexInfo(this.restHighLevelClient, "");
        assertNotNull(infos);
        assertEquals(1, infos.size());
    }

    @Test
    public void should_get_valid_indexInfoByPattern() throws IOException {
        String responseJson = "[" +
                "  {" +
                "    \"index\": \"tenant1-aapg-file-1.0.0\"," +
                "    \"docs.count\": \"92\"," +
                "    \"creation.date\": \"1545912860994\"" +
                "  }," +
                "  {" +
                "    \"index\": \"tenant1-aapg-document-1.0.0\"," +
                "    \"docs.count\": \"0\"," +
                "    \"creation.date\": \"1545912868416\"" +
                "  }" +
                "]";
        Request request = new Request("GET", "/_cat/indices/tenant1-aapg-*?h=index,health,docs.count,creation.date&format=json");
        StringEntity entity = new StringEntity(responseJson, ContentType.APPLICATION_JSON);
        when(this.restHighLevelClient._transport()).thenReturn(this.restClientTransport);
        when(this.restClientTransport.restClient()).thenReturn(this.restClient);
        when(this.restClient.performRequest(request)).thenReturn(response);
        when(this.response.getEntity()).thenReturn(entity);

        List<IndexInfo> infos = this.sut.getIndexInfo(this.restHighLevelClient, "tenant1-aapg-*");
        assertNotNull(infos);
        assertEquals(2, infos.size());
    }

    @Test
    public void should_properly_deserialize_indices_get_response() {
        String jsonResponse = "[{\"index\":\"tenant1-test-hello-1.0.1\",\"docs.count\":\"1\",\"creation.date\":\"1551996907769\"}]";

        final Type typeOf = new TypeToken<List<IndexInfo>>() {}.getType();
        List<IndexInfo> indicesList = new Gson().fromJson(jsonResponse, typeOf);

        assertEquals(1, indicesList.size());
        assertEquals("tenant1-test-hello-1.0.1", indicesList.get(0).getName());
        assertEquals("1", indicesList.get(0).getDocumentCount());
        assertEquals("1551996907769", indicesList.get(0).getCreationDate());
    }

    @Test
    public void should_returnTrue_indexExistInCache() throws IOException {
        when(this.indicesExistCache.get("anyIndex")).thenReturn(true);

        boolean result = this.sut.isIndexExist(any(ElasticsearchClient.class), "anyIndex");

        assertTrue(result);
    }

    @Test
    public void should_getIndexExist_whenIndexNotInCache() throws IOException {
        when(this.indicesExistCache.get("anyIndex")).thenReturn(false);

        doReturn(indicesClient).when(restHighLevelClient).indices();
        BooleanResponse booleanResponse = new BooleanResponse(true);
        doReturn(booleanResponse).when(indicesClient).exists(any(ExistsRequest.class));

        boolean result = this.sut.isIndexExist(restHighLevelClient, "anyIndex");

        assertTrue(result);
        verify(this.indicesExistCache, times(1)).get("anyIndex");
        verify(this.indicesExistCache, times(1)).put("anyIndex", true);
    }

    @Test
    public void should_getIndexReadyStatus_whenIndexInCache() throws IOException {
        when(this.indicesExistCache.get("anyIndex")).thenReturn(true);

        boolean result = this.sut.isIndexReady(mock(ElasticsearchClient.class), "anyIndex");

        assertTrue(result);
    }

    @Test
    public void should_getIndexReadyStatus_whenIndexNotInCache() throws IOException {
        when(this.indicesExistCache.get("anyIndex")).thenReturn(false);
        doReturn(indicesClient).when(restHighLevelClient).indices();

        BooleanResponse booleanResponse = new BooleanResponse(true);
        doReturn(booleanResponse).when(indicesClient).exists(any(ExistsRequest.class));

        String responseJson = "[" +
                "  {" +
                "    \"index\": \"anyIndex\"," +
                "    \"health\": \"yellow\"," +
                "    \"docs.count\": \"92\"," +
                "    \"creation.date\": \"1545912860994\"" +
                "  }" +
                "]";
        Request request = new Request("GET", "/_cat/indices/anyIndex?h=index,health,docs.count,creation.date&format=json");
        StringEntity entity = new StringEntity(responseJson, ContentType.APPLICATION_JSON);
        when(this.restHighLevelClient._transport()).thenReturn(this.restClientTransport);
        when(this.restClientTransport.restClient()).thenReturn(this.restClient);
        when(this.restClient.performRequest(request)).thenReturn(response);
        when(this.response.getEntity()).thenReturn(entity);

        boolean result = this.sut.isIndexReady(restHighLevelClient, "anyIndex");

        assertTrue(result);
        verify(this.indicesExistCache, times(1)).get("anyIndex");
        verify(this.indicesExistCache, times(1)).put("anyIndex", true);
    }

    @Test(expected = AppException.class)
    public void should_throwIndexUnavailableException_whenIndexNotReady() throws IOException {
        when(this.indicesExistCache.get("anyIndex")).thenReturn(false);
        doReturn(indicesClient).when(restHighLevelClient).indices();

        BooleanResponse booleanResponse = new BooleanResponse(true);
        doReturn(booleanResponse).when(indicesClient).exists(any(ExistsRequest.class));

        String responseJson = "[" +
                "  {" +
                "    \"index\": \"anyIndex\"," +
                "    \"health\": \"red\"," +
                "    \"docs.count\": \"92\"," +
                "    \"creation.date\": \"1545912860994\"" +
                "  }" +
                "]";
        Request request = new Request("GET", "/_cat/indices/anyIndex?h=index,health,docs.count,creation.date&format=json");
        StringEntity entity = new StringEntity(responseJson, ContentType.APPLICATION_JSON);
        when(this.restHighLevelClient._transport()).thenReturn(this.restClientTransport);
        when(this.restClientTransport.restClient()).thenReturn(this.restClient);
        when(this.restClient.performRequest(request)).thenReturn(response);
        when(this.response.getEntity()).thenReturn(entity);

        this.sut.isIndexReady(restHighLevelClient, "anyIndex");
    }

    @Test
    public void create_elasticIndex_evictsCache_whenIndexDeletedDuringSetup() throws Exception {
        String index = "common-welldb-wellbore-1.2.0";
        String kind = "common:welldb:wellbore:1.2.0";
        CreateIndexResponse indexResponse = CreateIndexResponse.of(builder -> builder.index(index).acknowledged(true).shardsAcknowledged(true));
        when(elasticIndexNameResolver.getKindFromIndexName(index)).thenReturn(kind);
        when(elasticIndexNameResolver.isIndexAliasSupported(kind)).thenReturn(true);
        when(restHighLevelClient.indices()).thenReturn(indicesClient);
        when(indicesClient.create(any(CreateIndexRequest.class))).thenReturn(indexResponse);
        when(indexAliasService.createIndexAlias(any(), eq(kind))).thenReturn(false);
        when(aliasUtil.createAlias(any(), anyString(), anyString())).thenReturn(true);
        when(indicesClient.exists(any(ExistsRequest.class))).thenReturn(new BooleanResponse(false));
        when(customIndexAnalyzerSetting.isEnabled()).thenReturn(false);

        boolean result = sut.createIndex(restHighLevelClient, index, null, new HashMap<>());

        assertFalse(result);
        verify(indicesExistCache).put(index, true);
        verify(indicesExistCache).delete(index);
        verify(indicesExistCache).delete("metaAttributeMappingSynced-" + index);
        verify(indicesExistCache).delete("metaCollaborationAttributeMappingSynced-" + index);
    }

    @Test
    public void create_elasticIndex_keepsCache_whenAliasFailsButIndexStillExists() throws Exception {
        String index = "common-welldb-wellbore-1.2.0";
        String kind = "common:welldb:wellbore:1.2.0";
        CreateIndexResponse indexResponse = CreateIndexResponse.of(builder -> builder.index(index).acknowledged(true).shardsAcknowledged(true));
        when(elasticIndexNameResolver.getKindFromIndexName(index)).thenReturn(kind);
        when(elasticIndexNameResolver.isIndexAliasSupported(kind)).thenReturn(true);
        when(restHighLevelClient.indices()).thenReturn(indicesClient);
        when(indicesClient.create(any(CreateIndexRequest.class))).thenReturn(indexResponse);
        when(indexAliasService.createIndexAlias(any(), eq(kind))).thenReturn(false);
        when(aliasUtil.createAlias(any(), anyString(), anyString())).thenReturn(true);
        // The logical name does not exist yet, nor does the physical index, but it is still
        // there after the kind alias failed, so the index-exists cache must be kept.
        when(indicesClient.exists(any(ExistsRequest.class))).thenReturn(
            new BooleanResponse(false), new BooleanResponse(false), new BooleanResponse(true));
        when(customIndexAnalyzerSetting.isEnabled()).thenReturn(false);

        boolean result = sut.createIndex(restHighLevelClient, index, null, new HashMap<>());

        assertTrue(result);
        verify(indicesExistCache).put(index, true);
        verify(indicesExistCache, never()).delete(anyString());
    }

    @Test
    public void invalidateCache_clearsExistsAndMappingSyncEntries() {
        String index = "common-welldb-wellbore-1.2.0";

        sut.invalidateCache(index);

        verify(indicesExistCache).delete(index);
        verify(indicesExistCache).delete("metaAttributeMappingSynced-" + index);
        verify(indicesExistCache).delete("metaCollaborationAttributeMappingSynced-" + index);
    }

    @Test
    public void create_existingElasticIndex_mergesMappingExcludingBagOfWords() throws Exception {
        String index = "common-welldb-wellbore-1.2.0";
        when(restHighLevelClient.indices()).thenReturn(indicesClient);
        when(indicesClient.exists(any(ExistsRequest.class))).thenReturn(new BooleanResponse(true));
        when(indicesClient.putMapping(any(PutMappingRequest.class)))
            .thenReturn(PutMappingResponse.of(b -> b.acknowledged(true)));

        Map<String, Object> props = new HashMap<>();
        props.put("bagOfWords", Map.of("type", "text"));
        props.put("data", Map.of("properties", Map.of("WellboreName", Map.of("type", "text"))));
        Map<String, Object> mapping = new HashMap<>();
        mapping.put("dynamic", false);
        mapping.put("properties", props);

        assertTrue(sut.createIndex(restHighLevelClient, index, null, mapping));

        ArgumentCaptor<PutMappingRequest> captor = ArgumentCaptor.forClass(PutMappingRequest.class);
        verify(indicesClient).putMapping(captor.capture());
        assertEquals(List.of(index), captor.getValue().index());
        assertFalse(captor.getValue().properties().containsKey("bagOfWords"));
        assertTrue(captor.getValue().properties().containsKey("data"));
        // Caller's mapping map must not be mutated
        assertTrue(props.containsKey("bagOfWords"));
        verify(indicesClient, never()).create(any(CreateIndexRequest.class));
    }

    @Test
    public void create_existingElasticIndex_recreatesIndex_whenCachedIndexReturns404OnMerge() throws Exception {
        String index = "common-welldb-wellbore-1.2.0";
        when(indicesExistCache.get(index)).thenReturn(true, false);
        when(restHighLevelClient.indices()).thenReturn(indicesClient);
        when(indicesClient.exists(any(ExistsRequest.class))).thenReturn(new BooleanResponse(false));
        ElasticsearchException notFound = new ElasticsearchException("putMapping",
            ErrorResponse.of(er -> er.status(HttpStatus.SC_NOT_FOUND)
                .error(ErrorCause.of(ec -> ec.type("index_not_found_exception").reason("no such index")))));
        when(indicesClient.putMapping(any(PutMappingRequest.class))).thenThrow(notFound);
        when(indicesClient.create(any(CreateIndexRequest.class)))
            .thenReturn(CreateIndexResponse.of(b -> b.index(index + "-r1").acknowledged(true).shardsAcknowledged(true)));
        when(aliasUtil.createAlias(restHighLevelClient, index, index + "-r1")).thenReturn(true);
        when(customIndexAnalyzerSetting.isEnabled()).thenReturn(false);

        Map<String, Object> mapping = Map.of(
            "dynamic", false,
            "properties", Map.of("data", Map.of("properties", Map.of("WellboreName", Map.of("type", "text")))));

        assertTrue(sut.createIndex(restHighLevelClient, index, null, mapping));

        verify(indicesExistCache).delete(index);
        verify(indicesClient).create(any(CreateIndexRequest.class));
        verify(aliasUtil).createAlias(restHighLevelClient, index, index + "-r1");
    }

    @Test
    public void create_elasticIndex_mergesMapping_whenConcurrentCreateThrowsResourceAlreadyExists() throws Exception {
        String index = "common-welldb-wellbore-1.2.0";
        String physicalIndex = index + "-r1";
        when(restHighLevelClient.indices()).thenReturn(indicesClient);
        when(indicesClient.exists(any(ExistsRequest.class))).thenReturn(new BooleanResponse(false));
        ElasticsearchException alreadyExists = new ElasticsearchException("create",
            ErrorResponse.of(er -> er.status(HttpStatus.SC_BAD_REQUEST)
                .error(ErrorCause.of(ec -> ec.type("resource_already_exists_exception").reason("already exists")))));
        when(indicesClient.create(any(CreateIndexRequest.class))).thenThrow(alreadyExists);
        when(aliasUtil.createAlias(restHighLevelClient, index, physicalIndex)).thenReturn(true);
        when(indicesClient.putMapping(any(PutMappingRequest.class)))
            .thenReturn(PutMappingResponse.of(b -> b.acknowledged(true)));
        when(customIndexAnalyzerSetting.isEnabled()).thenReturn(false);

        Map<String, Object> mapping = Map.of(
            "dynamic", false,
            "properties", Map.of(
                "bagOfWords", Map.of("type", "text"),
                "data", Map.of("properties", Map.of("WellboreName", Map.of("type", "text")))));

        assertTrue(sut.createIndex(restHighLevelClient, index, null, mapping));

        ArgumentCaptor<PutMappingRequest> captor = ArgumentCaptor.forClass(PutMappingRequest.class);
        verify(indicesClient).putMapping(captor.capture());
        assertEquals(List.of(physicalIndex), captor.getValue().index());
        assertFalse(captor.getValue().properties().containsKey("bagOfWords"));
        assertTrue(captor.getValue().properties().containsKey("data"));
    }

    @Test
    public void create_elasticIndex_throwsElasticsearchMappingException_whenMergeFailsWithBadRequest() throws Exception {
        String index = "common-welldb-wellbore-1.2.0";
        when(restHighLevelClient.indices()).thenReturn(indicesClient);
        when(indicesClient.exists(any(ExistsRequest.class))).thenReturn(new BooleanResponse(true));
        ElasticsearchException conflict = new ElasticsearchException("putMapping",
            ErrorResponse.of(er -> er.status(HttpStatus.SC_BAD_REQUEST)
                .error(ErrorCause.of(ec -> ec.type("illegal_argument_exception").reason("mapper conflict")))));
        when(indicesClient.putMapping(any(PutMappingRequest.class))).thenThrow(conflict);

        Map<String, Object> mapping = Map.of(
            "dynamic", false,
            "properties", Map.of("data", Map.of("properties", Map.of("WellboreName", Map.of("type", "text")))));

        ElasticsearchMappingException thrown = assertThrows(ElasticsearchMappingException.class,
            () -> sut.createIndex(restHighLevelClient, index, null, mapping));
        assertEquals(Integer.valueOf(HttpStatus.SC_BAD_REQUEST), thrown.getStatus());
    }

    @Test
    public void create_elasticIndex_returnsFalse_whenPhysicalIndexDeletedBeforeMerge() throws Exception {
        String index = "common-welldb-wellbore-1.2.0";
        String physicalIndex = index + "-r1";
        when(restHighLevelClient.indices()).thenReturn(indicesClient);
        when(indicesClient.exists(any(ExistsRequest.class)))
            .thenReturn(new BooleanResponse(false), new BooleanResponse(true));
        when(aliasUtil.createAlias(restHighLevelClient, index, physicalIndex)).thenReturn(true);
        ElasticsearchException notFound = new ElasticsearchException("putMapping",
            ErrorResponse.of(er -> er.status(HttpStatus.SC_NOT_FOUND)
                .error(ErrorCause.of(ec -> ec.type("index_not_found_exception").reason("no such index")))));
        when(indicesClient.putMapping(any(PutMappingRequest.class))).thenThrow(notFound);

        Map<String, Object> mapping = Map.of(
            "dynamic", false,
            "properties", Map.of("data", Map.of("properties", Map.of("WellboreName", Map.of("type", "text")))));

        assertFalse(sut.createIndex(restHighLevelClient, index, null, mapping));
        verify(indicesExistCache).delete(index);
        verify(indicesExistCache).delete(physicalIndex);
    }

}
