# ADR 0001: How acceptance tests verify indexing without direct Elasticsearch access

- Status: Accepted
- Date: 2026-12-03 (updated 2026-12-09)
- Related: indexer MR !1041, issue #439, os-core-test MR !65 and !68

## Context

The indexer acceptance tests (`indexer-acceptance-test`) read and write Elasticsearch directly. They create and delete indices, load documents, refresh indices and check mappings, aliases and raw `_source`.

This has two problems:

- Every environment that runs the tests must expose Elasticsearch to the test runner, with its own host and credentials.
- The tests depend on the Elasticsearch client version and on internal index names.

The current proposal (MR !1041) replaces this with a hidden "index probe" API in the indexer, called `/_internal/index-probe/**`. The probe uses the indexer's own cluster credentials and can create, write and delete indices. It is off by default and limited to test indices, but it still:

- stays in the production artifact permanently, behind a configuration flag;
- gives the tests write access to the cluster through the indexer's credentials;
- needs a service change each time a test needs a new check.

## Decision drivers

- No Elasticsearch exposure or credentials for the test runner.
- No new write-capable surface in the production service.
- Tests check the behaviour clients see, not internals.
- Failures must still be diagnosable.
- Tests must be stable with asynchronous indexing.

## Options

### A. Direct Elasticsearch access (status quo)

The tests use the Elasticsearch client with a host and credentials per environment.

- Pros: can check anything, including mappings, aliases and physical indices. No service changes.
- Cons: exposes the cluster to the test runner, ties the tests to a client version, and needs credentials in every environment.

### B. Public APIs only

The tests use only APIs that clients already use:

- Search for content checks: counts, fields, tags, geo, nested and `_source` of a record.
- `DELETE /index?kind=` (`CleanupIndiciesApi`) to drop a kind's index. It is entitlement-gated and audit logged.
- `POST /reindex` (kind, records, full) to rebuild indices from storage. It is asynchronous.
- Mapping changes on a DEVELOPMENT schema to test `force_clean`.
- Alias and physical index details are covered by unit tests. Acceptance tests check behaviour instead, for example "a deleted kind is not found, and is found again after re-ingest".

- Pros: no new surface, no Elasticsearch access, no credentials, tests match what clients see, and the probe code can be deleted.
- Cons: cannot check internals directly. Some checks become indirect, for example "deleted kind not found" can look the same as "ingestion broke". Needs polling for eventual consistency. Test principals need the entitlements for `DELETE /index` and reindex.

### C. Hidden index probe (MR !1041 as it stands)

The indexer exposes hidden endpoints for index, document, refresh, search and mapping operations, using its own credentials.

- Pros: direct checks without exposing Elasticsearch to the runner. Fast to add new checks, and the tests can read `_source` and mappings.
- Cons: a permanent write-capable surface in production, which is hard to justify in a security review even when it is off by default. Every new check changes the service. It duplicates the Search API and `CleanupIndiciesApi`.

## Comparison

| Criterion | A. Direct | B. Public APIs | C. Hidden probe |
|---|---|---|---|
| Elasticsearch exposed to runner | Yes | No | No |
| Credentials in test environments | Yes | No | No |
| New production surface | No | No | Yes, write-capable |
| Checks internals (mappings, aliases, physical names) | Yes | No, unit tests instead | Yes |
| Adding a new check | Test change | Test change | Test change plus service change |
| Diagnosing failures | Best | Good, with logs and polling | Good |
| Security review | Hard (direct cluster access) | Easy | Hard (write access with service credentials) |

## Decision

Option B.

- Content and behaviour checks go through Search and the public reindex and cleanup APIs.
- Internal behaviour (aliases, physical index names, the legacy index without an alias, mapping details) moves to unit tests.
- Option C is not merged. Its code and the `/_internal/index-probe` endpoints are removed from MR !1041.

## Consequences

- MR !1041 is reduced to acceptance test and indexer unit test changes. The indexer changes for the probe are dropped.
- `indexer-acceptance-test` has no direct Elasticsearch dependency, client usage, or cluster configuration/credentials. Note that `os-core-test:2.2.0` still brings `ElasticClient` and `elasticsearch-java` transitively for other consumers (restored in `os-core-test` MR !68); `indexer-acceptance-test` does not use them.
- `IndexProbeClient` in `os-core-test` (MR !65, released in 2.0.0 and 2.2.0) is unused by the indexer and should be deprecated or removed in a follow-up `os-core-test` MR unless another consumer adopts it.
- Acceptance tests now depend on the Search service and become slower, because they poll Search and wait for reindex tasks.
- Test environments need a principal with `users.datalake.ops` (for `DELETE /index`) and `SearchServiceRole.ADMIN` (`service.search.admin`, for `POST /reindex`), and a DEVELOPMENT schema for the `force_clean` test.
- The legacy `testing/indexer-test-*` modules are out of scope for this ADR and still use Elasticsearch directly.
- Follow-up: confirm that acceptance CI jobs no longer receive Elasticsearch credentials from shared CI configuration.

