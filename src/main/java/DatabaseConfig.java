import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/**
 * Loads database connection settings from config/db.properties.
 *
 * Expected keys: url, user, password (password may be empty for a local XAMPP install).
 */
public final class DatabaseConfig {

    private static final Path DEFAULT_CONFIG = Path.of("config", "db.properties");

    private final Properties properties;

    private DatabaseConfig(Properties properties) {
        this.properties = properties;
    }

    public static DatabaseConfig loadDefault() {
        try {
            return new DatabaseConfig(read(DEFAULT_CONFIG));
        } catch (IOException e) {
            throw new IllegalStateException(
                "Could not load config/db.properties (" + e.getMessage()
                + "). Create it with keys: url, user, password.", e);
        }
    }

    public Connection open() throws SQLException {
        return DriverManager.getConnection(
            require("url"), require("user"), properties.getProperty("password", ""));
    }

    private String require(String key) {
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing required config key: " + key);
        }
        return value;
    }

    private static Properties read(Path path) throws IOException {
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(path)) {
            props.load(in);
        }
        return props;
    }
}
