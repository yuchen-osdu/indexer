/*
 * Copyright 2017-2025, The Open Group
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.opengroup.osdu.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.opengroup.osdu.util.JsonPathMatcher.findArrayInJson;
import com.google.gson.Gson;
import io.cucumber.datatable.DataTable;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.Locale;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.opengroup.osdu.core.common.http.CollaborationContextFactory;
import org.opengroup.osdu.core.common.model.http.CollaborationContext;
import org.opengroup.osdu.core.common.model.legal.Legal;
import org.opengroup.osdu.core.common.model.search.QueryRequest;
import org.opengroup.osdu.core.common.model.search.QueryResponse;
import org.opengroup.osdu.core.test.client.ClientException;
import org.opengroup.osdu.core.test.client.HttpResponse;
import org.opengroup.osdu.core.test.client.model.storage.CreateRecordsResponse;
import org.opengroup.osdu.core.test.client.model.storage.RecordAcl;
import org.opengroup.osdu.core.test.client.model.storage.RecordLegal;
import org.opengroup.osdu.core.test.client.model.storage.StorageRecord;
import org.opengroup.osdu.core.test.service.ServiceType;
import org.opengroup.osdu.core.test.util.polling.PollingClient;
import org.opengroup.osdu.core.test.util.TestFileUtil;
import org.opengroup.osdu.models.TestIndex;
import org.opengroup.osdu.models.TestIndexSetup;

/**
 * Step implementations for the indexer acceptance tests.
 *
 * <p>The tests never access Elasticsearch. Whatever the indexer produced is observed through the
 * Search API, and the only operations on indices are the public indexer endpoints for deleting the
 * index of a kind and reindexing it. Indexing is asynchronous, so every check polls until the
 * expected state shows up or the polling budget of {@link PollingClient} is used up.
 */
@Getter
@Slf4j
public class RecordSteps extends TestsBase {

    private final Map<String, TestIndex> inputIndexMap = new HashMap<>();
    private boolean schemasInitialized = false;
    private final String timeStamp = String.valueOf(System.currentTimeMillis() + new Random().nextInt(10000));

    private String[] lastIngestedRecordIds;
    private final Map<String, List<String>> ingestedRecordIdsByKind = new LinkedHashMap<>();
    private final Map<String, String> resolvedCollaborationHeaders = new HashMap<>();

    public static final String DPS_HEADERS_COLLABORATION = "x-collaboration";

    /** Seconds the exists query waits so freshly indexed documents become visible to it. */
    private static final int EXISTS_QUERY_WAIT_SECONDS = 40;

    public void the_schema_is_created_with_the_following_kind(DataTable dataTable) {
        List<TestIndexSetup> inputList = dataTable.asList(TestIndexSetup.class);
        for (TestIndexSetup input : inputList) {
            TestIndex testIndex = getTextIndex();
            testIndex.setIndex(generateActualName(input.getIndex(), timeStamp));
            testIndex.setKind(generateActualName(input.getKind(), timeStamp));
            testIndex.setSchemaFile(input.getSchemaFile());
            inputIndexMap.put(testIndex.getKind(), testIndex);
        }

        // One-time setup for the whole feature.
        if (!schemasInitialized) {
            inputIndexMap.values().forEach(TestIndex::setupSchema);
            schemasInitialized = true;
        }
    }

