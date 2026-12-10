/*
  Copyright 2026 Google LLC
  Copyright 2026 EPAM Systems, Inc

  Licensed under the Apache License, Version 2.0 (the "License");
  you may not use this file except in compliance with the License.
  You may obtain a copy of the License at

    http://www.apache.org/licenses/LICENSE-2.0

  Unless required by applicable law or agreed to in writing, software
  distributed under the License is distributed on an "AS IS" BASIS,
  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
  See the License for the specific language governing permissions and
  limitations under the License.
 */

package org.opengroup.osdu.models;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.opengroup.osdu.core.test.client.HttpResponse;
import org.opengroup.osdu.core.test.client.SchemaClient;

/**
 * The indexer finds augmenter configurations with nested queries on data.Configurations and
 * data.Configurations.Paths. Those queries only work if the schema of the shared configuration kind
 * marks both properties as nested, so the schema is checked up front instead of letting the
 * scenarios time out.
 */
@Slf4j
public class SharedConfigurationIndexValidator {

    private static boolean validated = false;

    private SharedConfigurationIndexValidator() {
    }

    public static synchronized void ensureValid(String kind, SchemaClient schemaClient) {
        if (validated) {
            return;
        }

        HttpResponse<String> schemaResponse = schemaClient.getSchemaBody(kind);
        if (schemaResponse.statusCode() != 200) {
            throw new AssertionError(String.format("Schema of '%s' is not available: %d %s",
                kind, schemaResponse.statusCode(), schemaResponse.body()));
        }
        List<String> schemaProblems = schemaProblems(schemaResponse.body());
        if (!schemaProblems.isEmpty()) {
            // createIfNotExist keeps an existing schema, so the test schema file was not applied
            throw new AssertionError(String.format(
                "Schema of '%s' in the environment differs from the test schema: %s", kind, schemaProblems));
        }

        validated = true;
    }

    public static List<String> schemaProblems(String schemaJson) {
        List<String> problems = new ArrayList<>();
        JsonObject configurations = findProperty(JsonParser.parseString(schemaJson), "Configurations");
        if (configurations == null) {
            problems.add("property Configurations not found");
            return problems;
        }
        if (!isNestedHint(configurations)) {
            problems.add("Configurations is not marked x-osdu-indexing nested");
        }
        JsonObject paths = findProperty(configurations, "Paths");
        if (paths == null) {
            problems.add("property Configurations.Paths not found");
        } else if (!isNestedHint(paths)) {
            problems.add("Configurations.Paths is not marked x-osdu-indexing nested");
        }
        return problems;
    }

    // Depth-first search for the JSON schema definition of a property with the given name
    private static JsonObject findProperty(JsonElement node, String name) {
        if (node.isJsonObject()) {
            JsonObject object = node.getAsJsonObject();
            JsonElement properties = object.get("properties");
            if (properties != null && properties.isJsonObject()) {
                JsonElement property = properties.getAsJsonObject().get(name);
                if (property != null && property.isJsonObject()) {
                    return property.getAsJsonObject();
                }
            }
            for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                JsonObject found = findProperty(entry.getValue(), name);
                if (found != null) {
                    return found;
                }
            }
        } else if (node.isJsonArray()) {
            for (JsonElement element : node.getAsJsonArray()) {
                JsonObject found = findProperty(element, name);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static boolean isNestedHint(JsonObject property) {
        JsonElement hint = property.get("x-osdu-indexing");
        if (hint == null || !hint.isJsonObject()) {
            return false;
        }
        JsonElement type = hint.getAsJsonObject().get("type");
        return type != null && "nested".equals(type.getAsString());
    }
}
