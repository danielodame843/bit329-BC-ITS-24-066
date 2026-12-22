import java.sql.SQLException;

public interface RecordsRepository {
    RecordSearchPage search(long ownerId, RecordSearchCriteria criteria) throws SQLException;
}
