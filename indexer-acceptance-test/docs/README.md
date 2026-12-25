### Running E2E Tests

These acceptance tests use the shared **os-core-test** library
(`org.opengroup.osdu:os-core-test`) for authentication, service configuration and HTTP access.
Service hosts are no longer configured per service. Instead a single `HOST` (plus
`DATA_PARTITION_ID`) is provided and os-core-test derives each service URL from it:

| service       | derived URL                       |
|---------------|-----------------------------------|
| indexer       | `{HOST}/api/indexer/v2/`          |
| storage       | `{HOST}/api/storage/v2/`          |
| schema        | `{HOST}/api/schema-service/v1/`   |
| search        | `{HOST}/api/search/v2/`           |
| entitlements  | `{HOST}/api/entitlements/v2/`     |

> Migration note: the former `INDEXER_HOST`, `STORAGE_HOST`, `SEARCH_HOST` and `SCHEMA_HOST`
> variables are no longer used. Set `HOST` and `DATA_PARTITION_ID` instead. A ready-to-edit
> template is provided in [`.env.example`](../cimpl-variables.yml); copy it to `.env` or export the
> variables in your environment.

You will need the following environment variables defined.

| name                               | value                                    | description                                                                                | sensitive? | source                              |
|------------------------------------|------------------------------------------|--------------------------------------------------------------------------------------------|------------|-------------------------------------|
| `HOST`                             | eg. `https://osdu.com`                   | Base host for all OSDU services (indexer, storage, schema, search, entitlements)           | no         | output of infrastructure deployment |
| `DATA_PARTITION_ID`                | ex `opendes`                             | Default `data-partition-id` header used by os-core-test clients                            | no         | -                                   |
| `ENTITLEMENTS_DOMAIN`              | eg. `group`                              | Group domain used when building record ACLs (falls back to `GROUP_ID`, then `group`)       | no         | -                                   |

Authentication can be provided as OIDC config:

| name                                            | value                                   | description                         | sensitive? | source |
|-------------------------------------------------|-----------------------------------------|-------------------------------------|------------|--------|
| `PRIVILEGED_USER_OPENID_PROVIDER_CLIENT_ID`     | `********`                              | Client Id for `$INTEGRATION_TESTER` | yes        | -      |
| `PRIVILEGED_USER_OPENID_PROVIDER_CLIENT_SECRET` | `********`                              | secret for `$INTEGRATION_TESTER`    | yes        | -      |
| `PRIVILEGED_USER_OPENID_PROVIDER_SCOPE`         | ex `openid` (optional)                  | OAuth scope(s) for PRIVILEGED_USER  | no         | -      |
| `TEST_OPENID_PROVIDER_URL`                      | `https://keycloak.com/auth/realms/osdu` | OpenID provider url                 | yes        | -      |

Or a token can be used directly from an env variable (skips OpenID):

| name                    | value      | description           | sensitive? | source |
|-------------------------|------------|-----------------------|------------|--------|
| `PRIVILEGED_USER_TOKEN` | `********` | PRIVILEGED_USER Token | yes        | -      |

#### How the tests observe indexing

The tests never connect to Elasticsearch and need no cluster host or credentials. They depend on the
**Search** service and only use public APIs:

- **Search** (`/api/search/v2/query`) for every content check: counts, field and tag queries, geo
  bounding boxes, nested and flattened fields, as-ingested coordinates, collaboration context and
  the stored record fields. Queries are built in `SearchQueries`.
- **Indexer** `DELETE /index?kind=` (requires `users.datalake.ops`) to drop the index of a kind, and
  `POST /reindex` (requires `SearchServiceRole.ADMIN` / `service.search.admin`) to rebuild it from
  the records in Storage.

Indexing is asynchronous, so each check polls Search until the expected state shows up. A kind
without an index answers 404 from Search, which the tests treat as zero documents.

Aliases, physical index names, mappings and the handling of legacy non-aliased indices are internal
to the indexer and are not asserted here. They are covered by the indexer unit tests.
#### User role verification

On start-up os-core-test verifies that the test user holds the required entitlements roles. The
expected roles are declared in [`src/test/resources/required-roles.json`](../src/test/resources/required-roles.json)
and must stay in sync with the integration account below. Set `"enabled": false` in that file (or
`USER_ROLES_CHECK_ENABLED=false`) to skip the check.

#### Entitlements configuration for Integration Accounts

| INTEGRATION_TESTER (PRIVILEGED_USER) | NO_DATA_ACCESS_TESTER |
|--------------------------------------|-----------------------|
| users                                |                       |
| users.datalake.ops                   |                       |
| service.storage.creator              |                       |
| service.entitlements.user            |                       |
| service.search.user                  |                       |
| service.search.admin                 |                       |

Execute following command to build code and run all the integration tests:

 ```bash
 # Note: this assumes that the environment variables for integration tests as outlined
 #       above are already exported in your environment (or present in a .env file).
 # build + install integration test core
 $ (cd indexer-acceptance-test && mvn clean verify)
 ```

### Reindex coverage

Run the focused acceptance suite with:

```bash
cd indexer-acceptance-test
mvn test -Dtest=RunReindexTest
```

The reindex scenarios wait until all ingested records are searchable, delete the index of the kind
with `DELETE /index?kind=` and wait until Search finds no documents. They then trigger the reindex
and assert that every record ID is searchable again and that the document count matches the
original. Storage records are retained throughout. Invalid-kind scenarios capture the typed
client's expected HTTP 400 exception; unexpected client failures still fail the scenario. The
endpoint returns a status without a task ID, so success steps do not require one.

The index lifecycle scenarios (`RunIndexLifecycleTest`) cover what clients see of index changes:
documents disappear with the index of the kind and come back with new records or a reindex, and a
schema update keeps existing documents searchable while indexing the new fields.
## License

Copyright © Google LLC

Copyright © EPAM Systems

Copyright © ExxonMobil

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

[http://www.apache.org/licenses/LICENSE-2.0](http://www.apache.org/licenses/LICENSE-2.0)

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