    public void i_ingest_records_with_the_for_a_given(String record, String dataGroup, String kind) {
        String actualKind = generateActualName(kind, timeStamp);
        try {
            StorageRecord[] templates = TestFileUtil.readTestDataFile(record + ".json", StorageRecord[].class);
            String createTime = java.time.Instant.now().toString();
            RecordLegal legal = toRecordLegal(generateLegalTag());
            RecordAcl acl = toRecordAcl(dataGroup);
            StorageRecord[] storageRecords = Arrays.stream(templates)
                .map(template -> new StorageRecord(
                    generateRecordId(template.id(), actualKind),
                    template.version(),
                    actualKind,
                    acl,
                    replaceValues(template.data(), timeStamp),
                    legal,
                    template.ancestry(),
                    template.tags(),
                    template.meta(),
                    template.modifyTime(),
                    template.modifyUser(),
                    createTime,
                    "TestUser"))
                .toArray(StorageRecord[]::new);
            log.info("Start ingesting records={}", new Gson().toJson(storageRecords));
            HttpResponse<CreateRecordsResponse> httpResponse = storageClient.putRecords(storageRecords);
            log.info("Response body: {}\nResponse Status code: {}", describe(httpResponse.body()), httpResponse.statusCode());
            assertEquals(201, httpResponse.statusCode());
            lastIngestedRecordIds = httpResponse.body().recordIds();
            ingestedRecordIdsByKind.computeIfAbsent(actualKind, k -> new ArrayList<>())
                .addAll(Arrays.asList(lastIngestedRecordIds));
        } catch (Exception ex) {
            throw new AssertionError(ex.getMessage(), ex);
        }
    }

    /** The response with the record ids spelled out; the default array rendering hides them. */
    private static String describe(CreateRecordsResponse response) {
        return response == null ? "null" : String.format(
            "CreateRecordsResponse[recordCount=%d, recordIds=%s, skippedRecordIds=%s, recordIdVersions=%s]",
            response.recordCount(), Arrays.toString(response.recordIds()),
            Arrays.toString(response.skippedRecordIds()), Arrays.toString(response.recordIdVersions()));
    }

    private String generateRecordId(String rawId, String kind) {
        return generateActualId(rawId, timeStamp, kind);
    }

    private static RecordLegal toRecordLegal(Legal legal) {
        return new RecordLegal(
            legal.getLegaltags().toArray(String[]::new),
            legal.getOtherRelevantDataCountries().toArray(String[]::new));
    }

    private RecordAcl toRecordAcl(String dataGroup) {
        String[] acl = {generateActualName(dataGroup, timeStamp) + "." + org.opengroup.osdu.util.Config.getEntitlementsDomain()};
        return new RecordAcl(acl, acl);
    }

    public void i_should_get_the_documents_for_the_in_the_Elastic_Search(int expectedCount, String index) throws Throwable {
        index = generateActualName(index, timeStamp);
        long numOfIndexedDocuments = getRecordsInIndex(index, expectedCount);
        assertEquals(expectedCount, numOfIndexedDocuments);
    }

    public void i_should_not_get_any_documents_for_the_index_in_the_Elastic_Search(String index) throws Throwable {
        index = generateActualName(index, timeStamp);
        getRecordsInIndex(index, 0);
    }

    public void i_can_validate_indexed_attributes(String index, String kind) {
        String authority = tenantMap.get(kind.substring(0, kind.indexOf(":")));
        final String idx = generateActualName(index, timeStamp);
        List<Map<String, Object>> hits = awaitAttributeHits(idx, "authority", authority);
        for (Map<String, Object> result : hits) {
            assertTrue(result.containsKey("authority"));
            assertEquals(authority, result.get("authority"));
            assertTrue(result.containsKey("source"));
            assertTrue(result.containsKey("createUser"));
            assertTrue(result.containsKey("createTime"));
        }
    }

    public void iShouldGetTheNumberDocumentsForTheIndexInTheElasticSearchWithOutSkippedAttribute(int expectedCount, String index, String skippedAttributes) throws Throwable {
        final String idx = generateActualName(index, timeStamp);
        final String kind = kindOf(idx);
        assertQueryReturns(expectedCount, idx,
            String.format("exist-query excluding %s", skippedAttributes),
            () -> countByExists(kind, skippedAttributes));
    }

    public void iShouldBeAbleToSearchRecordByTagKeyAndTagValue(String index, String tagKey, String tagValue, int expectedNumber) {
        final String idx = generateActualName(index, timeStamp);
        final String kind = kindOf(idx);
        assertQueryReturns(expectedNumber, idx,
            String.format("tag query %s=%s", tagKey, tagValue),
            () -> countOf(SearchQueries.byTag(kind, tagKey, tagValue)));
    }

