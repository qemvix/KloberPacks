package com.kloberpacks.util;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The JSON layer has to be dependable: it stores the player's whole configuration. */
class JsonTest {
	@Test
	void parsesPrimitives() {
		Map<String, Object> map = Json.parseObject("{\"s\":\"x\",\"i\":42,\"d\":1.5,\"b\":true,\"n\":null}");
		assertEquals("x", Json.string(map, "s", ""));
		assertEquals(42, Json.integer(map, "i", 0));
		assertEquals(1.5d, (Double) map.get("d"), 0.0001);
		assertTrue(Json.bool(map, "b", false));
		assertFalse(map.containsKey("n") && map.get("n") != null);
	}

	@Test
	void missingKeysFallBackInsteadOfThrowing() {
		Map<String, Object> map = Json.parseObject("{}");
		assertEquals("fallback", Json.string(map, "absent", "fallback"));
		assertEquals(-1, Json.integer(map, "absent", -1));
		assertFalse(Json.bool(map, "absent", false));
		assertTrue(Json.array(map, "absent").isEmpty());
		assertTrue(Json.object(map, "absent").isEmpty());
	}

	@Test
	void nestedStructuresKeepOrder() {
		Map<String, Object> map = Json.parseObject("{\"b\":1,\"a\":2,\"c\":{\"z\":1,\"y\":2}}");
		assertEquals(List.of("b", "a", "c"), List.copyOf(map.keySet()));
		Map<String, Object> nested = Json.object(map, "c");
		assertEquals(List.of("z", "y"), List.copyOf(nested.keySet()));
	}

	@Test
	void escapesRoundTrip() {
		Map<String, Object> map = new LinkedHashMap<>();
		map.put("quote", "she said \"hi\"");
		map.put("newline", "line1\nline2");
		map.put("slash", "a/b\\c");
		map.put("tab", "x\ty");
		map.put("unicode", "smile \u263a ampersand &");
		String written = Json.write(map);
		Map<String, Object> back = Json.parseObject(written);
		assertEquals(map, back);
	}

	@Test
	void arraysAndNumbersRoundTrip() {
		String text = "{\"list\":[1,2,3],\"strs\":[\"a\",\"b\"],\"nested\":[[1],[2]]}";
		Map<String, Object> map = Json.parseObject(text);
		assertEquals(List.of("a", "b"), Json.stringList(map, "strs"));
		List<Object> list = Json.array(map, "list");
		assertEquals(3, list.size());
		assertInstanceOf(Number.class, list.get(0));
		// The writer pretty-prints, so compare the parsed structure rather than the formatting.
		assertEquals(map, Json.parseObject(Json.write(map)));
	}

	@Test
	void malformedInputThrowsWithPosition() {
		Json.JsonException error = assertThrows(Json.JsonException.class, () -> Json.parseObject("{\"a\":"));
		assertNotNull(error.getMessage());
		assertThrows(Json.JsonException.class, () -> Json.parseObject("not json"));
		assertThrows(Json.JsonException.class, () -> Json.parseObject("[1,2]"));
	}

	@Test
	void writerEscapesControlCharacters() {
		Map<String, Object> map = new LinkedHashMap<>();
		map.put("k", "a\u0001b");
		String written = Json.write(map);
		assertTrue(written.contains("\\u0001"), written);
		assertEquals(map, Json.parseObject(written));
	}

	@Test
	void orderedBuilderProducesValidJson() {
		String json = new Json.OrderedBuilder().put("version", 3).put("name", "test").json();
		Map<String, Object> map = Json.parseObject(json);
		assertEquals(3, Json.integer(map, "version", 0));
		assertEquals("test", Json.string(map, "name", ""));
	}
}
