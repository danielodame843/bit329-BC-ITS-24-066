import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal JSON support for the CRUD API.
 *
 * The request/response payloads of this API are flat objects, so a small
 * hand-rolled parser/writer keeps the project dependency-free, matching the
 * style of AuthService.java.
 */
public final class JsonUtil {

    private JsonUtil() {
    }

    // ------------------------------------------------------------------ writing

    /** Serialises a single record to a JSON object. */
    public static String writeRecord(Record record) {
        StringBuilder sb = new StringBuilder(256);
        sb.append('{');
        field(sb, "id", String.valueOf(record.getId()));
        stringField(sb, "sku", record.getSku());
        stringField(sb, "title", record.getTitle());
        stringField(sb, "category", record.getCategory());
        stringField(sb, "status", record.getStatus());
        field(sb, "quantity", String.valueOf(record.getQuantity()));
        stringField(sb, "unitPrice",
            record.getUnitPrice() == null ? null : record.getUnitPrice().toPlainString());
        field(sb, "createdBy", String.valueOf(record.getCreatedBy()));
        stringField(sb, "createdAt",
            record.getCreatedAt() == null ? null : record.getCreatedAt().toString());
        stringField(sb, "updatedAt",
            record.getUpdatedAt() == null ? null : record.getUpdatedAt().toString());
        sb.append('}');
        return sb.toString();
    }

    /** Serialises a page of records. */
    public static String writePage(PagedRecords page) {
        StringBuilder sb = new StringBuilder(512);
        sb.append("{\"items\":[");
        for (int i = 0; i < page.items().size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(writeRecord(page.items().get(i)));
        }
        sb.append("],\"page\":").append(page.page());
        sb.append(",\"size\":").append(page.size());
        sb.append(",\"total\":").append(page.total());
        sb.append('}');
        return sb.toString();
    }

    /** Serialises an error response. */
    public static String writeError(int status, String message) {
        return "{\"status\":" + status + ",\"error\":\"" + escape(message) + "\"}";
    }

    private static void field(StringBuilder sb, String name, String rawValue) {
        if (sb.charAt(sb.length() - 1) != '{') sb.append(',');
        sb.append('"').append(escape(name)).append("\":").append(rawValue == null ? "null" : rawValue);
    }

    private static void stringField(StringBuilder sb, String name, String value) {
        field(sb, name, value == null ? "null" : "\"" + escape(value) + "\"");
    }

    /** Escapes a string for safe embedding in a JSON value. */
    public static String escape(String value) {
        StringBuilder sb = new StringBuilder(value.length() + 8);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ reading

    /**
     * Parses a JSON object from a request body.
     *
     * @throws CrudApiException 400 when the input is not a well-formed JSON object.
     */
    public static Map<String, Object> parseObject(String json) {
        if (json == null || json.isBlank()) {
            throw new CrudApiException(CrudApiException.BAD_REQUEST, "Request body must be a JSON object");
        }
        try {
            Parser parser = new Parser(json);
            Map<String, Object> result = parser.parseObject();
            parser.skipWhitespace();
            if (parser.pos < json.length()) {
                throw new CrudApiException(CrudApiException.BAD_REQUEST,
                    "Trailing characters after JSON object");
            }
            return result;
        } catch (CrudApiException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new CrudApiException(CrudApiException.BAD_REQUEST, "Malformed JSON: " + e.getMessage());
        }
    }

    /** Tiny recursive-descent JSON parser. Numbers come back as Long or BigDecimal. */
    private static final class Parser {
        private final String text;
        private int pos;

        Parser(String text) {
            this.text = text;
        }

        Map<String, Object> parseObject() {
            expect('{');
            Map<String, Object> map = new LinkedHashMap<>();
            skipWhitespace();
            if (peek() == '}') {
                pos++;
                return map;
            }
            while (true) {
                skipWhitespace();
                String key = parseString();
                skipWhitespace();
                expect(':');
                skipWhitespace();
                map.put(key, parseValue());
                skipWhitespace();
                char c = peek();
                if (c == ',') {
                    pos++;
                    continue;
                }
                if (c == '}') {
                    pos++;
                    return map;
                }
                throw new RuntimeException("Expected ',' or '}' at position " + pos);
            }
        }

        private Object parseValue() {
            char c = peek();
            switch (c) {
                case '{':
                    return parseObject();
                case '[':
                    return parseArray();
                case '"':
                    return parseString();
                case 't':
                    expectWord("true");
                    return Boolean.TRUE;
                case 'f':
                    expectWord("false");
                    return Boolean.FALSE;
                case 'n':
                    expectWord("null");
                    return null;
                default:
                    return parseNumber();
            }
        }

        private List<Object> parseArray() {
            expect('[');
            List<Object> list = new ArrayList<>();
            skipWhitespace();
            if (peek() == ']') {
                pos++;
                return list;
            }
            while (true) {
                skipWhitespace();
                list.add(parseValue());
                skipWhitespace();
                char c = peek();
                if (c == ',') {
                    pos++;
                    continue;
                }
                if (c == ']') {
                    pos++;
                    return list;
                }
                throw new RuntimeException("Expected ',' or ']' at position " + pos);
            }
        }

        private String parseString() {
            expect('"');
            StringBuilder sb = new StringBuilder();
            while (true) {
                char c = text.charAt(pos++);
                switch (c) {
                    case '"':
                        return sb.toString();
                    case '\\':
                        char esc = text.charAt(pos++);
                        switch (esc) {
                            case '"' -> sb.append('"');
                            case '\\' -> sb.append('\\');
                            case '/' -> sb.append('/');
                            case 'n' -> sb.append('\n');
                            case 't' -> sb.append('\t');
                            case 'r' -> sb.append('\r');
                            case 'b' -> sb.append('\b');
                            case 'f' -> sb.append('\f');
                            case 'u' -> {
                                sb.append((char) Integer.parseInt(text.substring(pos, pos + 4), 16));
                                pos += 4;
                            }
                            default -> throw new RuntimeException("Invalid escape sequence at position " + pos);
                        }
                        break;
                    default:
                        sb.append(c);
                }
            }
        }

        private Number parseNumber() {
            int start = pos;
            while (pos < text.length() && isNumberChar(text.charAt(pos))) {
                pos++;
            }
            String token = text.substring(start, pos);
            if (token.isEmpty()) {
                throw new RuntimeException("Unexpected character at position " + start);
            }
            try {
                if (token.contains(".") || token.contains("e") || token.contains("E")) {
                    return new BigDecimal(token);
                }
                return Long.parseLong(token);
            } catch (NumberFormatException e) {
                throw new RuntimeException("Invalid number '" + token + "'");
            }
        }

        private static boolean isNumberChar(char c) {
            return c == '-' || c == '.' || c == 'e' || c == 'E' || (c >= '0' && c <= '9');
        }

        private char peek() {
            if (pos >= text.length()) {
                throw new RuntimeException("Unexpected end of JSON");
            }
            return text.charAt(pos);
        }

        private void skipWhitespace() {
            while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) {
                pos++;
            }
        }

        private void expect(char c) {
            if (pos >= text.length() || text.charAt(pos) != c) {
                throw new RuntimeException("Expected '" + c + "' at position " + pos);
            }
            pos++;
        }

        private void expectWord(String word) {
            if (!text.startsWith(word, pos)) {
                throw new RuntimeException("Invalid literal at position " + pos);
            }
            pos += word.length();
        }
    }
}