    public void iShouldCleanupIndicesOfExtendedKinds(String extendedKinds) throws Throwable {
        String[] kinds = extendedKinds.split(",");
        for (String kind : kinds) {
            String actualKind = this.generateActualName(kind.trim(), timeStamp);
            TestIndex testIndex = this.getInputIndexMap().get(actualKind);
            testIndex.cleanupIndex(actualKind);
        }
    }

    public void iShouldBeAbleToSearchRecordByFieldAndFieldValue(String index, String fieldKey, String fieldValue, int expectedNumber) {
        final String idx = generateActualName(index, timeStamp);
        final String kind = kindOf(idx);
        final String value = generateActualName(fieldValue, timeStamp);
        try {
            assertQueryReturns(expectedNumber, idx,
                String.format("field query %s=%s", fieldKey, value),
                () -> countOf(SearchQueries.byField(kind, fieldKey, value)));
        } catch (AssertionError e) {
            attachIndexDiagnostics();
            throw e;
        }
    }

    /** Attaches what Search returns for every ingested record, to tell "not indexed" from "indexed differently". */
    private void attachIndexDiagnostics() {
        StringBuilder report = new StringBuilder();
        Gson gson = new Gson();
        ingestedRecordIdsByKind.forEach((kind, ids) -> {
            report.append("\nDocuments of kind '").append(kind).append("':\n");
            for (String id : ids) {
                try {
                    List<Map<String, Object>> documents = recordsOf(kind, "id:" + SearchQueries.quote(id), Map.of());
                    report.append(id).append(": ").append(documents.isEmpty() ? "not found by Search" : gson.toJson(documents)).append("\n");
                } catch (RuntimeException e) {
                    report.append(id).append(": Search failed: ").append(e.getMessage()).append("\n");
                }
            }
        });

        log.warn("Index diagnostics:\n{}", report);
        if (scenario != null) {
            scenario.attach(report.toString().getBytes(StandardCharsets.UTF_8), "text/plain", "Index diagnostics");
        }
    }

    public void i_should_get_the_documents_for_the_in_the_Elastic_Search_by_geoQuery(
            int expectedNumber, String index, Double topLatitude, Double topLongitude, Double bottomLatitude, Double bottomLongitude, String field) throws Throwable {
        final String idx = generateActualName(index, timeStamp);
        final String kind = kindOf(idx);
        assertQueryReturns(expectedNumber, idx,
            String.format("geo bounding-box query on %s", field),
            () -> countOf(SearchQueries.withinBoundingBox(
                kind, field, topLatitude, topLongitude, bottomLatitude, bottomLongitude)));
    }

    public void i_should_get_the_documents_for_the_in_the_Elastic_Search_by_AsIngestedCoordinates(
            int expectedNumber, String index, Double topPointX, Double bottomPointX, String pointX, Double topPointY, Double bottomPointY, String pointY) throws Throwable {
        final String idx = generateActualName(index, timeStamp);
        final String kind = kindOf(idx);
        assertQueryReturns(expectedNumber, idx,
            String.format("AsIngestedCoordinates bounding-box on (%s,%s)", pointX, pointY),
            () -> countOf(SearchQueries.withinCoordinateRanges(
                kind, pointX, topPointX, bottomPointX, pointY, topPointY, bottomPointY)));
    }

    public void i_should_get_the_documents_for_the_in_the_Elastic_Search_by_nestedQuery(
            int expectedNumber, String index, String path, String firstNestedField, String firstNestedValue, String secondNestedField, String secondNestedValue)
            throws Throwable {
        final String idx = generateActualName(index, timeStamp);
        final String kind = kindOf(idx);
        assertQueryReturns(expectedNumber, idx,
            String.format("nested query on %s (%s=%s, %s=%s)", path, firstNestedField, firstNestedValue, secondNestedField, secondNestedValue),
            () -> countOf(SearchQueries.nested(
                kind, path, firstNestedField, firstNestedValue, secondNestedField, secondNestedValue)));
    }

