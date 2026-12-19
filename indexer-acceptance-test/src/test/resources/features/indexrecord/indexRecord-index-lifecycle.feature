Feature: Index lifecycle of indexed kinds
  This feature validates what clients can observe of the index of a kind: records ingested over
  time stay searchable, deleting the index of a kind removes its documents, and new records or a
  reindex bring them back. Aliases and physical index names are internal and covered by unit tests.

  @lifecycle
  Scenario Outline: Records ingested in several batches are all searchable
    Given the schema is created with the following kind
      | kind   | index   | schemaFile   |
      | <kind> | <index> | <schemaFile> |
    Given I have ingested records with the "<recordFile1>" with "<acl>" for a given "<kind>"
    When I ingest records with the "<recordFile2>" with "<acl>" for a given "<kind>"
    Then I should get the 2 documents for the "<index>" in the Elastic Search

    Examples:
      | kind                                                      | recordFile1       | recordFile2        | index                                                    | schemaFile        | acl                          |
      | tenant1:indexer<timestamp>:alias-test--Integration:1.0.0 | alias_test_record | alias_test_record2 | tenant1-indexer<timestamp>-alias-test--integration-1.0.0 | alias_test_record | data.default.viewers@tenant1 |

  @lifecycle
  Scenario Outline: Documents are removed with the index of the kind and come back with new records and reindex
    Given the schema is created with the following kind
      | kind   | index   | schemaFile   |
      | <kind> | <index> | <schemaFile> |
    Given I have ingested records with the "<recordFile1>" with "<acl>" for a given "<kind>"
    Then I should get the 1 documents for the "<index>" in the Elastic Search
    When I delete the index using indexer service endpoint for kind "<kind>"
    Then I should not get any documents for the "<index>" in the Elastic Search
    When I ingest records with the "<recordFile2>" with "<acl>" for a given "<kind>"
    Then I should get the 1 documents for the "<index>" in the Elastic Search
    When I trigger reindex for the "<kind>" with cursor ""
    Then I should get successful reindex response
    And I should get the 2 documents for the "<index>" in the Elastic Search
    Then I delete the index using indexer service endpoint for kind "<kind>"

    Examples:
      | kind                                                       | recordFile1       | recordFile2        | index                                                      | schemaFile        | acl                          |
      | tenant1:indexer<timestamp>:alias-test--Integration:1.0.0 | alias_test_record | alias_test_record2 | tenant1-indexer<timestamp>-alias-test--integration-1.0.0 | alias_test_record | data.default.viewers@tenant1 |

  @lifecycle @schema-merge
  Scenario Outline: Schema update keeps existing documents searchable and indexes the new fields
    Given the schema is created with the following kind
      | kind   | index   | schemaFile   |
      | <kind> | <index> | <schemaFile> |
    Given I have ingested records with the "<recordFile>" with "<acl>" for a given "<kind>"
    Then I should get the 1 documents for the "<index>" in the Elastic Search
    When the schema is updated with the following kind
      | kind   | index   | schemaFile     |
      | <kind> | <index> | <recordFileV2> |
    And I allow 30 seconds for the schema update to propagate
    Then I should be able to search 1 record with index "<index>" by extended data field "data.WellName" and value "Schema Test Well 1"
    When I ingest records with the "<recordFileV2>" with "<acl>" for a given "<kind>"
    Then I should get the 2 documents for the "<index>" in the Elastic Search
    And I should be able to search 1 record with index "<index>" by extended data field "data.WellName" and value "Schema Test Well 1"
    And I should be able to search 1 record with index "<index>" by extended data field "data.NewTestField3" and value "This is a new field added in v2"
    And I should be able to search 1 record with index "<index>" by extended data field "data.NewTestField4" and value "200"

    Examples:
      | kind                                                        | recordFile           | recordFileV2         | index                                                        | schemaFile           | acl                          |
      | tenant1:indexer<timestamp>:revision-test--Integration:1.0.0 | schema_merge_test_v1 | schema_merge_test_v2 | tenant1-indexer<timestamp>-revision-test--integration-1.0.0 | schema_merge_test_v1 | data.default.viewers@tenant1 |
