package com.elevatorsim.web;

import com.elevatorsim.core.Direction;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("Web: JSON writer and form parser")
class JsonTest {

    @Test
    void writesNestedStructuresInOrder() {
        Object value = Json.object(
                "tick", 3,
                "flags", Arrays.asList(true, null),
                "car", Json.object("id", "A", "direction", Direction.UP));

        assertEquals("{\"tick\":3,\"flags\":[true,null],\"car\":{\"id\":\"A\",\"direction\":\"UP\"}}", Json.write(value));
    }

    @Test
    void escapesQuotesControlCharactersAndMarkup() {
        assertEquals("\"say \\\"hi\\\" \\\\ \\n \\u003cb\\u003e\"", Json.write("say \"hi\" \\ \n <b>"));
    }

    @Test
    void writesNumbersSafely() {
        assertEquals("[2.5,7,null]", Json.write(List.of(2.5, 7L, Double.NaN)));
    }

    @Test
    void objectNeedsKeyValuePairs() {
        assertThrows(IllegalArgumentException.class, () -> Json.object("only-a-key"));
    }

    @Test
    void parsesUrlEncodedForms() {
        Map<String, String> form = Json.parseForm("from=3&to=10&name=least-busy&note=a%20b+c&flag");

        assertEquals(Map.of("from", "3", "to", "10", "name", "least-busy", "note", "a b c", "flag", ""), form);
        assertEquals(Map.of(), Json.parseForm(null));
        assertEquals(Map.of(), Json.parseForm(""));
    }
}