    public void i_should_be_able_search_documents_for_the_by_flattened_inner_properties(int expectedCount, String index, String flattenedField,
                                                                                        String flattenedFieldValue) throws Throwable {
        final String idx = generateActualName(index, timeStamp);
        final String kind = kindOf(idx);
        assertQueryReturns(expectedCount, idx,
            String.format("flattened inner-property query %s=%s", flattenedField, flattenedFieldValue),
            () -> countOf(SearchQueries.byField(kind, flattenedField, flattenedFieldValue)));
    }

    public void i_should_get_object_in_search_response_without_hints_in_schema(String objectField, String index, String recordFile, String acl, String kind)
            throws Throwable {
        index = generateActualName(index, timeStamp);
        createIndex(index);

        StorageRecord[] fileRecords = TestFileUtil.readTestDataFile(recordFile + ".json", StorageRecord[].class);
        Map<String, Object> expectedData = fileRecords[0].data();

        Map<String, Object> actualData = firstRecordDataOf(index);
        assertEquals(expectedData.get(objectField), actualData.get(objectField));
    }

    public void i_should_get_object_in_search_response(String innerField, String index) throws Throwable {
        index = generateActualName(index, timeStamp);
        createIndex(index);
        List<Map<String, Object>> records = recordsOf(kindOf(index), null, Map.of());
        assertTrue(!records.isEmpty(), "Search returned no record for index " + index);
        assertTrue(records.stream().anyMatch(record -> SearchQueries.hasPath(record.get("data"), innerField)),
            "Expected '" + innerField + "' in the data of a record of " + index + " but got " + records);
    }


    public void i_should_get_string_array_in_search_response(String index, String field, String fieldValue, String arrayField, String desiredArrayValue)
            throws Throwable {
        index = generateActualName(index, timeStamp);
        createIndex(index);
        final List<Map<String, Object>> searchRecordData = awaitAttributeHits(index, field, fieldValue);
        assertEquals(1, searchRecordData.size());
        final List<String> stringList = Arrays.asList(arrayField.split("\\."));
        final Map<String, Object> jsonRecord = searchRecordData.get(0);
        Object arrayValue = findArrayInJson(jsonRecord, stringList);
        assertTrue(arrayValue instanceof List<?>, "Expected array at path: " + arrayField);
        String actualArrayValue = ((List<?>) arrayValue).stream()
            .map(String::valueOf)
            .collect(Collectors.joining(","));
        assertEquals(desiredArrayValue, actualArrayValue);
    }

    public void i_ingest_records_with_xcollab_value_included_with_the_with_for_a_given(String xCollab,
                                                                                       String record,
                                                                                       String dataGroup,
                                                                                       String kind) {
        String actualKind = generateActualName(kind, timeStamp);
        xCollab = resolveCollaborationHeader(xCollab);
        try {
            StorageRecord[] templates = TestFileUtil.readTestDataFile(record + ".json", StorageRecord[].class);
            String createTime = java.time.Instant.now().toString();
            RecordLegal legal = toRecordLegal(generateLegalTag());
            RecordAcl acl = toRecordAcl(dataGroup);
            StorageRecord[] storageRecords = Arrays.stream(templates)
                .map(template -> new StorageRecord(
                    generateRecordId(template.id(), actualKind),
                    template.version(),
                    actualKind,
                    acl,
                    replaceValues(template.data(), timeStamp),
                    legal,
                    template.ancestry(),
                    template.tags(),
                    template.meta(),
                    template.modifyTime(),
                    template.modifyUser(),
                    createTime,
                    "TestUser"))
                .toArray(StorageRecord[]::new);
            log.info("Start ingesting records with x-collab={}", new Gson().toJson(storageRecords));

            HttpResponse<CreateRecordsResponse> httpResponse =
                storageClient.putRecords(storageRecords, Map.of(DPS_HEADERS_COLLABORATION, xCollab));
            log.info("Response body: {}\nResponse Status code: {}", describe(httpResponse.body()), httpResponse.statusCode());
            assertEquals(201, httpResponse.statusCode());

            lastIngestedRecordIds = httpResponse.body().recordIds();
            assertNotNull(lastIngestedRecordIds);
            assertTrue(lastIngestedRecordIds.length > 0);
            Arrays.stream(lastIngestedRecordIds).forEach(id -> log.info("Ingested record with x-collab: {}", id));

        } catch (Exception ex) {
            throw new AssertionError(ex.getMessage(), ex);
        }
    }

