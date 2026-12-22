# Database Schema & Seed Scripts (US-02)

- **Engine:** MySQL 8+ / MariaDB (XAMPP compatible)
- **Setup & Seed (idempotent):**
  ```sh
  mysql -u root -p < database/01_schema.sql
  mysql -u root -p < database/02_seed.sql
  ```

## US-04 records search endpoint

The Java endpoint uses the JDK `HttpServer` and JDBC. It exposes:

```text
GET /records?keyword=starter&category=GENERAL&status=ACTIVE&page=1&pageSize=20
Authorization: Bearer <session-token>
```

All query parameters are optional. `keyword` partially matches title, SKU, or
category; category and status can be combined. Page numbering starts at 1;
page size defaults to 20 and must be between 1 and 100. A successful response
includes `records`, `totalRecords`, `totalPages`, `currentPage`, and `pageSize`.
An empty match is a successful response with an empty `records` array and
`totalPages` equal to 0. Invalid parameters return 400, missing or invalid
sessions return 401, and a session user ID that cannot identify a database
owner returns 403.

The JDBC repository always adds `created_by = <authenticated user ID>` to both
the count and record queries. Administrator sessions are also restricted to
their own records for this endpoint.

### Database connection and integration

Add a MySQL Connector/J (or MariaDB JDBC) driver JAR to the application's
classpath; the project intentionally has no dependency/build configuration.
The host application's bootstrap can mount the endpoint using the shared
`AuthService`:

```java
HttpServer server = RecordsServer.start(
    authService,
    new InetSocketAddress("127.0.0.1", 8080),
    "jdbc:mysql://localhost:3306/bit329_app",
    System.getenv("DB_USER"),
    System.getenv("DB_PASSWORD")
);
```

The supplied `AuthService` must be the same instance used by the login/session
routes. Its session user ID must be the numeric `users.id` value from this
schema. Keep the database credentials in environment variables rather than
source control.

### Compile and test

From the repository root, with a JDK 11+:

```powershell
$build = Join-Path $env:TEMP 'bit329-us04-test-build'
New-Item -ItemType Directory -Force $build | Out-Null
javac --release 11 -d $build src\main\java\*.java src\test\java\RecordsHttpHandlerTest.java
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
java -cp $build RecordsHttpHandlerTest
$result = $LASTEXITCODE
Remove-Item -LiteralPath $build -Recurse -Force
exit $result
```

The HTTP test exercises combined search/filter parameters, pagination
metadata, empty results, invalid page values, and unauthenticated access. A
real database request additionally requires the JDBC driver and configured
database above.

### Integration note

`AuthService` currently keeps accounts and sessions in memory and is not
connected to the seeded `users` table or an HTTP login route. US-03 must supply
the shared authenticated session and ensure its user ID is the corresponding
numeric database ID. The endpoint does not add or replace login functionality.
