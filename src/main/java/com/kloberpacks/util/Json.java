package com.kloberpacks.util;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A tiny, dependency-free JSON reader/writer used for KloberPacks' own files.
 *
 * <p>Minecraft ships Gson, but Gson is a Minecraft library rather than a guaranteed mod classpath
 * entry in unit tests, and its API has moved between the versions KloberPacks targets. The
 * configuration format is small and fixed, so a self-contained parser keeps both the runtime and the
 * tests independent of the game.
 *
 * <p>Parsing tolerates arbitrary whitespace and rejects malformed documents with
 * {@link JsonException}; callers fall back to safe defaults when that happens.
 */
public final class Json {
	private Json() {
	}

	public static final class JsonException extends RuntimeException {
		public JsonException(String message) {
			super(message);
		}
	}

	public static final class OrderedBuilder {
		private final Map<String, Object> values = new LinkedHashMap<>();

		public OrderedBuilder put(String key, Object value) {
			this.values.put(key, value);
			return this;
		}

		public Map<String, Object> map() {
			return this.values;
		}

		public String json() {
			return write(this.values);
		}
	}

	/** Parse any JSON value. Objects become {@code Map<String,Object>}, arrays {@code List<Object>}. */
	public static Object parse(String text) {
		Parser parser = new Parser(text);
		Object value = parser.readValue();
		parser.skipWhitespace();
		if (!parser.atEnd()) {
			throw new JsonException("Trailing content at position " + parser.position());
		}
		return value;
	}

	/** Parse an object. Throws {@link JsonException} when the document is not an object. */
	@SuppressWarnings("unchecked")
	public static Map<String, Object> parseObject(String text) {
		if (text == null || text.isBlank()) {
			throw new JsonException("Empty document");
		}
		Object value = parse(text);
		if (!(value instanceof Map)) {
			throw new JsonException("Expected a JSON object");
		}
		return (Map<String, Object>) value;
	}

	// ---------------------------------------------------------------- typed accessors

	public static String string(Map<String, Object> object, String key, String fallback) {
		Object value = object.get(key);
		if (value instanceof String s) {
			return s;
		}
		if (value instanceof Number n) {
			return String.valueOf(n);
		}
		if (value instanceof Boolean b) {
			return String.valueOf(b);
		}
		return fallback;
	}

	public static boolean bool(Map<String, Object> object, String key, boolean fallback) {
		Object value = object.get(key);
		if (value instanceof Boolean b) {
			return b;
		}
		if (value instanceof Number n) {
			return n.intValue() != 0;
		}
		if (value instanceof String s) {
			if ("true".equalsIgnoreCase(s)) {
				return true;
			}
			if ("false".equalsIgnoreCase(s)) {
				return false;
			}
		}
		return fallback;
	}

	public static int integer(Map<String, Object> object, String key, int fallback) {
		Object value = object.get(key);
		if (value instanceof Number n) {
			return n.intValue();
		}
		if (value instanceof String s) {
			try {
				return Integer.parseInt(s.trim());
			} catch (NumberFormatException ignored) {
				return fallback;
			}
		}
		return fallback;
	}

	@SuppressWarnings("unchecked")
	public static Map<String, Object> object(Map<String, Object> object, String key) {
		Object value = object.get(key);
		return value instanceof Map ? (Map<String, Object>) value : new LinkedHashMap<>();
	}

	@SuppressWarnings("unchecked")
	public static List<Object> array(Map<String, Object> object, String key) {
		Object value = object.get(key);
		return value instanceof List ? (List<Object>) value : new ArrayList<>();
	}

	public static List<String> stringList(Map<String, Object> object, String key) {
		List<String> result = new ArrayList<>();
		for (Object value : array(object, key)) {
			if (value != null) {
				result.add(String.valueOf(value));
			}
		}
		return result;
	}

	// ---------------------------------------------------------------- writing

	/**
	 * Render a (possibly nested) structure as pretty JSON. Maps keep insertion order, so callers that
	 * want stable output build {@link LinkedHashMap}s.
	 */
	public static String write(Object root) {
		StringBuilder out = new StringBuilder();
		emit(out, root, 0);
		out.append('\n');
		return out.toString();
	}

	private static void emit(StringBuilder out, Object value, int depth) {
		if (value == null) {
			out.append("null");
		} else if (value instanceof Map<?, ?> map) {
			if (map.isEmpty()) {
				out.append("{}");
				return;
			}
			out.append("{\n");
			int index = 0;
			for (Map.Entry<?, ?> entry : map.entrySet()) {
				indent(out, depth + 1);
				quote(out, String.valueOf(entry.getKey()));
				out.append(": ");
				emit(out, entry.getValue(), depth + 1);
				if (++index < map.size()) {
					out.append(',');
				}
				out.append('\n');
			}
			indent(out, depth);
			out.append('}');
		} else if (value instanceof List<?> list) {
			if (list.isEmpty()) {
				out.append("[]");
				return;
			}
			boolean allPrimitives = list.stream().allMatch(Json::isPrimitive);
			if (allPrimitives) {
				out.append('[');
				for (int i = 0; i < list.size(); i++) {
					if (i > 0) {
						out.append(", ");
					}
					emit(out, list.get(i), depth);
				}
				out.append(']');
				return;
			}
			out.append("[\n");
			for (int i = 0; i < list.size(); i++) {
				indent(out, depth + 1);
				emit(out, list.get(i), depth + 1);
				if (i < list.size() - 1) {
					out.append(',');
				}
				out.append('\n');
			}
			indent(out, depth);
			out.append(']');
		} else if (value instanceof Boolean || value instanceof Number) {
			out.append(value);
		} else {
			quote(out, String.valueOf(value));
		}
	}