    protected void i_should_get_the_documents_with_xcollab_value_included_for_the_in_the_Elastic_Search(
            int expectedNumber, String xcollab, String index) {

        index = generateActualName(index, timeStamp);
        xcollab = resolveCollaborationHeader(xcollab);

        String id = Arrays.stream(lastIngestedRecordIds).findAny()
            .orElseThrow(() -> new AssertionError("No record IDs from previous ingest step"));
        log.info("Looking for record with x-collab in Search, id={}", id);

        CollaborationContextFactory collaborationContextFactory = new CollaborationContextFactory();
        Optional<CollaborationContext> collaborationContext = collaborationContextFactory.create(xcollab);
        log.info("Collaboration context id={}", collaborationContext.orElseThrow().getId());

        // Search applies the collaboration context from the request header, so the record is only
        // returned when it was indexed into that collaboration.
        final String kind = kindOf(index);
        final Map<String, String> headers = Map.of(DPS_HEADERS_COLLABORATION, xcollab);
        final QueryRequest request = SearchQueries.byId(kind, id);
        assertQueryReturns(expectedNumber, index,
            String.format("id query %s in collaboration %s", id, xcollab),
            () -> countOf(request, headers));
    }

    // Each collaboration test run needs a fresh UUID so Storage does not attach the request to stale
    // server-side WIP state from a previous run, but ingest and verification must still use the same
    // resolved header value within the scenario.
    // Examples:
    // "id=<uuid>,application=pws" -> "id=123e4567-e89b-12d3-a456-426614174000,application=pws"
    // "id=<uuid>,application=app-<timestamp>" -> "id=123e4567-...,application=app-1781678406809"
    private String resolveCollaborationHeader(String rawXCollab) {
        return resolvedCollaborationHeaders.computeIfAbsent(rawXCollab, key ->
            generateActualName(key, timeStamp).replace("<uuid>", UUID.randomUUID().toString()));
    }

    private Map<String, Object> replaceValues(Map<String, Object> data, String timeStamp) {
        if (data == null) return null;
        data.replaceAll((key, value) -> replaceValue(value, timeStamp));
        return data;
    }

    private List<Object> replaceValues(List<?> values, String timeStamp) {
        List<Object> replacedValues = new ArrayList<>();
        for (Object value : values) {
            replacedValues.add(replaceValue(value, timeStamp));
        }
        return replacedValues;
    }

    private Map<String, Object> replaceMapValues(Map<?, ?> values, String timeStamp) {
        Map<String, Object> replacedValues = new HashMap<>();
        values.forEach((key, value) -> replacedValues.put(String.valueOf(key), replaceValue(value, timeStamp)));
        return replacedValues;
    }

    private Object replaceValue(Object value, String timeStamp) {
        if (value instanceof String rawValue) {
            for (Map.Entry<String, String> tenant : tenantMap.entrySet()) {
                rawValue = rawValue.replace(tenant.getKey() + ":", tenant.getValue() + ":");
            }
            return rawValue.replace("<timestamp>", timeStamp);
        } else if (value instanceof List<?> values) {
            return replaceValues(values, timeStamp);
        } else if (value instanceof Map<?, ?> values) {
            return replaceMapValues(values, timeStamp);
        }
        return value;
    }

