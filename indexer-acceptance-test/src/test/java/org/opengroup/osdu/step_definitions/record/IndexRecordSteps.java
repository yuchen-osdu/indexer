/*
 *  Copyright 2020-2022 Google LLC
 *  Copyright 2020-2022 EPAM Systems, Inc
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */

package org.opengroup.osdu.step_definitions.record;

import io.cucumber.datatable.DataTable;
import io.cucumber.java.Scenario;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.opengroup.osdu.common.SchemaServiceRecordSteps;

@Slf4j
@SuppressWarnings("unused")
public class IndexRecordSteps extends SchemaServiceRecordSteps {

    public IndexRecordSteps() {
        super();
    }

    @Before
    public void before(Scenario scenario) {
        this.scenario = scenario;
    }

    @Given("^the schema is created with the following kind$")
    public void the_schema_is_created_with_the_following_kind(DataTable dataTable) {
        super.the_schema_is_created_with_the_following_kind(dataTable);
    }

    @Then("^I set starting stateful scenarios$")
    public void i_set_starting_stateful_scenarios() {
        super.i_set_scenarios_as_stateful(true);
    }

    @Then("^I set ending stateful scenarios$")
    public void i_set_ending_stateful_scenarios() {
        super.i_set_scenarios_as_stateful(false);
    }

    @When("^I ingest records with the \"(.*?)\" with \"(.*?)\" for a given \"(.*?)\"$")
    public void i_ingest_records_with_the_for_a_given(String record, String dataGroup, String kind) {
        super.i_ingest_records_with_the_for_a_given(record, dataGroup, kind);
    }

    @Then("^I should get the (\\d+) documents for the \"([^\"]*)\" in the Elastic Search$")
    public void i_should_get_the_documents_for_the_in_the_Elastic_Search(int expectedCount, String index) throws Throwable {
        super.i_should_get_the_documents_for_the_in_the_Elastic_Search(expectedCount, index);
    }

    @Then("^I should not get any documents for the \"([^\"]*)\" in the Elastic Search$")
    public void i_should_not_get_any_documents_for_the_index_in_the_Elastic_Search(String index) throws Throwable {
        super.i_should_not_get_any_documents_for_the_index_in_the_Elastic_Search(index);
    }

    @Then("^I can validate indexed meta attributes for the \"([^\"]*)\" and given \"([^\"]*)\"$")
    public void i_can_validate_indexed_meta_attributes(String index, String kind) {
        super.i_can_validate_indexed_attributes(index, kind);
    }

    @Then("^I should get the (\\d+) documents for the \"([^\"]*)\" in the Elastic Search with out \"(.*?)\"$")
    public void iShouldGetTheNumberDocumentsForTheIndexInTheElasticSearchWithOutSkippedAttribute(int expectedCount, String index, String skippedAttributes)
        throws Throwable {
        super.iShouldGetTheNumberDocumentsForTheIndexInTheElasticSearchWithOutSkippedAttribute(expectedCount, index, skippedAttributes);
    }

    @Then("^I should be able to search (\\d+) record with index \"([^\"]*)\" by tag \"([^\"]*)\" and value \"([^\"]*)\"$")
    public void iShouldBeAbleToSearchRecordByTagKeyAndTagValue(int expectedNumber, String index, String tagKey, String tagValue) {
        super.iShouldBeAbleToSearchRecordByTagKeyAndTagValue(index, tagKey, tagValue, expectedNumber);
    }

    @Then("^I clean up the index of the extended kinds \"([^\"]*)\" in the Elastic Search$")
    public void iShouldCleanupIndicesOfExtendedKinds(String extendedKinds) throws Throwable {
        super.iShouldCleanupIndicesOfExtendedKinds(extendedKinds);
    }

    @Then("^I should be able to search (\\d+) record with index \"([^\"]*)\" by extended data field \"([^\"]*)\" and value \"([^\"]*)\"$")
    public void iShouldBeAbleToSearchRecordByFieldAndFieldValue(int expectedNumber, String index, String fieldKey, String fieldValue) {
        super.iShouldBeAbleToSearchRecordByFieldAndFieldValue(index, fieldKey, fieldValue, expectedNumber);
    }