	private static boolean isPrimitive(Object value) {
		return value == null || value instanceof String || value instanceof Number || value instanceof Boolean;
	}

	private static void indent(StringBuilder out, int depth) {
		out.append("\t".repeat(depth));
	}

	private static void quote(StringBuilder out, String text) {
		out.append('"');
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			switch (c) {
				case '"' -> out.append("\\\"");
				case '\\' -> out.append("\\\\");
				case '\n' -> out.append("\\n");
				case '\r' -> out.append("\\r");
				case '\t' -> out.append("\\t");
				case '\b' -> out.append("\\b");
				case '\f' -> out.append("\\f");
				default -> {
					if (c < 0x20) {
						out.append(String.format("\\u%04x", (int) c));
					} else {
						out.append(c);
					}
				}
			}
		}
		out.append('"');
	}

	// ---------------------------------------------------------------- parser

	private static final class Parser {
		private final String text;
		private int index;

		Parser(String text) {
			this.text = text;
		}

		int position() {
			return this.index;
		}

		boolean atEnd() {
			return this.index >= this.text.length();
		}

		void skipWhitespace() {
			while (this.index < this.text.length() && Character.isWhitespace(this.text.charAt(this.index))) {
				this.index++;
			}
		}

		Object readValue() {
			skipWhitespace();
			if (atEnd()) {
				throw new JsonException("Unexpected end of input");
			}
			char c = this.text.charAt(this.index);
			return switch (c) {
				case '{' -> readObject();
				case '[' -> readArray();
				case '"' -> readString();
				case 't', 'f' -> readBoolean();
				case 'n' -> readNull();
				default -> readNumber();
			};
		}

		private Map<String, Object> readObject() {
			Map<String, Object> map = new LinkedHashMap<>();
			this.index++;
			skipWhitespace();
			if (peek() == '}') {
				this.index++;
				return map;
			}
			while (true) {
				skipWhitespace();
				if (peek() != '"') {
					throw new JsonException("Expected a key at position " + this.index);
				}
				String key = readString();
				skipWhitespace();
				if (peek() != ':') {
					throw new JsonException("Expected ':' after key \"" + key + "\"");
				}
				this.index++;
				map.put(key, readValue());
				skipWhitespace();
				char next = peek();
				if (next == ',') {
					this.index++;
				} else if (next == '}') {
					this.index++;
					return map;
				} else {
					throw new JsonException("Expected ',' or '}' at position " + this.index);
				}
			}
		}

		private List<Object> readArray() {
			List<Object> list = new ArrayList<>();
			this.index++;
			skipWhitespace();
			if (peek() == ']') {
				this.index++;
				return list;
			}
			while (true) {
				list.add(readValue());
				skipWhitespace();
				char next = peek();
				if (next == ',') {
					this.index++;
				} else if (next == ']') {
					this.index++;
					return list;
				} else {
					throw new JsonException("Expected ',' or ']' at position " + this.index);
				}
			}
		}

		private String readString() {
			this.index++;
			StringBuilder out = new StringBuilder();
			while (true) {
				if (atEnd()) {
					throw new JsonException("Unterminated string");
				}
				char c = this.text.charAt(this.index++);
				if (c == '"') {
					return out.toString();
				}
				if (c != '\\') {
					out.append(c);
					continue;
				}
				if (atEnd()) {
					throw new JsonException("Unterminated escape");
				}
				char escape = this.text.charAt(this.index++);
				switch (escape) {
					case '"' -> out.append('"');
					case '\\' -> out.append('\\');
					case '/' -> out.append('/');
					case 'b' -> out.append('\b');
					case 'f' -> out.append('\f');
					case 'n' -> out.append('\n');
					case 'r' -> out.append('\r');
					case 't' -> out.append('\t');
					case 'u' -> {
						if (this.index + 4 > this.text.length()) {
							throw new JsonException("Bad unicode escape");
						}
						out.append((char) Integer.parseInt(this.text.substring(this.index, this.index + 4), 16));
						this.index += 4;
					}
					default -> throw new JsonException("Illegal escape '\\" + escape + "'");
				}
			}
		}

		private Object readNumber() {
			int start = this.index;
			while (!atEnd() && "+-0123456789.eE".indexOf(this.text.charAt(this.index)) >= 0) {
				this.index++;
			}
			String token = this.text.substring(start, this.index);
			if (token.isEmpty()) {
				throw new JsonException("Unexpected character '" + this.text.charAt(start) + "' at position " + start);
			}
			try {
				if (token.contains(".") || token.contains("e") || token.contains("E")) {
					return Double.parseDouble(token);
				}
				return Long.parseLong(token);
			} catch (NumberFormatException e) {
				throw new JsonException("Malformed number \"" + token + "\"");
			}
		}

		private Object readBoolean() {
			if (this.text.startsWith("true", this.index)) {
				this.index += 4;
				return Boolean.TRUE;
			}
			if (this.text.startsWith("false", this.index)) {
				this.index += 5;
				return Boolean.FALSE;
			}
			throw new JsonException("Invalid literal at position " + this.index);
		}

		private Object readNull() {
			if (this.text.startsWith("null", this.index)) {
				this.index += 4;
				return null;
			}
			throw new JsonException("Invalid literal at position " + this.index);
		}

		private char peek() {
			return atEnd() ? '\0' : this.text.charAt(this.index);
		}
	}
}