    // ============ SEARCH HELPERS ============

    /** Waits until at least one document of the index is searchable. */
    private long createIndex(String index) {
        return pollForCount(index, null, "documents to be indexed");
    }

    private long getRecordsInIndex(String index, int expectedCount) {
        return pollForCount(index, (long) expectedCount, expectedCount + " documents");
    }

    private long pollForCount(String index, Long expectedCount, String description) {
        final String kind = kindOf(index);
        long started = System.currentTimeMillis();
        long last = -1;
        for (int attempt = 0; attempt < PollingClient.DEFAULT_MAX_ATTEMPTS; attempt++) {
            try {
                last = countOf(SearchQueries.all(kind));
                if (expectedCount == null ? last > 0 : last == expectedCount) {
                    return last;
                }
            } catch (RuntimeException e) {
                log.warn("Attempt {} while waiting for {} on '{}' failed: {}",
                        attempt + 1, description, index, e.getMessage());
            }
            sleepBetweenPolls();
        }
        fail(String.format("Expected %s in '%s' but last count was %d after %.1fs%s",
                description, index, last, (System.currentTimeMillis() - started) / 1000.0, diagnose(index)));
        return last;
    }

    /** What Search holds for the kind of the index, to tell a missing document from a wrong query. */
    private String diagnose(String index) {
        try {
            String kind = kindOf(index);
            QueryResponse response = search(SearchQueries.records(kind, null), Map.of());
            if (response == null) {
                return String.format(" [Search has no index for kind %s]", kind);
            }
            List<Map<String, Object>> results = response.getResults();
            return String.format(" [Search holds %d documents of kind %s; first: %s]", response.getTotalCount(), kind,
                    results == null || results.isEmpty() ? null : results.get(0));
        } catch (RuntimeException e) {
            return " [diagnostics failed: " + e.getMessage() + "]";
        }
    }

