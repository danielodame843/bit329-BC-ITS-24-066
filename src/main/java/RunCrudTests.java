import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * End-to-end checks for the US-03 CRUD API (service layer) against a live database.
 *
 * Usage:
 *   1. Start MySQL (XAMPP) and apply database/01_schema.sql + database/02_seed.sql
 *   2. run-tests.bat   (or: java -cp "out;lib\mysql-connector-j.jar" RunCrudTests)
 *
 * The DB tests create records with a unique SKU prefix (TEST-<timestamp>) and delete
 * them at the end, so the run is safe to repeat. The JSON-layer checks need no DB.
 */
public final class RunCrudTests {

    private static final long RUN_ID = System.currentTimeMillis();
    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) throws Exception {
        System.out.println("== US-03 CRUD tests ==");

        // -- JSON layer (no database needed) --
        Map<String, Object> parsed = JsonUtil.parseObject(
            "{\"sku\":\"A-1\",\"quantity\":3,\"unitPrice\":12.5,\"ok\":true,\"note\":null}");
        check("A-1".equals(parsed.get("sku")), "JSON: string field parsed");
        check(parsed.get("quantity") instanceof Number n && n.longValue() == 3, "JSON: integer parsed");
        check(new BigDecimal("12.5").compareTo(new BigDecimal(parsed.get("unitPrice").toString())) == 0,
            "JSON: decimal parsed");
        check(Boolean.TRUE.equals(parsed.get("ok")), "JSON: boolean parsed");
        expect400(() -> JsonUtil.parseObject("{\"sku\":"), "JSON: malformed input rejected");
        expect400(() -> JsonUtil.parseObject("{\"a\":1}x"), "JSON: trailing characters rejected");

        DatabaseConfig db = DatabaseConfig.loadDefault();
        RecordService service = new RecordService(db);
        String skuA = "TEST-" + RUN_ID + "-A";
        String skuB = "TEST-" + RUN_ID + "-B";

        // -- CREATE --
        Record created = service.create(withUser(baseBody(skuA, "Test Item A", "QA"), 1));
        check(created.getId() > 0 && skuA.equals(created.getSku()) && "ACTIVE".equals(created.getStatus()),
            "CREATE: valid record persisted with default status ACTIVE");

        expectStatus(409, () -> service.create(withUser(baseBody(skuA, "duplicate", "QA"), 1)),
            "CREATE: duplicate SKU -> 409");
        expectStatus(422, () -> service.create(withQty(baseBody(skuB, "x", "QA"), -1)),
            "CREATE: negative quantity -> 422");
        expectStatus(422,
            () -> service.create(withPrice(baseBody(skuB, "x", "QA"), BigDecimal.valueOf(-0.01))),
            "CREATE: negative price -> 422");
        expectStatus(422, () -> service.create(without(baseBody(skuB, "x", "QA"), "title")),
            "CREATE: missing title -> 422");
        expectStatus(422, () -> service.create(withUser(baseBody(skuB, "x", "QA"), 99999)),
            "CREATE: unknown user -> 422");

        // -- READ --
        Record fetched = service.get(created.getId());
        check(skuA.equals(fetched.getSku()) && fetched.getQuantity() == 0,
            "READ: get by id returns the record");
        expectStatus(404, () -> service.get(999999L), "READ: unknown id -> 404");

        PagedRecords page = service.list("QA", null, 1, 1);
        check(page.size() == 1 && page.total() >= 1
                && "QA".equals(page.items().get(0).getCategory()),
            "READ: list with category filter + pagination");

        // -- UPDATE --
        Map<String, Object> updateBody = baseBody(skuA, "Test Item A v2", "QA");
        updateBody.put("status", "INACTIVE");
        updateBody.put("quantity", 7);
        Record updated = service.update(created.getId(), updateBody);
        check("INACTIVE".equals(updated.getStatus()) && updated.getQuantity() == 7,
            "UPDATE: fields replaced");

        Record recordB = service.create(withUser(baseBody(skuB, "Test Item B", "QA"), 2));
        expectStatus(409, () -> service.update(created.getId(), withSku(updateBody, skuB)),
            "UPDATE: SKU clash -> 409");
        expectStatus(404, () -> service.update(999999L, updateBody), "UPDATE: unknown id -> 404");

        // -- AUDIT LOG --
        try (Connection conn = db.open()) {
            List<String> actions = new RecordDao(conn).auditActionsFor(recordB.getId());
            check(actions.contains("CREATE"), "AUDIT: CREATE row recorded");
            service.update(recordB.getId(), withStatus(updateBody, "ACTIVE"));
            actions = new RecordDao(conn).auditActionsFor(recordB.getId());
            check(actions.contains("UPDATE"), "AUDIT: UPDATE row recorded");
        }

        // -- DELETE --
        service.delete(created.getId());
        expectStatus(404, () -> service.get(created.getId()), "DELETE: record gone -> 404");
        service.delete(recordB.getId());
        expectStatus(404, () -> service.delete(created.getId()), "DELETE: unknown id -> 404");

        System.out.println("== " + passed + " passed, " + failed + " failed ==");
        if (failed > 0) System.exit(1);
    }

    // ------------------------------------------------------------------ helpers

    private static Map<String, Object> baseBody(String sku, String title, String category) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("sku", sku);
        m.put("title", title);
        m.put("category", category);
        m.put("quantity", 0);
        m.put("unitPrice", BigDecimal.ZERO);
        return m;
    }

    private static Map<String, Object> withUser(Map<String, Object> m, int userId) {
        m.put("createdBy", userId);
        return m;
    }

    private static Map<String, Object> withQty(Map<String, Object> m, int quantity) {
        m.put("quantity", quantity);
        return m;
    }

    private static Map<String, Object> withPrice(Map<String, Object> m, BigDecimal price) {
        m.put("unitPrice", price);
        return m;
    }

    private static Map<String, Object> withSku(Map<String, Object> m, String sku) {
        m.put("sku", sku);
        return m;
    }

    private static Map<String, Object> withStatus(Map<String, Object> m, String status) {
        m.put("status", status);
        return m;
    }

    private static Map<String, Object> without(Map<String, Object> m, String key) {
        m.remove(key);
        return m;
    }

    private static void expectStatus(int expected, Runnable action, String label) {
        try {
            action.run();
            fail(label + " (expected " + expected + ", no exception thrown)");
        } catch (CrudApiException e) {
            check(e.getStatusCode() == expected, label + " [got " + e.getStatusCode() + "]");
        }
    }

    private static void expect400(Runnable action, String label) {
        expectStatus(400, action, label);
    }

    private static void check(boolean ok, String label) {
        if (ok) {
            passed++;
            System.out.println("  PASS  " + label);
        } else {
            fail(label);
        }
    }

    private static void fail(String label) {
        failed++;
        System.out.println("  FAIL  " + label);
    }
}