    @Then("^I should be able search (\\d+) documents for the \"([^\"]*)\" by bounding box query with points \\((-?\\d+), (-?\\d+)\\) and  \\((-?\\d+), (-?\\d+)\\) on field \"([^\"]*)\"$")
    public void i_should_get_the_documents_for_the_in_the_Elastic_Search_by_geoQuery(
        int expectedCount, String index, Double topLatitude, Double topLongitude, Double bottomLatitude, Double bottomLongitude, String field)
        throws Throwable {
        String actualName = generateActualName(index, getTimeStamp());
        super.i_should_get_the_documents_for_the_in_the_Elastic_Search_by_geoQuery(expectedCount, actualName, topLatitude, topLongitude, bottomLatitude,
            bottomLongitude, field);
    }

    @Then("^I should be able search (\\d+) documents for the \"([^\"]*)\" by nested \"([^\"]*)\" and properties \\(\"([^\"]*)\", (\\d+)\\) and  \\(\"([^\"]*)\", \"([^\"]*)\"\\)$")
    public void i_should_get_the_documents_for_the_in_the_Elastic_Search_by_nestedQuery(
        int expectedCount, String index, String path, String firstNestedProperty, String firstNestedValue, String secondNestedProperty,
        String secondNestedValue) throws Throwable {
        String actualName = generateActualName(index, getTimeStamp());
        super.i_should_get_the_documents_for_the_in_the_Elastic_Search_by_nestedQuery(expectedCount, actualName, path, firstNestedProperty, firstNestedValue,
            secondNestedProperty, secondNestedValue);
    }

    @Then("^I should be able search (\\d+) documents for the \"([^\"]*)\" by flattened inner properties \\(\"([^\"]*)\", \"([^\"]*)\"\\)$")
    public void i_should_be_able_search_documents_for_the_by_flattened_inner_properties(int expectedCount, String index, String flattenedField,
        String flattenedFieldValue) throws Throwable {
        String actualName = generateActualName(index, getTimeStamp());
        super.i_should_be_able_search_documents_for_the_by_flattened_inner_properties(expectedCount, actualName, flattenedField, flattenedFieldValue);

    }

    @Then("^I should get \"([^\"]*)\" in response, without hints in schema for the \"([^\"]*)\" that present in the \"([^\"]*)\" with \"([^\"]*)\" for a given \"([^\"]*)\"$")
    public void i_should_get_object_in_search_response_without_hints_in_schema(String objectInnerField, String index, String recordFile, String acl,
        String kind)
        throws Throwable {
        String actualName = generateActualName(index, getTimeStamp());
        super.i_should_get_object_in_search_response_without_hints_in_schema(objectInnerField, actualName, recordFile, acl, kind);
    }

    @Then("^I should be able to search for record from \"([^\"]*)\" by \"([^\"]*)\" for value \"([^\"]*)\" and find String arrays in \"([^\"]*)\" with \"([^\"]*)\"$")
    public void i_should_get_string_array_in_search_response(String index, String field, String fieldValue, String arrayField, String arrayValue)
            throws Throwable {
        super.i_should_get_string_array_in_search_response(index, field, fieldValue, arrayField, arrayValue);
    }

    @Then("^I should get \"([^\"]*)\" in search response for the \"([^\"]*)\"$")
    public void i_should_get_object_in_search_response(String innerField, String index)
            throws Throwable {
        super.i_should_get_object_in_search_response(innerField, index);
    }

    @Then("^I should be able search (\\d+) documents for the \"([^\"]*)\" by bounding box query with points \\((-?\\d+(?:\\.\\d+)?), (-?\\d+(?:\\.\\d+)?)\\) on field \"([^\"]*)\" and points \\((-?\\d+(?:\\.\\d+)?), (-?\\d+(?:\\.\\d+)?)\\) on field \"([^\"]*)\"$")
    public void i_should_get_the_documents_for_the_in_the_Elastic_Search_by_AsIngestedCoordinates (
            int expectedCount, String index, Double topPointX, Double bottomPointX, String pointX, Double topPointY, Double bottomPointY, String pointY) throws Throwable {
        super.i_should_get_the_documents_for_the_in_the_Elastic_Search_by_AsIngestedCoordinates(expectedCount, index, topPointX, bottomPointX, pointX, topPointY, bottomPointY, pointY);
    }

