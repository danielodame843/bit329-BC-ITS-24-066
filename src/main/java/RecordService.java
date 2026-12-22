import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Business layer for the US-03 CRUD API.
 *
 * Validates request data, enforces the same rules as the database constraints
 * in database/01_schema.sql, and translates failures into
 * {@link CrudApiException}s carrying the HTTP status the API should return.
 */
public final class RecordService {

    static final String DEFAULT_STATUS = "ACTIVE";
    static final int DEFAULT_PAGE_SIZE = 20;
    static final int MAX_PAGE_SIZE = 100;
    private static final BigDecimal MAX_PRICE = new BigDecimal("99999999.99"); // DECIMAL(10,2)

    private final DatabaseConfig db;

    public RecordService(DatabaseConfig db) {
        this.db = Objects.requireNonNull(db, "db");
    }

    /** POST /api/records */
    public Record create(Map<String, Object> body) {
        Fields f = extractFields(body, false);
        requireUser(f.createdBy);
        try (Connection conn = db.open(); RecordDao dao = new RecordDao(conn)) {
            dao.begin();
            try {
                Record created = dao.create(
                    f.sku, f.title, f.category, f.status, f.quantity, f.unitPrice, f.createdBy);
                dao.commit();
                return created;
            } catch (SQLIntegrityConstraintViolationException e) {
                dao.rollback();
                throw duplicateOrConstraint(e);
            } catch (CrudApiException e) {
                dao.rollback();
                throw e;
            } catch (SQLException e) {
                dao.rollback();
                throw new CrudApiException(CrudApiException.INTERNAL, "Database error: " + e.getMessage());
            }
        } catch (SQLException e) {
            throw new CrudApiException(CrudApiException.INTERNAL, "Could not reach database: " + e.getMessage());
        }
    }

    /** GET /api/records/{id} */
    public Record get(long id) {
        try (Connection conn = db.open(); RecordDao dao = new RecordDao(conn)) {
            Record record = dao.findById(id);
            if (record == null) {
                throw new CrudApiException(CrudApiException.NOT_FOUND, "Record " + id + " not found");
            }
            return record;
        } catch (CrudApiException e) {
            throw e;
        } catch (SQLException e) {
            throw new CrudApiException(CrudApiException.INTERNAL, "Could not reach database: " + e.getMessage());
        }
    }

    /** GET /api/records?category=&status=&page=&size= */
    public PagedRecords list(String category, String status, int page, int size) {
        int normalizedPage = Math.max(page, 1);
        int normalizedSize = size <= 0 ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
        int offset = (normalizedPage - 1) * normalizedSize;
        try (Connection conn = db.open(); RecordDao dao = new RecordDao(conn)) {
            List<Record> items = dao.list(category, status, normalizedSize, offset);
            long total = dao.count(category, status);
            return new PagedRecords(items, normalizedPage, normalizedSize, total);
        } catch (SQLException e) {
            throw new CrudApiException(CrudApiException.INTERNAL, "Could not reach database: " + e.getMessage());
        }
    }

    /**
     * PUT /api/records/{id} — replaces every mutable field.
     * created_by is immutable: the body may carry it for symmetry, but it is never changed.
     */
    public Record update(long id, Map<String, Object> body) {
        Fields f = extractFields(body, true);
        try (Connection conn = db.open(); RecordDao dao = new RecordDao(conn)) {
            dao.begin();
            try {
                int updated = dao.update(id, f.sku, f.title, f.category, f.status, f.quantity, f.unitPrice);
                if (updated == 0) {
                    dao.rollback();
                    throw new CrudApiException(CrudApiException.NOT_FOUND, "Record " + id + " not found");
                }
                dao.audit(id, optionalInt(body, "updatedBy", 0), "UPDATE", "Updated record " + f.sku);
                dao.commit();
                return dao.findById(id);
            } catch (SQLIntegrityConstraintViolationException e) {
                dao.rollback();
                throw duplicateOrConstraint(e);
            } catch (CrudApiException e) {
                dao.rollback();
                throw e;
            } catch (SQLException e) {
                dao.rollback();
                throw new CrudApiException(CrudApiException.INTERNAL, "Database error: " + e.getMessage());
            }
        } catch (SQLException e) {
            throw new CrudApiException(CrudApiException.INTERNAL, "Could not reach database: " + e.getMessage());
        }
    }

