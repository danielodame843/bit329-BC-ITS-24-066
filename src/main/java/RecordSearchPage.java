import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class RecordSearchPage {
    private final List<InventoryRecord> records;
    private final long totalRecords;
    private final int currentPage;
    private final int pageSize;

    public RecordSearchPage(List<InventoryRecord> records, long totalRecords, int currentPage, int pageSize) {
        this.records = Collections.unmodifiableList(new ArrayList<>(records));
        this.totalRecords = totalRecords;
        this.currentPage = currentPage;
        this.pageSize = pageSize;
    }

    public List<InventoryRecord> getRecords() { return records; }
    public long getTotalRecords() { return totalRecords; }
    public long getTotalPages() {
        long pages = totalRecords / pageSize + (totalRecords % pageSize == 0 ? 0 : 1);
        return pages;
    }
    public int getCurrentPage() { return currentPage; }
    public int getPageSize() { return pageSize; }
}
