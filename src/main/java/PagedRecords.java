import java.util.List;

/** One page of records plus the pagination context the client needs. */
public record PagedRecords(List<Record> items, int page, int size, long total) {
}