    /**
     * DELETE /api/records/{id}
     *
     * Note: per the US-02 schema, record_audit_log rows cascade-delete with their record
     * (fk_audit_record ON DELETE CASCADE), so a DELETE audit row cannot outlive the record.
     */
    public void delete(long id) {
        try (Connection conn = db.open(); RecordDao dao = new RecordDao(conn)) {
            dao.begin();
            int deleted;
            try {
                deleted = dao.delete(id);
            } catch (SQLException e) {
                dao.rollback();
                throw new CrudApiException(CrudApiException.INTERNAL, "Database error: " + e.getMessage());
            }
            if (deleted == 0) {
                dao.rollback();
                throw new CrudApiException(CrudApiException.NOT_FOUND, "Record " + id + " not found");
            }
            dao.commit();
        } catch (SQLException e) {
            throw new CrudApiException(CrudApiException.INTERNAL, "Could not reach database: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ field extraction

    private record Fields(String sku, String title, String category, String status,
                          int quantity, BigDecimal unitPrice, int createdBy) {
    }

    private Fields extractFields(Map<String, Object> body, boolean forUpdate) {
        String sku = requireText(body, "sku", 64);
        String title = requireText(body, "title", 160);
        String category = requireText(body, "category", 80);
        String status = optionalText(body, "status", 32, DEFAULT_STATUS);
        int quantity = optionalInt(body, "quantity", 0);
        BigDecimal unitPrice = optionalDecimal(body, "unitPrice", BigDecimal.ZERO);
        int createdBy = forUpdate ? 0 : requireInt(body, "createdBy");

        if (quantity < 0) throw badRequest("quantity must be >= 0");
        if (unitPrice.signum() < 0) throw badRequest("unitPrice must be >= 0");
        if (unitPrice.compareTo(MAX_PRICE) > 0) throw badRequest("unitPrice exceeds column range 99999999.99");
        return new Fields(sku, title, category, status, quantity, unitPrice, createdBy);
    }

    private void requireUser(int userId) {
        if (userId <= 0) throw badRequest("createdBy must be a positive user id");
        try (Connection conn = db.open(); RecordDao dao = new RecordDao(conn)) {
            if (!dao.userExists(userId)) {
                throw new CrudApiException(CrudApiException.UNPROCESSABLE,
                    "createdBy does not reference an existing user: " + userId);
            }
        } catch (CrudApiException e) {
            throw e;
        } catch (SQLException e) {
            throw new CrudApiException(CrudApiException.INTERNAL, "Could not reach database: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ helpers

    private static String requireText(Map<String, Object> body, String key, int maxLength) {
        Object value = body.get(key);
        if (!(value instanceof String s) || s.isBlank()) {
            throw new CrudApiException(CrudApiException.UNPROCESSABLE, key + " is required");
        }
        String trimmed = s.trim();
        if (trimmed.length() > maxLength) {
            throw new CrudApiException(CrudApiException.UNPROCESSABLE, key + " exceeds " + maxLength + " characters");
        }
        return trimmed;
    }

    private static String optionalText(Map<String, Object> body, String key, int maxLength, String defaultValue) {
        Object value = body.get(key);
        if (value == null) return defaultValue;
        if (!(value instanceof String s) || s.isBlank()) {
            throw new CrudApiException(CrudApiException.UNPROCESSABLE, key + " must be a non-empty string");
        }
        String trimmed = s.trim();
        if (trimmed.length() > maxLength) {
            throw new CrudApiException(CrudApiException.UNPROCESSABLE, key + " exceeds " + maxLength + " characters");
        }
        return trimmed;
    }

    private static int requireInt(Map<String, Object> body, String key) {
        Object value = body.get(key);
        if (value == null) {
            throw new CrudApiException(CrudApiException.UNPROCESSABLE, key + " is required");
        }
        return asInt(value, key + " must be an integer");
    }

    private static int optionalInt(Map<String, Object> body, String key, int defaultValue) {
        Object value = body.get(key);
        if (value == null) return defaultValue;
        return asInt(value, key + " must be an integer");
    }

    private static int asInt(Object value, String message) {
        if (value instanceof Integer i) {
            return i;
        }
        if (value instanceof Long l) {
            try {
                return Math.toIntExact(l);
            } catch (ArithmeticException e) {
                throw new CrudApiException(CrudApiException.UNPROCESSABLE, message);
            }
        }
        if (value instanceof BigDecimal d) {
            try {
                return d.intValueExact();
            } catch (ArithmeticException e) {
                throw new CrudApiException(CrudApiException.UNPROCESSABLE, message);
            }
        }
        if (value instanceof Number n) {
            long asLong = n.longValue();
            if (n.doubleValue() == (double) asLong
                    && asLong >= Integer.MIN_VALUE && asLong <= Integer.MAX_VALUE) {
                return (int) asLong;
            }
        }
        throw new CrudApiException(CrudApiException.UNPROCESSABLE, message);
    }

    private static BigDecimal optionalDecimal(Map<String, Object> body, String key, BigDecimal defaultValue) {
        Object value = body.get(key);
        if (value == null) return defaultValue;
        if (value instanceof BigDecimal d) return d;
        if (value instanceof Number n) return new BigDecimal(n.toString());
        throw new CrudApiException(CrudApiException.UNPROCESSABLE, key + " must be a number");
    }

    private static CrudApiException badRequest(String message) {
        return new CrudApiException(CrudApiException.UNPROCESSABLE, message);
    }

    private static CrudApiException duplicateOrConstraint(SQLIntegrityConstraintViolationException e) {
        String msg = e.getMessage() == null ? "" : e.getMessage();
        if (msg.contains("Duplicate")) {
            return new CrudApiException(CrudApiException.CONFLICT, "A record with this SKU already exists");
        }
        return new CrudApiException(CrudApiException.UNPROCESSABLE, "Database constraint violated: " + msg);
    }
}
