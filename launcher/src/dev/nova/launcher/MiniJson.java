package dev.nova.launcher;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tiny dependency-free JSON reader/writer for the launcher (Modrinth responses, Fabric Meta,
 * launcher_profiles.json and the local mod manifest). Objects become LinkedHashMap, arrays
 * ArrayList, numbers Long or Double, plus String / Boolean / null.
 */
public final class MiniJson {
	private final String s;
	private int i;

	private MiniJson(String s) {
		this.s = s;
		this.i = 0;
	}

	private MiniJson(String s, int start) {
		this.s = s;
		this.i = start;
	}

	public static Object parse(String text) {
		if (text == null) {
			throw new IllegalArgumentException("empty JSON");
		}
		int start = 0;
		if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
			start = 1;
		}
		MiniJson p = new MiniJson(text, start);
		p.ws();
		Object v = p.value();
		p.ws();
		if (p.i != p.s.length()) {
			throw new IllegalArgumentException("trailing JSON data at " + p.i);
		}
		return v;
	}

	@SuppressWarnings("unchecked")
	public static Map<String, Object> parseObject(String text) {
		Object o = parse(text);
		if (o instanceof Map<?, ?> m) {
			return (Map<String, Object>) m;
		}
		throw new IllegalArgumentException("JSON object expected");
	}

	@SuppressWarnings("unchecked")
	public static Map<String, Object> obj(Object o) {
		return o instanceof Map<?, ?> ? (Map<String, Object>) o : null;
	}

	@SuppressWarnings("unchecked")
	public static List<Object> arr(Object o) {
		return o instanceof List<?> ? (List<Object>) o : null;
	}

	public static String str(Map<String, Object> o, String key, String def) {
		if (o == null) {
			return def;
		}
		Object v = o.get(key);
		return v instanceof String str ? str : (v instanceof Number || v instanceof Boolean ? String.valueOf(v) : def);
	}

	public static boolean bool(Map<String, Object> o, String key, boolean def) {
		if (o == null) {
			return def;
		}
		Object v = o.get(key);
		return v instanceof Boolean b ? b : def;
	}

	private static IllegalArgumentException err(String msg, int pos) {
		return new IllegalArgumentException(msg + " at " + pos);
	}

	private void ws() {
		while (i < s.length()) {
			char c = s.charAt(i);
			if (c == ' ' || c == '\t' || c == '\r' || c == '\n') {
				i++;
			} else {
				break;
			}
		}
	}

	private Object value() {
		if (i >= s.length()) {
			throw err("unexpected end", i);
		}
		char c = s.charAt(i);
		switch (c) {
			case '{':
				return object();
			case '[':
				return array();
			case '"':
				return string();
			case 't':
				return literal("true", Boolean.TRUE);
			case 'f':
				return literal("false", Boolean.FALSE);
			case 'n':
				return literal("null", null);
			default:
				if (c == '-' || (c >= '0' && c <= '9')) {
					return number();
				}
				throw err("unexpected character '" + c + "'", i);
		}
	}

	private Object literal(String word, Object val) {
		if (s.startsWith(word, i)) {
			i += word.length();
			return val;
		}
		throw err("bad literal", i);
	}

	private Map<String, Object> object() {
		Map<String, Object> out = new LinkedHashMap<>();
		i++; // {
		ws();
		if (i < s.length() && s.charAt(i) == '}') {
			i++;
			return out;
		}
		while (true) {
			ws();
			if (i >= s.length() || s.charAt(i) != '"') {
				throw err("object key expected", i);
			}
			String key = string();
			ws();
			if (i >= s.length() || s.charAt(i) != ':') {
				throw err("':' expected", i);
			}
			i++;
			ws();
			out.put(key, value());
			ws();
			if (i >= s.length()) {
				throw err("unterminated object", i);
			}
			char c = s.charAt(i++);
			if (c == '}') {
				return out;
			}
			if (c != ',') {
				throw err("',' or '}' expected", i - 1);
			}
		}
	}

	private List<Object> array() {
		List<Object> out = new ArrayList<>();
		i++; // [
		ws();
		if (i < s.length() && s.charAt(i) == ']') {
			i++;
			return out;
		}
		while (true) {
			ws();
			out.add(value());
			ws();
			if (i >= s.length()) {
				throw err("unterminated array", i);
			}
			char c = s.charAt(i++);
			if (c == ']') {
				return out;
			}
			if (c != ',') {
				throw err("',' or ']' expected", i - 1);
			}
		}
	}

	private String string() {
		StringBuilder sb = new StringBuilder();
		i++; // opening quote
		while (i < s.length()) {
			char c = s.charAt(i++);
			if (c == '"') {
				return sb.toString();
			}
			if (c == '\\') {
				if (i >= s.length()) {
					throw err("bad escape", i);
				}
				char e = s.charAt(i++);
				switch (e) {
					case '"' -> sb.append('"');
					case '\\' -> sb.append('\\');
					case '/' -> sb.append('/');
					case 'b' -> sb.append('\b');
					case 'f' -> sb.append('\f');
					case 'n' -> sb.append('\n');
					case 'r' -> sb.append('\r');
					case 't' -> sb.append('\t');
					case 'u' -> {
						if (i + 4 > s.length()) {
							throw err("bad unicode escape", i);
						}
						try {
							sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
						} catch (NumberFormatException ex) {
							throw err("bad unicode escape", i);
						}
						i += 4;
					}
					default -> throw err("bad escape \\" + e, i - 1);
				}
			} else {
				sb.append(c);
			}
		}
		throw err("unterminated string", i);
	}

	private Object number() {
		int start = i;
		if (i < s.length() && s.charAt(i) == '-') {
			i++;
		}
		while (i < s.length() && Character.isDigit(s.charAt(i))) {
			i++;
		}
		boolean dbl = false;
		if (i < s.length() && s.charAt(i) == '.') {
			dbl = true;
			i++;
			while (i < s.length() && Character.isDigit(s.charAt(i))) {
				i++;
			}
		}
		if (i < s.length() && (s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
			dbl = true;
			i++;
			if (i < s.length() && (s.charAt(i) == '+' || s.charAt(i) == '-')) {
				i++;
			}
			while (i < s.length() && Character.isDigit(s.charAt(i))) {
				i++;
			}
		}
		String num = s.substring(start, i);
		try {
			if (dbl) {
				return Double.parseDouble(num);
			}
			return Long.parseLong(num);
		} catch (NumberFormatException e) {
			return Double.parseDouble(num);
		}
	}

	// ------------------------------------------------------------------ writer

	public static String quote(String v) {
		if (v == null) {
			return "null";
		}
		StringBuilder sb = new StringBuilder(v.length() + 2);
		sb.append('"');
		for (int k = 0; k < v.length(); k++) {
			char c = v.charAt(k);
			switch (c) {
				case '"' -> sb.append("\\\"");
				case '\\' -> sb.append("\\\\");
				case '\b' -> sb.append("\\b");
				case '\f' -> sb.append("\\f");
				case '\n' -> sb.append("\\n");
				case '\r' -> sb.append("\\r");
				case '\t' -> sb.append("\\t");
				default -> {
					if (c < 0x20) {
						sb.append(String.format("\\u%04x", (int) c));
					} else {
						sb.append(c);
					}
				}
			}
		}
		sb.append('"');
		return sb.toString();
	}

	public static String stringify(Object v, int indent) {
		StringBuilder sb = new StringBuilder();
		write(sb, v, indent, 0);
		return sb.toString();
	}

	private static void write(StringBuilder sb, Object v, int indent, int depth) {
		if (v == null) {
			sb.append("null");
		} else if (v instanceof String str) {
			sb.append(quote(str));
		} else if (v instanceof Boolean || v instanceof Number) {
			sb.append(v);
		} else if (v instanceof Map<?, ?> m) {
			if (m.isEmpty()) {
				sb.append("{}");
				return;
			}
			sb.append('{');
			boolean first = true;
			for (Map.Entry<?, ?> e : m.entrySet()) {
				if (!first) {
					sb.append(',');
				}
				first = false;
				nl(sb, indent, depth + 1);
				sb.append(quote(String.valueOf(e.getKey()))).append(indent > 0 ? " : " : ":");
				write(sb, e.getValue(), indent, depth + 1);
			}
			nl(sb, indent, depth);
			sb.append('}');
		} else if (v instanceof List<?> l) {
			if (l.isEmpty()) {
				sb.append("[]");
				return;
			}
			sb.append('[');
			boolean first = true;
			for (Object e : l) {
				if (!first) {
					sb.append(indent > 0 ? ", " : ",");
				}
				first = false;
				write(sb, e, indent, depth + 1);
			}
			sb.append(']');
		} else {
			sb.append(quote(String.valueOf(v)));
		}
	}

	private static void nl(StringBuilder sb, int indent, int depth) {
		if (indent > 0) {
			sb.append('\n');
			for (int k = 0; k < indent * depth; k++) {
				sb.append(' ');
			}
		}
	}
}
