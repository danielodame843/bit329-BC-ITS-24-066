import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

/**
 * JDBC access to the `records` and `record_audit_log` tables.
 *
 * One DAO instance wraps one connection. Mutations must be wrapped in
 * begin()/commit()/rollback() by the service layer so that a write and its
 * audit row land in the same transaction.
 */
public final class RecordDao implements AutoCloseable {

    private static final String COLUMNS =
        "id, sku, title, category, status, quantity, unit_price, created_by, created_at, updated_at";

    private final Connection conn;
    private final boolean ownsConnection;

    /** Used when the DAO borrows a connection it must not close (e.g. in tests). */
    public RecordDao(Connection conn) {
        this(conn, false);
    }

    public RecordDao(Connection conn, boolean ownsConnection) {
        this.conn = conn;
        this.ownsConnection = ownsConnection;
    }

    public void begin() throws SQLException {
        conn.setAutoCommit(false);
    }

    public void commit() throws SQLException {
        conn.commit();
    }

    public void rollback() {
        try {
            if (!conn.getAutoCommit()) {
                conn.rollback();
            }
        } catch (SQLException ignored) {
            // Rolling back on an already-broken connection is not worth surfacing.
        }
    }

    @Override
    public void close() {
        try {
            if (ownsConnection) {
                conn.close();
            }
        } catch (SQLException ignored) {
        }
    }

    /** Inserts a new record and writes its CREATE audit row in the same transaction. */
    public Record create(String sku, String title, String category, String status,
                         int quantity, BigDecimal unitPrice, int createdBy)
            throws SQLException {
        String sql = "INSERT INTO records (sku, title, category, status, quantity, unit_price, created_by)"
            + " VALUES (?, ?, ?, ?, ?, ?, ?)";
        long id;
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, sku);
            ps.setString(2, title);
            ps.setString(3, category);
            ps.setString(4, status);
            ps.setInt(5, quantity);
            ps.setBigDecimal(6, unitPrice);
            ps.setInt(7, createdBy);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                id = keys.getLong(1);
            }
        }
        audit(id, createdBy, "CREATE", null);
        return findById(id);
    }

    public Record findById(long id) throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM records WHERE id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Record.fromResultSet(rs) : null;
            }
        }
    }

    public List<Record> list(String category, String status, int limit, int offset)
            throws SQLException {
        StringBuilder sql = new StringBuilder("SELECT ").append(COLUMNS).append(" FROM records WHERE 1 = 1");
        if (category != null) sql.append(" AND category = ?");
        if (status != null) sql.append(" AND status = ?");
        sql.append(" ORDER BY id LIMIT ? OFFSET ?");

        try (PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            int i = 1;
            if (category != null) ps.setString(i++, category);
            if (status != null) ps.setString(i++, status);
            ps.setInt(i++, limit);
            ps.setInt(i, offset);
            try (ResultSet rs = ps.executeQuery()) {
                List<Record> rows = new ArrayList<>();
                while (rs.next()) rows.add(Record.fromResultSet(rs));
                return rows;
            }
        }
    }

    public long count(String category, String status) throws SQLException {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM records WHERE 1 = 1");
        if (category != null) sql.append(" AND category = ?");
        if (status != null) sql.append(" AND status = ?");

        try (PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            int i = 1;
            if (category != null) ps.setString(i++, category);
            if (status != null) ps.setString(i++, status);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        }
    }

    /**
     * Replaces the mutable fields of a record (created_by is immutable).
     *
     * @return number of updated rows; 0 means the id does not exist.
     */
    public int update(long id, String sku, String title, String category, String status,
                      int quantity, BigDecimal unitPrice) throws SQLException {
        String sql = "UPDATE records SET sku = ?, title = ?, category = ?, status = ?,"
            + " quantity = ?, unit_price = ? WHERE id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, sku);
            ps.setString(2, title);
            ps.setString(3, category);
            ps.setString(4, status);
            ps.setInt(5, quantity);
            ps.setBigDecimal(6, unitPrice);
            ps.setLong(7, id);
            return ps.executeUpdate();
        }
    }

    /** Deletes a record; its audit rows cascade per the US-02 schema. Returns affected rows. */
    public int delete(long id) throws SQLException {
        String sql = "DELETE FROM records WHERE id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            return ps.executeUpdate();
        }
    }

    /** True when a user with this id exists (FK target of created_by / actor_id). */
    public boolean userExists(int userId) throws SQLException {
        String sql = "SELECT 1 FROM users WHERE id = ? LIMIT 1";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /** Records an audit action against a record. actorId of 0 stores NULL. */
    public void audit(long recordId, int actorId, String action, String notes)
            throws SQLException {
        String sql = "INSERT INTO record_audit_log (record_id, actor_id, action, notes) VALUES (?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, recordId);
            if (actorId > 0) ps.setInt(2, actorId);
            else ps.setNull(2, Types.INTEGER);
            ps.setString(3, action);
            if (notes != null) ps.setString(4, notes);
            else ps.setNull(4, Types.VARCHAR);
            ps.executeUpdate();
        }
    }

    /** Returns the audit actions recorded for a record, oldest first. */
    public List<String> auditActionsFor(long recordId) throws SQLException {
        String sql = "SELECT action FROM record_audit_log WHERE record_id = ? ORDER BY id";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, recordId);
            try (ResultSet rs = ps.executeQuery()) {
                List<String> actions = new ArrayList<>();
                while (rs.next()) actions.add(rs.getString(1));
                return actions;
            }
        }
    }
}