    @When("^I ingest records with xcollab value \"([^\"]*)\" included with the \"([^\"]*)\" with \"([^\"]*)\" for a given \"([^\"]*)\"$")
    public void i_ingest_records_with_xcollab_value_included(String xcollab, String recordFile, String acl, String kind) {
        super.i_ingest_records_with_xcollab_value_included_with_the_with_for_a_given(xcollab, recordFile, acl, kind);
    }

    @Then("^I should get the (\\d+) documents with xcollab value \"([^\"]*)\" included for the \"([^\"]*)\" in the Elastic Search$")
    public void i_should_get_documents_with_xcollab_value(int expectedNumber, String xcollab, String index) {
        super.i_should_get_the_documents_with_xcollab_value_included_for_the_in_the_Elastic_Search(expectedNumber, xcollab, index);
    }

    // ============ INDEX LIFECYCLE STEP DEFINITIONS ============

    @Given("^I have ingested records with the \"([^\"]*)\" with \"([^\"]*)\" for a given \"([^\"]*)\"$")
    public void iHaveIngestedRecordsWithTheWithForAGiven(String recordFile, String acl, String kind) {
        super.i_ingest_records_with_the_for_a_given(recordFile, acl, kind);
    }

    @When("I allow {int} seconds for the schema update to propagate")
    public void allowSchemaUpdateToPropagate(int seconds) throws InterruptedException {
        // Search does not expose mappings. A record written before the mapping merge
        // can retain the new fields in its source without making them searchable.
        TimeUnit.SECONDS.sleep(seconds);
    }

    @When("^the schema is updated with the following kind$")
    public void the_schema_is_updated_with_the_following_kind(DataTable dataTable) {
        super.the_schema_is_updated_with_the_following_kind(dataTable);
    }

    @When("^I delete the index using indexer service endpoint for kind \"([^\"]*)\"$")
    public void deleteIndexViaServiceEndpoint(String kind) {
        super.i_delete_index_via_service_endpoint(kind);
    }

    // ============ REINDEX V1 STEP DEFINITIONS ============

    @When("^I trigger reindex for the \"([^\"]*)\" with cursor \"([^\"]*)\"$")
    public void iTriggerReindexForTheWithCursor(String kind, String cursor) throws Throwable {
        super.i_trigger_reindex_for_kind_with_cursor(kind, cursor);
    }

    @When("^I delete the index for \"([^\"]*)\" and keep the records in Storage$")
    public void iPrepareMissingDocumentsBeforeReindex(String index) throws Throwable {
        super.i_prepare_missing_documents_before_reindex(index);
    }

    @When("^I trigger reindex for the \"([^\"]*)\" with force_clean enabled$")
    public void iTriggerReindexForTheWithForceCleanEnabled(String kind) throws Throwable {
        super.i_trigger_reindex_for_kind_with_force_clean(kind);
    }

    @When("^I trigger reindex for invalid \"([^\"]*)\" with cursor \"([^\"]*)\"$")
    public void iTriggerReindexForInvalidWithCursor(String invalidKind, String cursor) throws Throwable {
        super.i_trigger_reindex_for_invalid_kind(invalidKind, cursor);
    }

    @Then("^I should get successful reindex response$")
    public void iShouldGetSuccessfulReindexResponse() throws Throwable {
        super.i_should_get_successful_reindex_response();
    }

    @Then("^I should verify reindexed documents are present in the \"([^\"]*)\" in Elastic Search$")
    public void iShouldVerifyReindexedDocumentsArePresentInTheInElasticSearch(String index) throws Throwable {
        super.i_should_verify_reindexed_documents_in_index(index);
    }

    @Then("^I should be able to search (\\d+) record with index \"([^\"]*)\" by numeric field \"([^\"]*)\" in range ([^\\s]+) to ([^\\s]+)$")
    public void iShouldSearchByNumericRange(int expectedCount, String index, String field, double lower, double upper) {
        super.i_should_be_able_to_search_record_with_index_by_numeric_range(expectedCount, index, field, lower, upper);
    }

    @Then("^I should get error response with status code (\\d+)$")
    public void iShouldGetErrorResponseWithStatusCode(int statusCode) throws Throwable {
        super.i_should_get_reindex_error_response_with_status_code(statusCode);
    }
}
