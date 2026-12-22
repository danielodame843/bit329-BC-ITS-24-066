import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;

/** Immutable view of one row in the `records` table (US-02 schema). */
public final class Record {

    private final long id;
    private final String sku;
    private final String title;
    private final String category;
    private final String status;
    private final int quantity;
    private final BigDecimal unitPrice;
    private final int createdBy;
    private final LocalDateTime createdAt;
    private final LocalDateTime updatedAt;

    public Record(long id, String sku, String title, String category, String status,
                  int quantity, BigDecimal unitPrice, int createdBy,
                  LocalDateTime createdAt, LocalDateTime updatedAt) {
        this.id = id;
        this.sku = sku;
        this.title = title;
        this.category = category;
        this.status = status;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static Record fromResultSet(ResultSet rs) throws SQLException {
        return new Record(
            rs.getLong("id"),
            rs.getString("sku"),
            rs.getString("title"),
            rs.getString("category"),
            rs.getString("status"),
            rs.getInt("quantity"),
            rs.getBigDecimal("unit_price"),
            rs.getInt("created_by"),
            rs.getTimestamp("created_at").toLocalDateTime(),
            rs.getTimestamp("updated_at").toLocalDateTime()
        );
    }

    public long getId() { return id; }
    public String getSku() { return sku; }
    public String getTitle() { return title; }
    public String getCategory() { return category; }
    public String getStatus() { return status; }
    public int getQuantity() { return quantity; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public int getCreatedBy() { return createdBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }

    @Override
    public String toString() {
        return "Record{id=" + id + ", sku='" + sku + "', title='" + title + "', category='"
            + category + "', status='" + status + "', quantity=" + quantity
            + ", unitPrice=" + unitPrice + ", createdBy=" + createdBy + "}";
    }
}
