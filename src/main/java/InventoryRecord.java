import java.math.BigDecimal;

public final class InventoryRecord {
    private final long id;
    private final String sku;
    private final String title;
    private final String category;
    private final String status;
    private final int quantity;
    private final BigDecimal unitPrice;
    private final long createdBy;
    private final String createdAt;
    private final String updatedAt;

    public InventoryRecord(long id, String sku, String title, String category, String status,
                           int quantity, BigDecimal unitPrice, long createdBy,
                           String createdAt, String updatedAt) {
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

    public long getId() { return id; }
    public String getSku() { return sku; }
    public String getTitle() { return title; }
    public String getCategory() { return category; }
    public String getStatus() { return status; }
    public int getQuantity() { return quantity; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public long getCreatedBy() { return createdBy; }
    public String getCreatedAt() { return createdAt; }
    public String getUpdatedAt() { return updatedAt; }
}
