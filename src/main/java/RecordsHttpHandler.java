import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class RecordsHttpHandler implements HttpHandler {
    private static final Logger LOGGER = Logger.getLogger(RecordsHttpHandler.class.getName());

    private final AuthService authService;
    private final RecordsRepository recordsRepository;

    public RecordsHttpHandler(AuthService authService, RecordsRepository recordsRepository) {
        if (authService == null || recordsRepository == null) {
            throw new IllegalArgumentException("Authentication service and records repository are required");
        }
        this.authService = authService;
        this.recordsRepository = recordsRepository;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try {
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().set("Allow", "GET");
                sendJson(exchange, 405, errorJson("Method not allowed"));
                return;
            }
            if (!"/records".equals(exchange.getRequestURI().getPath())) {
                sendJson(exchange, 404, errorJson("Not found"));
                return;
            }

            AuthService.Session session = authService.authenticate(readBearerToken(exchange));
            long ownerId = parseOwnerId(session.getUserId());
            Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
            RecordSearchCriteria criteria = new RecordSearchCriteria(
                query.get("keyword"),
                query.get("category"),
                query.get("status"),
                parseInteger(query.get("page"), RecordSearchCriteria.DEFAULT_PAGE, "page"),
                parseInteger(query.get("pageSize"), RecordSearchCriteria.DEFAULT_PAGE_SIZE, "pageSize")
            );
            RecordSearchPage page = recordsRepository.search(ownerId, criteria);
            sendJson(exchange, 200, pageJson(page));
        } catch (AuthService.AuthException exception) {
            sendJson(exchange, exception.getStatusCode(), errorJson(exception.getMessage()));
        } catch (IllegalArgumentException exception) {
            sendJson(exchange, 400, errorJson(exception.getMessage()));
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to search records", exception);
            sendJson(exchange, 500, errorJson("Unable to search records"));
        } finally {
            exchange.close();
        }
    }

    private static String readBearerToken(HttpExchange exchange) {
        String authorization = exchange.getRequestHeaders().getFirst("Authorization");
        if (authorization == null) {
            return null;
        }
        String[] parts = authorization.trim().split("\\s+", 2);
        if (parts.length != 2 || !"Bearer".equalsIgnoreCase(parts[0]) || parts[1].isBlank()) {
            return null;
        }
        return parts[1];
    }

    private static long parseOwnerId(String userId) {
        try {
            long ownerId = Long.parseLong(userId);
            if (ownerId <= 0) {
                throw new NumberFormatException("ID must be positive");
            }
            return ownerId;
        } catch (NumberFormatException exception) {
            throw new AuthService.AuthException(403, "Authenticated user has no valid database owner ID");
        }
    }

    private static int parseInteger(String value, int defaultValue, String name) {
        if (value == null) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(name + " must be an integer");
        }
    }

    private static Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> values = new LinkedHashMap<>();
        if (rawQuery == null || rawQuery.isEmpty()) {
            return values;
        }
        for (String pair : rawQuery.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int separator = pair.indexOf('=');
            String key = decode(separator < 0 ? pair : pair.substring(0, separator));
            String value = decode(separator < 0 ? "" : pair.substring(separator + 1));
            if ("keyword".equals(key) || "category".equals(key) || "status".equals(key)
                || "page".equals(key) || "pageSize".equals(key)) {
                if (values.containsKey(key)) {
                    throw new IllegalArgumentException("Duplicate query parameter: " + key);
                }
                values.put(key, value);
            }
        }
        return values;
    }

    private static String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    private static String pageJson(RecordSearchPage page) {
        StringBuilder json = new StringBuilder("{\"records\":[");
        for (int i = 0; i < page.getRecords().size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            InventoryRecord record = page.getRecords().get(i);
            json.append('{')
                .append("\"id\":").append(record.getId()).append(',')
                .append("\"sku\":").append(quote(record.getSku())).append(',')
                .append("\"title\":").append(quote(record.getTitle())).append(',')
                .append("\"category\":").append(quote(record.getCategory())).append(',')
                .append("\"status\":").append(quote(record.getStatus())).append(',')
                .append("\"quantity\":").append(record.getQuantity()).append(',')
                .append("\"unit_price\":").append(decimal(record.getUnitPrice())).append(',')
                .append("\"created_by\":").append(record.getCreatedBy()).append(',')
                .append("\"created_at\":").append(quote(record.getCreatedAt())).append(',')
                .append("\"updated_at\":").append(quote(record.getUpdatedAt()))
                .append('}');
        }
        return json.append("],\"totalRecords\":").append(page.getTotalRecords())
            .append(",\"totalPages\":").append(page.getTotalPages())
            .append(",\"currentPage\":").append(page.getCurrentPage())
            .append(",\"pageSize\":").append(page.getPageSize())
            .append('}').toString();
    }

    private static String decimal(BigDecimal value) {
        return value == null ? "null" : value.toPlainString();
    }

    private static String errorJson(String message) {
        return "{\"error\":" + quote(message) + "}";
    }

    private static String quote(String value) {
        if (value == null) {
            return "null";
        }
        StringBuilder escaped = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char character = value.charAt(i);
            switch (character) {
                case '"': escaped.append("\\\""); break;
                case '\\': escaped.append("\\\\"); break;
                case '\b': escaped.append("\\b"); break;
                case '\f': escaped.append("\\f"); break;
                case '\n': escaped.append("\\n"); break;
                case '\r': escaped.append("\\r"); break;
                case '\t': escaped.append("\\t"); break;
                default:
                    if (character < 0x20) {
                        escaped.append(String.format("\\u%04x", (int) character));
                    } else {
                        escaped.append(character);
                    }
            }
        }
        return escaped.append('"').toString();
    }

    private static void sendJson(HttpExchange exchange, int status, String body) throws IOException {
        byte[] response = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, response.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(response);
        }
    }
}