    private void sleepBetweenPolls() {
        try {
            Thread.sleep(PollingClient.DEFAULT_INTERVAL_SECONDS * 1000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail("Interrupted while polling Search");
        }
    }

    /**
     * The kind behind an index name in this scenario. Records are ingested with the kind written in
     * the step, which can differ from the kind of the schema file registered for the scenario, so the
     * ingested kinds come first. The indexer derives the index name from the kind by lower-casing it
     * and replacing the colons with dashes.
     */
    private String kindOf(String index) {
        return Stream.concat(
                ingestedRecordIdsByKind.keySet().stream(),
                inputIndexMap.values().stream().map(testIndex -> unquote(testIndex.getKind())))
            .filter(kind -> index.equals(indexNameOf(kind)))
            .findFirst()
            .orElseThrow(() -> new AssertionError(String.format(
                "No kind is known for index '%s'; ingested kinds: %s", index,
                ingestedRecordIdsByKind.keySet())));
    }

    static String indexNameOf(String kind) {
        return kind == null ? null : kind.toLowerCase(Locale.ROOT).replace(':', '-');
    }

    /**
     * Values of data tables in scenario outlines keep the quotes written in the examples table,
     * unlike step parameters, which Cucumber unquotes.
     */
    static String unquote(String value) {
        if (value != null && value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    /**
     * Number of records matching the request. A kind without an index answers 404, which is the same
     * as no records for the purposes of the checks. Other failures raise {@link ClientException}.
     */
    private long countOf(QueryRequest request) {
        return countOf(request, Map.of());
    }

    private long countOf(QueryRequest request, Map<String, String> headers) {
        QueryResponse response = search(request, headers);
        return response == null ? 0L : response.getTotalCount();
    }

    private List<Map<String, Object>> recordsOf(String kind, String query, Map<String, String> headers) {
        QueryResponse response = search(SearchQueries.records(kind, query), headers);
        return response == null || response.getResults() == null ? List.of() : response.getResults();
    }

    private QueryResponse search(QueryRequest request, Map<String, String> headers) {
        try {
            return searchClient.query(request, headers).body();
        } catch (ClientException e) {
            if (e.getStatusCode() == 404) {
                log.info("Search found nothing for kind '{}': {}", request.getKind(), e.getMessage());
                return null;
            }
            throw e;
        }
    }

    private long countByExists(String kind, String field) {
        try {
            Thread.sleep(EXISTS_QUERY_WAIT_SECONDS * 1000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail("Interrupted while waiting before the exists query");
        }
        return countOf(SearchQueries.exists(kind, field));
    }

    private List<Map<String, Object>> attributeHitsOf(String index, String field, String value) {
        return recordsOf(kindOf(index), field + ":" + SearchQueries.quote(value), Map.of());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> firstRecordDataOf(String index) {
        List<Map<String, Object>> records = recordsOf(kindOf(index), null, Map.of());
        assertTrue(!records.isEmpty(), "Search returned no record for index " + index);
        Object data = records.get(0).get("data");
        assertTrue(data instanceof Map, "The first record of " + index + " has no data object");
        return (Map<String, Object>) data;
    }

    private List<Map<String, Object>> awaitAttributeHits(String index, String field, String value) {
        long started = System.currentTimeMillis();
        List<Map<String, Object>> hits = List.of();
        Throwable lastError = null;
        for (int attempt = 0; attempt < PollingClient.DEFAULT_MAX_ATTEMPTS; attempt++) {
            try {
                hits = attributeHitsOf(index, field, value);
                lastError = null;
                if (hits != null && !hits.isEmpty()) {
                    return hits;
                }
            } catch (RuntimeException | AssertionError e) {
                lastError = e;
                log.warn("Attempt {} reading {}={} on '{}' failed: {}",
                        attempt + 1, field, value, index, e.getMessage());
            }
            sleepBetweenPolls();
        }
        fail(String.format(
                "Expected documents with %s=%s on '%s' but found none after %.1fs%s",
                field, value, index, (System.currentTimeMillis() - started) / 1000.0,
                lastError == null ? "" : ". Last error: " + lastError.getMessage()));
        return hits;
    }

    /**
     * Polls a query function until it returns the expected document count, then asserts on it.
     * On timeout, fails with a message that includes the index, query description, expected vs.
     * last-seen count, attempts, and elapsed wait time so the JUnit failure tells you exactly
     * what timed out.
     */
    private void assertQueryReturns(int expectedCount, String index, String queryDescription,
                                    Supplier<Long> queryCount) {
        long started = System.currentTimeMillis();
        Long last = null;
        for (int attempt = 0; attempt < PollingClient.DEFAULT_MAX_ATTEMPTS; attempt++) {
            try {
                last = queryCount.get();
                if (last != null && last == expectedCount) {
                    assertEquals(expectedCount, last.longValue());
                    return;
                }
            } catch (RuntimeException e) {
                log.warn("Attempt {} for {} on '{}' failed: {}",
                        attempt + 1, queryDescription, index, e.getMessage());
            }
            sleepBetweenPolls();
        }
        fail(String.format(
                "Expected %d documents from %s on '%s' but got %s after %.1fs in %d attempts%s",
                expectedCount, queryDescription, index, last,
                (System.currentTimeMillis() - started) / 1000.0, PollingClient.DEFAULT_MAX_ATTEMPTS,
                diagnose(index)));
    }

    // ============ INDEX LIFECYCLE METHODS ============

    public void i_delete_index_via_service_endpoint(String kind) {
        String actualKind = generateActualName(kind, timeStamp);
        indexerClient.deleteIndex(actualKind);
        log.info("Deleted index via indexer service for kind '{}'", actualKind);
    }

    // ============ REINDEX V1 METHODS ============

    private int lastReindexStatusCode;
    private long documentCountBeforeReindex;
    private String reindexIndex;

    /**
     * Drops the index of the kind through the public indexer endpoint after all ingested records
     * are searchable. The records stay in Storage, so a reindex has to bring them all back.
     */
    public void i_prepare_missing_documents_before_reindex(String index) {
        assertNotNull(lastIngestedRecordIds, "Records must be ingested before preparing reindex");
        assertTrue(lastIngestedRecordIds.length > 0, "No ingested record IDs available for reindex");
        reindexIndex = generateActualName(index, timeStamp);
        documentCountBeforeReindex = getRecordsInIndex(reindexIndex, lastIngestedRecordIds.length);
        indexerClient.deleteIndex(kindOf(reindexIndex));
        getRecordsInIndex(reindexIndex, 0);
        log.info("Deleted the index of '{}' with {} documents, retaining the records in Storage",
            reindexIndex, documentCountBeforeReindex);
    }

    public void i_trigger_reindex_for_kind_with_cursor(String kind, String cursor) {
        triggerReindex(generateActualName(kind, timeStamp), cursor, Map.of());
    }

    public void i_trigger_reindex_for_kind_with_force_clean(String kind) {
        String actualKind = generateActualName(kind, timeStamp);
        triggerReindex(actualKind, "", Map.of("force_clean", "true"));
    }

    public void i_should_be_able_to_search_record_with_index_by_numeric_range(
            int expectedCount, String index, String field, double lower, double upper) {
        String actualIndex = generateActualName(index, timeStamp);
        assertQueryReturns(expectedCount, actualIndex,
            field + " in [" + lower + ", " + upper + "]",
            () -> countOf(SearchQueries.withinRange(kindOf(actualIndex), field, lower, upper)));
    }

    public void i_trigger_reindex_for_invalid_kind(String invalidKind, String cursor) {
        try {
            triggerReindex(invalidKind, cursor, Map.of());
        } catch (ClientException e) {
            if (e.getStatusCode() != 400) {
                throw e;
            }
            lastReindexStatusCode = e.getStatusCode();
            log.info("Expected invalid-kind reindex response: {}", e.getMessage());
        }
    }

    public void i_should_get_successful_reindex_response() {
        assertTrue(lastReindexStatusCode == 200 || lastReindexStatusCode == 202,
            "Expected a successful reindex response (200 or 202), but got: " + lastReindexStatusCode);
    }

    public void i_should_verify_reindexed_documents_in_index(String index) {
        String actualIndex = generateActualName(index, timeStamp);
        assertEquals(reindexIndex, actualIndex, "Verify the index prepared for reindex");
        assertTrue(documentCountBeforeReindex > 0, "A non-empty baseline is required for reindex");
        getRecordsInIndex(actualIndex, Math.toIntExact(documentCountBeforeReindex));
        String kind = kindOf(actualIndex);
        for (String id : lastIngestedRecordIds) {
            assertEquals(1, countOf(SearchQueries.byId(kind, id)),
                "Reindex must restore the removed document: " + id);
        }
    }

    public void i_should_get_reindex_error_response_with_status_code(int expectedStatusCode) {
        assertEquals(expectedStatusCode, lastReindexStatusCode, "Unexpected reindex error status code");
    }

    private void triggerReindex(String kind, String cursor, Map<String, String> queryParams) {
        Map<String, String> payload = new HashMap<>();
        payload.put("kind", kind);
        payload.put("cursor", cursor);
        String body = new Gson().toJson(payload);
        HttpResponse<?> response;
        if (queryParams.isEmpty()) {
            response = indexerClient.reindex(body);
        } else {
            // IndexerClient.reindex(body, Map) treats the map as headers, so query parameters go in the path.
            String query = queryParams.entrySet().stream()
                .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8) + "="
                    + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
            try {
                response = indexerClient.post(DEFAULT_USER, ServiceType.INDEXER_V2, "reindex?" + query, body);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        lastReindexStatusCode = response.statusCode();
        log.info("Reindex of kind='{}' with params={} returned status={}", kind, queryParams, lastReindexStatusCode);
    }

}
