public final class RecordSearchCriteria {
    public static final int DEFAULT_PAGE = 1;
    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;

    private final String keyword;
    private final String category;
    private final String status;
    private final int page;
    private final int pageSize;

    public RecordSearchCriteria(String keyword, String category, String status, int page, int pageSize) {
        this.keyword = normalize(keyword, "keyword", 200);
        this.category = normalize(category, "category", 80);
        this.status = normalize(status, "status", 32);
        if (page < 1) {
            throw new IllegalArgumentException("page must be a positive integer");
        }
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("pageSize must be between 1 and " + MAX_PAGE_SIZE);
        }
        this.page = page;
        this.pageSize = pageSize;
    }

    private static String normalize(String value, String name, int maximumLength) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        String normalized = value.trim();
        if (normalized.length() > maximumLength) {
            throw new IllegalArgumentException(name + " must be at most " + maximumLength + " characters");
        }
        return normalized;
    }

    public String getKeyword() { return keyword; }
    public String getCategory() { return category; }
    public String getStatus() { return status; }
    public int getPage() { return page; }
    public int getPageSize() { return pageSize; }
    public long getOffset() { return (long) (page - 1) * pageSize; }
}