## Open questions

Resolved before acceptance (see "Verified on the dev environment"):

1. Search answers 404 or an empty result for a kind without an index. The "deleted kind not found" check relies on this.
2. Search returns record ids and `_source`, and honours the `x-collaboration` header.
4. The legacy index without an alias is covered by unit tests only (`IndicesServiceTest`). No acceptance check is planned.

Follow-up, not blocking acceptance:

3. Reindex duration in the pipeline is not measured yet. Polling timeouts use the current defaults and should be adjusted from pipeline timings.
5. The test principal was verified on dev only. Confirm `DELETE /index` and reindex entitlements in each other environment before enabling the suite there.

## Implementation

Done in MR !1041:

- The probe (`AcceptanceIndexApi`, `AcceptanceIndexService`, `IndexProbePayloads`, their configuration flag, Helm value and audit event) is removed from the indexer.
- Acceptance tests use `SearchClient` for content checks (`SearchQueries` builds the requests) and `IndexerClient` for `DELETE /index` and `POST /reindex`. `IndexProbeClient` is no longer used.
- The reindex scenarios delete the index of the kind, wait until Search finds nothing, reindex, and check that every record is searchable again; an additional `force_clean` scenario updates a DEVELOPMENT schema field from `string` to `integer` on an existing index, triggers `force_clean`, and verifies the rebuilt mapping via a numeric range query (`SearchQueries.withinRange`).
- New `indexRecord-index-lifecycle.feature` checks behaviour: records from several batches are searchable, documents disappear with the index and return after new records and a reindex, and a schema update keeps old documents searchable and indexes the new fields.
- Unit tests in `indexer-core` cover the internal behaviours that moved out of acceptance tests: `IndicesServiceTest` (legacy non-aliased index preservation on create, alias deletion targeting only the backing physical index, legacy plain index deletion and cache invalidation), `ReindexServiceTest` (`force_clean` runs the mapping rebuild before records are replayed, `update_schema_mapping` merges without dropping the index, `force_clean` takes precedence, plain reindex leaves the index untouched), and `IndexerMappingServiceTest` (syncing missing meta attributes with kind-derived `authority`/`source` constant values).
- `SearchQueries` builds the Search requests, with unit tests in `SearchQueriesTest`, including the numeric range helper (`withinRange`).

Removed from the acceptance tests because they need internals:

- Mapping assertion in the basic indexing scenario.
- "Synchronize meta attribute mapping on existing indexed kind" (needs an index created with a custom mapping).
- Alias and physical-index assertions, and the pre-existing non-aliased index scenario (`indexRecord-alias.feature`).
- The index-only marker document in the force-clean reindex scenario.
- The mapping validation of the shared configuration index. Only its schema is checked.

## Verified on the dev environment

The whole acceptance module passed against the dev environment (54 tests, 1 skipped: the `/info` branch check that only runs in the pipeline). It confirmed:

- Search accepts the queries used by `SearchQueries`: field, `_exists_`, tag, geo bounding box, coordinate range, numeric range and `nested(...)`.
- Fields inside `nested(path, (...))` must be relative to the path (`NumberTest`, not `data.NestedTest.NumberTest`).
- Search returns the meta attributes and honours the `x-collaboration` header.
- Search answers 404 or an empty result for a kind without an index, and the documents return after re-ingest and reindex.
- The test principal is allowed to call `DELETE /index` and `POST /reindex`.

Two things to keep in mind when writing tests this way:

- A schema file carries its own kind, so a scenario kind that differs from it has no schema. Use the same entity type, or a separate schema file.
- Values in data tables of scenario outlines keep the quotes written in the examples table, unlike step parameters.

The `force_clean` type-change scenario (`indexRecord-reindex.feature`) was added after the 54-test run. It passed on dev on its own.

Unit tests in `indexer-core` pass with the current branch, which includes the merge of `origin/master` (626 tests, 8 skipped, 0 failures).

## Coverage limits

- The legacy index without an alias is covered by unit tests only (`IndicesServiceTest`). Creating one in a live environment needs direct Elasticsearch writes, which this decision excludes.
- The acceptance suite is verified on dev only. Other environments need the entitlement check in open question 5.
- Reindex duration is not measured (open question 3).