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

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.opengroup.osdu.core.common.model.search.Point;
import org.opengroup.osdu.core.common.model.search.QueryRequest;
import org.opengroup.osdu.core.common.model.search.SpatialFilter;

/**
 * Builds Search v2 requests for the checks the indexer acceptance tests make on indexed records.
 *
 * <p>The tests observe indexing only through the public Search API, so every check is expressed as
 * a Search query on a kind: a Lucene query string, or a spatial filter for geo checks.
 */
public final class SearchQueries {

    /** Number of records requested when the records themselves are inspected. */
    static final int RECORD_LIMIT = 100;

    private SearchQueries() {
    }

    /** All records of the kind. Only the total count is of interest. */
    public static QueryRequest all(String kind) {
        return countRequest(kind, null);
    }

    /** Records whose field equals the value. */
    public static QueryRequest byField(String kind, String field, String value) {
        return countRequest(kind, field + ":" + quote(value));
    }

    /** Records that carry the tag with the given value. */
    public static QueryRequest byTag(String kind, String tagKey, String tagValue) {
        return countRequest(kind, "tags." + tagKey + ":" + quote(tagValue));
    }

    /** The record with the given id. */
    public static QueryRequest byId(String kind, String id) {
        return byField(kind, "id", id);
    }

    /** Records that have a value for the field. */
    public static QueryRequest exists(String kind, String field) {
        return countRequest(kind, "_exists_:" + field);
    }

    /** Records whose geo field lies within the bounding box. */
    public static QueryRequest withinBoundingBox(String kind, String field, double topLatitude,
                                                 double topLongitude, double bottomLatitude,
                                                 double bottomLongitude) {
        SpatialFilter.ByBoundingBox boundingBox = new SpatialFilter.ByBoundingBox(
            new Point(topLatitude, topLongitude), new Point(bottomLatitude, bottomLongitude));
        SpatialFilter filter = new SpatialFilter();
        filter.setField(field);
        filter.setByBoundingBox(boundingBox);
        QueryRequest request = countRequest(kind, null);
        request.setSpatialFilter(filter);
        return request;
    }

    /** Records whose numeric field lies within the given range (bounds inclusive). */
    public static QueryRequest withinRange(String kind, String field, double lower, double upper) {
        return countRequest(kind, range(field, lower, upper));
    }

    /** Records whose numeric point coordinates both lie within the given ranges (bounds inclusive). */
    public static QueryRequest withinCoordinateRanges(String kind, String pointX, double topX,
                                                      double bottomX, String pointY, double topY,
                                                      double bottomY) {
        return countRequest(kind, range(pointX, topX, bottomX) + " AND " + range(pointY, topY, bottomY));
    }

    /** Records with one nested object that matches both nested field values. */
    public static QueryRequest nested(String kind, String path, String firstField, String firstValue,
                                      String secondField, String secondValue) {
        return countRequest(kind, String.format("nested(%s, (%s:%s AND %s:%s))",
            path, relativeTo(path, firstField), quoteIfText(firstValue),
            relativeTo(path, secondField), quoteIfText(secondValue)));
    }

    /** Records of the kind with their stored fields, matching the optional query. */
    public static QueryRequest records(String kind, String query) {
        QueryRequest request = baseRequest(kind, query);
        request.setLimit(RECORD_LIMIT);
        return request;
    }

    /** Wraps the value in quotes so Lucene treats it as one literal term. */
    static String quote(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    /**
     * Whether the dotted path is present, either as one key or as nested objects (possibly inside
     * arrays), because Search can return an indexed dotted field in either shape.
     */
    static boolean hasPath(Object node, String path) {
        if (node instanceof List<?> list) {
            return list.stream().anyMatch(element -> hasPath(element, path));
        }
        if (!(node instanceof Map<?, ?> map)) {
            return false;
        }
        if (map.containsKey(path)) {
            return true;
        }
        for (int dot = path.indexOf('.'); dot > 0; dot = path.indexOf('.', dot + 1)) {
            Object child = map.get(path.substring(0, dot));
            if (child != null && hasPath(child, path.substring(dot + 1))) {
                return true;
            }
        }
        return false;
    }
    /** Inside {@code nested(path, (...))} Search expects field names relative to the nested path. */
    private static String relativeTo(String path, String field) {
        String prefix = path + ".";
        return field.startsWith(prefix) ? field.substring(prefix.length()) : field;
    }

    private static String quoteIfText(String value) {
        return isNumber(value) ? value : quote(value);
    }

    private static boolean isNumber(String value) {
        try {
            Double.parseDouble(value);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static String range(String field, double first, double second) {
        double lower = Math.min(first, second);
        double upper = Math.max(first, second);
        return String.format("%s:[%s TO %s]", field, plain(lower), plain(upper));
    }

    private static String plain(double value) {
        return new BigDecimal(Double.toString(value)).stripTrailingZeros().toPlainString();
    }

    private static QueryRequest countRequest(String kind, String query) {
        QueryRequest request = baseRequest(kind, query);
        request.setLimit(1);
        request.setReturnedFields(List.of("id"));
        return request;
    }

    private static QueryRequest baseRequest(String kind, String query) {
        QueryRequest request = new QueryRequest();
        request.setKind(kind);
        request.setQuery(query);
        request.setTrackTotalCount(true);
        return request;
    }
}
