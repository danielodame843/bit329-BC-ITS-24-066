import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.SQLException;
import java.util.Collections;

public final class RecordsHttpHandlerTest {
    public static void main(String[] args) throws Exception {
        AuthService authService = new AuthService();
        authService.registerUser("42", "owner", "test-password", AuthService.Role.USER);
        authService.registerUser("not-a-database-id", "invalid-owner", "test-password", AuthService.Role.USER);
        String token = authService.login("owner", "test-password");
        String invalidOwnerToken = authService.login("invalid-owner", "test-password");
        FakeRecordsRepository repository = new FakeRecordsRepository();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/records", new RecordsHttpHandler(authService, repository));
        server.start();

        try {
            HttpClient client = HttpClient.newHttpClient();
            int port = server.getAddress().getPort();

            HttpResponse<String> unauthenticated = get(client, port, "/records", null);
            assertEquals(401, unauthenticated.statusCode(), "unauthenticated status");

            HttpResponse<String> invalidOwner = get(client, port, "/records", invalidOwnerToken);
            assertEquals(403, invalidOwner.statusCode(), "invalid database owner status");

            HttpResponse<String> combined = get(client, port,
                "/records?keyword=st%25uff&category=INVENTORY&status=ACTIVE&page=2&pageSize=5", token);
            assertEquals(200, combined.statusCode(), "combined search status");
            assertEquals(42L, repository.ownerId, "owner isolation");
            assertEquals("st%uff", repository.criteria.getKeyword(), "keyword decoded");
            assertEquals("INVENTORY", repository.criteria.getCategory(), "category filter");
            assertEquals("ACTIVE", repository.criteria.getStatus(), "status filter");
            assertEquals(2, repository.criteria.getPage(), "requested page");
            assertEquals(5, repository.criteria.getPageSize(), "requested page size");
            assertContains(combined.body(), "\"totalRecords\":11", "total count");
            assertContains(combined.body(), "\"totalPages\":3", "total pages");
            assertContains(combined.body(), "\"currentPage\":2", "current page");

            HttpResponse<String> invalidPage = get(client, port, "/records?page=0", token);
            assertEquals(400, invalidPage.statusCode(), "invalid page status");
            HttpResponse<String> invalidPageSize = get(client, port, "/records?pageSize=101", token);
            assertEquals(400, invalidPageSize.statusCode(), "invalid page size status");

            repository.returnNoResults = true;
            HttpResponse<String> empty = get(client, port, "/records?keyword=missing", token);
            assertEquals(200, empty.statusCode(), "empty search status");
            assertContains(empty.body(), "\"records\":[]", "empty records");
            assertContains(empty.body(), "\"totalPages\":0", "empty total pages");
            System.out.println("RecordsHttpHandlerTest passed");
        } finally {
            server.stop(0);
        }
    }

    private static HttpResponse<String> get(HttpClient client, int port, String path, String token)
            throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).GET();
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static void assertEquals(Object expected, Object actual, String label) {
        if (!expected.equals(actual)) {
            throw new AssertionError(label + ": expected " + expected + ", got " + actual);
        }
    }

    private static void assertContains(String actual, String expected, String label) {
        if (!actual.contains(expected)) {
            throw new AssertionError(label + ": expected response to contain " + expected);
        }
    }

    private static final class FakeRecordsRepository implements RecordsRepository {
        private long ownerId;
        private RecordSearchCriteria criteria;
        private boolean returnNoResults;

        @Override
        public RecordSearchPage search(long ownerId, RecordSearchCriteria criteria) throws SQLException {
            this.ownerId = ownerId;
            this.criteria = criteria;
            if (returnNoResults) {
                return new RecordSearchPage(Collections.emptyList(), 0, criteria.getPage(), criteria.getPageSize());
            }
            return new RecordSearchPage(
                Collections.singletonList(new InventoryRecord(
                    7, "SKU-7", "Test item", "INVENTORY", "ACTIVE", 3,
                    new BigDecimal("2.50"), ownerId, "2026-01-01T10:00", "2026-01-02T10:00")),
                11, criteria.getPage(), criteria.getPageSize());
        }
    }
}
