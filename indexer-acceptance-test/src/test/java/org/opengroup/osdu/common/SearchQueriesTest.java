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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.opengroup.osdu.core.common.model.search.QueryRequest;

class SearchQueriesTest {

    private static final String KIND = "osdu:indexer1:test-data--Integration:1.1.0";

    @Test
    void allCountsEveryRecordOfTheKind() {
        QueryRequest request = SearchQueries.all(KIND);

        assertEquals(KIND, request.getKind());
        assertNull(request.getQuery());
        assertEquals(1, request.getLimit());
        assertTrue(request.isTrackTotalCount());
    }

    @Test
    void withinRangeOrdersBoundsAndFormatsCleanly() {
        QueryRequest request = SearchQueries.withinRange(KIND, "data.MeasuredValue", 100, 5);

        assertEquals("data.MeasuredValue:[5 TO 100]", request.getQuery());
    }

    @Test
    void fieldValueIsQuotedAsOneTerm() {
        QueryRequest request = SearchQueries.byField(KIND, "data.FacilityName.keywordLower", "facility 123");

        assertEquals("data.FacilityName.keywordLower:\"facility 123\"", request.getQuery());
    }

    @Test
    void quotesAndBackslashesInValuesAreEscaped() {
        QueryRequest request = SearchQueries.byField(KIND, "data.Name", "a \"b\" \\c");

        assertEquals("data.Name:\"a \\\"b\\\" \\\\c\"", request.getQuery());
    }

    @Test
    void idsWithColonsStayIntact() {
        QueryRequest request = SearchQueries.byId(KIND, "osdu:reference-data--Config:wellbore1");

        assertEquals("id:\"osdu:reference-data--Config:wellbore1\"", request.getQuery());
    }

    @Test
    void tagsAreQueriedUnderTheTagsField() {
        QueryRequest request = SearchQueries.byTag(KIND, "testtag", "testvalue");

        assertEquals("tags.testtag:\"testvalue\"", request.getQuery());
    }

    @Test
    void existsUsesTheExistsOperator() {
        assertEquals("_exists_:data.Location", SearchQueries.exists(KIND, "data.Location").getQuery());
    }

    @Test
    void boundingBoxBecomesASpatialFilter() {
        QueryRequest request = SearchQueries.withinBoundingBox(KIND, "data.SpatialLocation.Wgs84Coordinates",
            52, -100, 0, 100);

        assertNull(request.getQuery());
        assertEquals("data.SpatialLocation.Wgs84Coordinates", request.getSpatialFilter().getField());
        assertEquals(52, request.getSpatialFilter().getByBoundingBox().getTopLeft().getLatitude());
        assertEquals(-100, request.getSpatialFilter().getByBoundingBox().getTopLeft().getLongitude());
        assertEquals(0, request.getSpatialFilter().getByBoundingBox().getBottomRight().getLatitude());
        assertEquals(100, request.getSpatialFilter().getByBoundingBox().getBottomRight().getLongitude());
    }

    @Test
    void coordinateRangesAreOrderedAndWrittenWithoutExponents() {
        QueryRequest request = SearchQueries.withinCoordinateRanges(KIND,
            "data.X", 2504888.139, 2504888.138, "data.Y", -3525752.639, -3525752.640);

        assertEquals("data.X:[2504888.138 TO 2504888.139] AND data.Y:[-3525752.64 TO -3525752.639]",
            request.getQuery());
    }

    @Test
    void largeCoordinatesAreNotWrittenInScientificNotation() {
        QueryRequest request = SearchQueries.withinCoordinateRanges(KIND,
            "data.X", 1.0E7, 9.0E6, "data.Y", 5800000, 5700000);

        assertEquals("data.X:[9000000 TO 10000000] AND data.Y:[5700000 TO 5800000]", request.getQuery());
    }

    @Test
    void nestedQueryMatchesBothFieldsInsideTheSameNestedObject() {
        QueryRequest request = SearchQueries.nested(KIND, "data.NestedTest",
            "data.NestedTest.NumberTest", "12345", "data.NestedTest.StringTest", "test string");

        assertEquals("nested(data.NestedTest, (NumberTest:12345 AND StringTest:\"test string\"))",
            request.getQuery());
    }

    @Test
    void nestedQueryKeepsFieldsThatAreAlreadyRelative() {
        QueryRequest request = SearchQueries.nested(KIND, "data.NestedTest",
            "NumberTest", "12345", "StringTest", "test string");

        assertEquals("nested(data.NestedTest, (NumberTest:12345 AND StringTest:\"test string\"))",
            request.getQuery());
    }

    @Test
    void hasPathFindsDottedKeysAndNestedObjects() {
        Map<String, Object> dotted = Map.of("A.B.c", "x");
        Map<String, Object> nested = Map.of("A", Map.of("B", List.of(Map.of("c", "x"))));

        assertTrue(SearchQueries.hasPath(dotted, "A.B.c"));
        assertTrue(SearchQueries.hasPath(nested, "A.B.c"));
        assertFalse(SearchQueries.hasPath(nested, "A.B.d"));
        assertFalse(SearchQueries.hasPath(null, "A"));
    }

    @Test
    void recordsRequestReturnsStoredFields() {
        QueryRequest request = SearchQueries.records(KIND, "authority:\"osdu\"");

        assertTrue(request.getReturnedFields() == null || request.getReturnedFields().isEmpty());
        assertEquals(SearchQueries.RECORD_LIMIT, request.getLimit());
        assertEquals("authority:\"osdu\"", request.getQuery());
    }
}
