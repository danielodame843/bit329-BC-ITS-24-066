import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

public final class JdbcRecordsRepository implements RecordsRepository {
    private final String jdbcUrl;
    private final Properties connectionProperties;

    public JdbcRecordsRepository(String jdbcUrl, String username, String password) {
        if (jdbcUrl == null || jdbcUrl.trim().isEmpty()) {
            throw new IllegalArgumentException("A JDBC URL is required");
        }
        this.jdbcUrl = jdbcUrl;
        this.connectionProperties = new Properties();
        if (username != null) {
            connectionProperties.setProperty("user", username);
        }
        if (password != null) {
            connectionProperties.setProperty("password", password);
        }
    }

    @Override
    public RecordSearchPage search(long ownerId, RecordSearchCriteria criteria) throws SQLException {
        SqlFilters filters = buildFilters(ownerId, criteria);
        long totalRecords;
        List<InventoryRecord> records = new ArrayList<>();

        try (Connection connection = DriverManager.getConnection(jdbcUrl, connectionProperties)) {
            String countSql = "SELECT COUNT(*) FROM records" + filters.whereClause;
            try (PreparedStatement statement = connection.prepareStatement(countSql)) {
                bindFilters(statement, filters.parameters);
                try (ResultSet result = statement.executeQuery()) {
                    result.next();
                    totalRecords = result.getLong(1);
                }
            }

            String recordsSql = "SELECT id, sku, title, category, status, quantity, unit_price, "
                + "created_by, created_at, updated_at FROM records"
                + filters.whereClause + " ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?";
            try (PreparedStatement statement = connection.prepareStatement(recordsSql)) {
                int nextParameter = bindFilters(statement, filters.parameters);
                statement.setInt(nextParameter++, criteria.getPageSize());
                statement.setLong(nextParameter, criteria.getOffset());
                try (ResultSet result = statement.executeQuery()) {
                    while (result.next()) {
                        records.add(toRecord(result));
                    }
                }
            }
        }

        return new RecordSearchPage(records, totalRecords, criteria.getPage(), criteria.getPageSize());
    }

    private static SqlFilters buildFilters(long ownerId, RecordSearchCriteria criteria) {
        StringBuilder where = new StringBuilder(" WHERE created_by = ?");
        List<Object> parameters = new ArrayList<>();
        parameters.add(ownerId);

        if (criteria.getCategory() != null) {
            where.append(" AND category = ?");
            parameters.add(criteria.getCategory());
        }
        if (criteria.getStatus() != null) {
            where.append(" AND status = ?");
            parameters.add(criteria.getStatus());
        }
        if (criteria.getKeyword() != null) {
            String pattern = "%" + escapeLike(criteria.getKeyword()) + "%";
            where.append(" AND (LOWER(title) LIKE LOWER(?) ESCAPE '!'")
                .append(" OR LOWER(sku) LIKE LOWER(?) ESCAPE '!'")
                .append(" OR LOWER(category) LIKE LOWER(?) ESCAPE '!')");
            parameters.add(pattern);
            parameters.add(pattern);
            parameters.add(pattern);
        }

        return new SqlFilters(where.toString(), parameters);
    }

    private static String escapeLike(String value) {
        return value.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    private static int bindFilters(PreparedStatement statement, List<Object> parameters) throws SQLException {
        int index = 1;
        for (Object parameter : parameters) {
            if (parameter instanceof Long) {
                statement.setLong(index++, (Long) parameter);
            } else {
                statement.setString(index++, (String) parameter);
            }
        }
        return index;
    }

    private static InventoryRecord toRecord(ResultSet result) throws SQLException {
        Timestamp createdAt = result.getTimestamp("created_at");
        Timestamp updatedAt = result.getTimestamp("updated_at");
        return new InventoryRecord(
            result.getLong("id"),
            result.getString("sku"),
            result.getString("title"),
            result.getString("category"),
            result.getString("status"),
            result.getInt("quantity"),
            result.getBigDecimal("unit_price"),
            result.getLong("created_by"),
            createdAt.toLocalDateTime().toString(),
            updatedAt.toLocalDateTime().toString()
        );
    }

    private static final class SqlFilters {
        private final String whereClause;
        private final List<Object> parameters;

        private SqlFilters(String whereClause, List<Object> parameters) {
            this.whereClause = whereClause;
            this.parameters = parameters;
        }
    }
}
