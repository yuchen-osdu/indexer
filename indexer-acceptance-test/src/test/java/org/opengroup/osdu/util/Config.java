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

package org.opengroup.osdu.util;

import lombok.experimental.UtilityClass;
import org.opengroup.osdu.core.test.config.EnvLoader;

/**
 * Indexer-specific test configuration.
 *
 * <p>Service hosts and the data-partition header are resolved by os-core-test
 * ({@code org.opengroup.osdu.core.test.service.ServicesConfig} via {@code HOST} and
 * {@code DATA_PARTITION_ID}). This class only retains the entitlements domain used when
 * building ACL group names. Index content is read through the Search API.
 *
 * <p>All values are read through {@link EnvLoader}, so {@code .env} files, system properties and
 * environment variables resolve with the same precedence used by the rest of the library.
 */

@UtilityClass
public class Config {

    private static final String DEFAULT_ENTITLEMENTS_DOMAIN = "group";

    /**
     * Entitlements domain used when building ACL group names. Falls back to {@code GROUP_ID} (and
     * then to {@code group}) to preserve the behaviour of the removed {@code AnthosConfig} helper.
     */
    public static String getEntitlementsDomain() {
        String domain = EnvLoader.get("ENTITLEMENTS_DOMAIN");
        if (domain != null && !domain.isEmpty()) {
            return domain;
        }
        return EnvLoader.get("GROUP_ID", DEFAULT_ENTITLEMENTS_DOMAIN);
    }
}
