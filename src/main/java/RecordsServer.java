import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;

public final class RecordsServer {
    private RecordsServer() {
    }

    public static HttpServer start(AuthService authService, InetSocketAddress address,
                                   String jdbcUrl, String databaseUser, String databasePassword)
            throws IOException {
        RecordsRepository repository = new JdbcRecordsRepository(jdbcUrl, databaseUser, databasePassword);
        HttpServer server = HttpServer.create(address, 0);
        server.createContext("/records", new RecordsHttpHandler(authService, repository));
        server.start();
        return server;
    }
}
