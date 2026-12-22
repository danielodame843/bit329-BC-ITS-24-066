import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Zero-dependency HTTP entry point for the US-03 CRUD API.
 *
 * Runs on the JDK's built-in HTTP server: no framework, no build system.
 *
 * Endpoints:
 *   POST   /api/records      create
 *   GET    /api/records      list (?category=&status=&page=&size=)
 *   GET    /api/records/{id} read
 *   PUT    /api/records/{id} replace mutable fields
 *   DELETE /api/records/{id} delete
 */
public final class CrudApiServer {

    public static final String API_ROOT = "/api/records";

    private final RecordService service;
    private HttpServer server;

    public CrudApiServer(RecordService service) {
        this.service = service;
    }

    public void start(int port) throws IOException {
        server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext(API_ROOT, this::handle);
        server.start();
        System.out.println("[US-03] CRUD API listening on http://localhost:" + port + API_ROOT);
    }

    public void stop() {
        if (server != null) server.stop(0);
    }

    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 8080;
        RecordService service = new RecordService(DatabaseConfig.loadDefault());
        CrudApiServer api = new CrudApiServer(service);
        Runtime.getRuntime().addShutdownHook(new Thread(api::stop, "http-shutdown"));
        api.start(port);
    }

    private void handle(HttpExchange exchange) {
        try {
            route(exchange);
        } catch (CrudApiException e) {
            try {
                write(exchange, e.getStatusCode(), JsonUtil.writeError(e.getStatusCode(), e.getMessage()));
            } catch (IOException ignored) {
            }
        } catch (IOException e) {
            // Client likely disconnected; nothing useful to send back.
        } catch (Exception e) {
            System.err.println("[US-03] Unhandled error: " + e);
            try {
                write(exchange, 500, JsonUtil.writeError(500, "Internal server error"));
            } catch (IOException ignored) {
            }
        } finally {
            exchange.close();
        }
    }

    private void route(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod().toUpperCase();
        String rest = exchange.getRequestURI().getPath().substring(API_ROOT.length());
        if (rest.equals("/")) rest = "";

        if (rest.isEmpty()) {
            switch (method) {
                case "GET" -> {
                    Map<String, String> q = parseQuery(exchange.getRequestURI().getRawQuery());
                    PagedRecords page = service.list(
                        emptyToNull(q.get("category")),
                        emptyToNull(q.get("status")),
                        intParam(q.get("page"), 1),
                        intParam(q.get("size"), 20));
                    write(exchange, 200, JsonUtil.writePage(page));
                }
                case "POST" -> {
                    Map<String, Object> body = JsonUtil.parseObject(readBody(exchange));
                    Record created = service.create(body);
                    write(exchange, 201, JsonUtil.writeRecord(created));
                }
                default -> write(exchange, 405, JsonUtil.writeError(405, method + " not allowed on " + API_ROOT));
            }
            return;
        }

        String segment = rest.replaceAll("^/+", "");
        int slash = segment.indexOf('/');
        if (slash >= 0) segment = segment.substring(0, slash);
        long id;
        try {
            id = Long.parseLong(segment);
        } catch (NumberFormatException e) {
            write(exchange, 400, JsonUtil.writeError(400, "Invalid record id: '" + segment + "'"));
            return;
        }

        switch (method) {
            case "GET" -> write(exchange, 200, JsonUtil.writeRecord(service.get(id)));
            case "PUT" -> write(exchange, 200,
                JsonUtil.writeRecord(service.update(id, JsonUtil.parseObject(readBody(exchange)))));
            case "DELETE" -> {
                service.delete(id);
                write(exchange, 204, null);
            }
            default -> write(exchange, 405,
                JsonUtil.writeError(405, method + " not allowed on " + API_ROOT + "/{id}"));
        }
    }

    // ------------------------------------------------------------------ plumbing

    private void write(HttpExchange exchange, int status, String json) throws IOException {
        if (status == 204) {
            exchange.sendResponseHeaders(204, -1);
            return;
        }
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    private String readBody(HttpExchange exchange) throws IOException {
        try (InputStream in = exchange.getRequestBody()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> params = new LinkedHashMap<>();
        if (rawQuery != null) {
            for (String pair : rawQuery.split("&")) {
                if (pair.isEmpty()) continue;
                int idx = pair.indexOf('=');
                if (idx < 0) {
                    params.put(URLDecoder.decode(pair, StandardCharsets.UTF_8), "");
                } else {
                    params.put(URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8),
                               URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8));
                }
            }
        }
        return params;
    }

    private static String emptyToNull(String s) {
        return s == null || s.isEmpty() ? null : s;
    }

    private static int intParam(String raw, int fallback) {
        if (raw == null || raw.isEmpty()) return fallback;
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            throw new CrudApiException(CrudApiException.BAD_REQUEST,
                "Query parameter must be an integer: '" + raw + "'");
        }
    }
}
