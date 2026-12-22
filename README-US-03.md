# US-03: CRUD API for core records

Zero-dependency REST API over the `records` table (US-02 schema). Runs on the
plain JDK (Java 17+) — no framework, no build system. The only runtime jar
needed is the MySQL connector.

## Endpoints

| Method | Path               | Success          | Errors                                  |
|--------|--------------------|------------------|-----------------------------------------|
| POST   | `/api/records`     | 201 + record     | 400 malformed JSON · 409 duplicate SKU · 422 invalid field / unknown user |
| GET    | `/api/records`     | 200 + page object | 400 bad query params                    |
| GET    | `/api/records/{id}`| 200 + record     | 404                                     |
| PUT    | `/api/records/{id}`| 200 + record     | 404 · 409 SKU clash · 422              |
| DELETE | `/api/records/{id}`| 204              | 404                                     |

`GET /api/records` supports `?category=&status=&page=&size=` (size defaults to 20, capped at 100).
Page responses look like: `{"items":[...],"page":1,"size":20,"total":42}`.

## Field rules (mirror `database/01_schema.sql`)

- `sku` — required, unique, max 64 chars
- `title` — required, max 160 chars
- `category` — required, max 80 chars
- `status` — optional, defaults to `ACTIVE`, max 32 chars
- `quantity` — optional integer, defaults to 0, must be ≥ 0
- `unitPrice` — optional decimal, defaults to 0.00, must be ≥ 0 and ≤ 99999999.99
- `createdBy` — required on POST (must be an existing `users.id`); on PUT it is
  accepted for symmetry but never changed (created_by is immutable)
- optional `updatedBy` on PUT — recorded as the audit `actor_id`

## Audit log

`CREATE` and `UPDATE` write a row to `record_audit_log` in the same transaction.
A `DELETE` row cannot be retained: the US-02 schema cascade-deletes audit rows
with their record (`fk_audit_record ON DELETE CASCADE`), so a deletion is
evidenced by the record's absence.

## Setup (Windows / XAMPP)

1. Start the MySQL module in XAMPP.
2. Apply the schema and seed (both are idempotent):
   ```bat
   mysql -u root < database\01_schema.sql
   mysql -u root < database\02_seed.sql
   ```
3. Download `mysql-connector-j.jar` from
   [Maven Central](https://repo1.maven.org/maven2/com/mysql/mysql-connector-j/) into a new `lib\` folder.
4. If your MySQL credentials differ from XAMPP's defaults, edit `config/db.properties`.

## Run the API

```bat
run.bat            rem starts on port 8080
run.bat 9090       rem custom port
```

Examples:

```bat
rem create
curl -X POST http://localhost:8080/api/records -H "Content-Type: application/json" ^
  -d "{\"sku\":\"REC-100\",\"title\":\"Widget\",\"category\":\"INVENTORY\",\"quantity\":5,\"unitPrice\":9.99,\"createdBy\":1}"

rem list with filter + pagination
curl "http://localhost:8080/api/records?category=INVENTORY&page=1&size=10"

rem read
curl http://localhost:8080/api/records/1

rem update
curl -X PUT http://localhost:8080/api/records/1 ^
  -d "{\"sku\":\"REC-100\",\"title\":\"Widget v2\",\"category\":\"INVENTORY\",\"status\":\"ACTIVE\",\"quantity\":4,\"unitPrice\":10.50,\"updatedBy\":2}"

rem delete (204, no body)
curl -X DELETE http://localhost:8080/api/records/1 -o /dev/null -w "%%{http_code}\n"
```

## Run the tests

```bat
run-tests.bat
```

Exercises the service layer end-to-end against the live database (create,
duplicate SKU, validation, read, filtered list + pagination, update, SKU clash,
audit rows, delete) and cleans up after itself — safe to re-run. The JSON-layer
checks inside it need no database at all.
