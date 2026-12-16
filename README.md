# finance-backend

Spring Boot 4.2, Java 17, Maven. Receipt images live in a Google Cloud Storage bucket (or a local folder in dev). Receipt details live in PostgreSQL, with the schema managed by Flyway (`src/main/resources/db/migration`). The code reads and writes it through Spring Data JPA entities; Flyway alone changes the schema, and Hibernate only validates the entities against it at startup (`ddl-auto=validate`), so a schema change always needs a new migration.

## Run locally

One-off database setup, using Homebrew Postgres:

```bash
brew services start postgresql@14
```

```bash
psql postgres -c "create role finance login password 'finance'"
```

```bash
createdb -O finance finance
```

Set the sign-in user (see [Sign-in](#sign-in)) in a git-ignored `application-local.yml` next to `pom.xml`:

```yaml
app:
  auth:
    username: me
    password-hash: "{bcrypt}$2y$10$..."
```

Then:

```bash
./mvnw spring-boot:run
```

On startup Flyway applies any new migrations. With no `application-local.yml`, images are saved under `./data/receipts`.

Tests start a throwaway Postgres with Testcontainers, so Docker must be running:

```bash
./mvnw test
```

## Settings

| Variable | Default | What it is |
| --- | --- | --- |
| `DB_URL` | `jdbc:postgresql://localhost:5432/finance` | Database connection |
| `DB_USERNAME` | `finance` | Database user |
| `DB_PASSWORD` | `finance` | Database password (set a real one on the VM) |
| `APP_STORAGE_TYPE` | `local` | `local` or `gcs` |
| `RECEIPTS_BUCKET` | – | Bucket name when `gcs` |
| `GCS_CREDENTIALS_FILE` | – | Service account key for local GCS use; leave empty on the VM |
| `APP_AUTH_USERNAME` | – (required) | The one user who can sign in |
| `APP_AUTH_PASSWORD_HASH` | – (required) | That user's `{bcrypt}` password hash, never the password itself |

## Sign-in

The app has one user (FIN-31), kept by Spring Security in an `InMemoryUserDetailsManager` built from `APP_AUTH_USERNAME` and `APP_AUTH_PASSWORD_HASH`. Make the hash with bcrypt; `htpasswd` ships with macOS. Put `{bcrypt}` in front of what it prints:

```bash
htpasswd -bnBC 12 "" 'your password' | tr -d ':\n'; echo
```

- Every `/api/**` call needs a session except `GET /api/ping` and `GET /actuator/health`; signed out, it gets `401`.
- `POST /api/auth/signin` (form fields `username`, `password`) → `204` or `401`. `GET /api/auth/me` → the username. `POST /api/auth/signout` → `204`.
- CSRF is on: every response sets an `XSRF-TOKEN` cookie, and non-GET requests send it back in the `X-XSRF-TOKEN` header.

## On the VM

### Postgres

Install it from the OS packages. On Debian/Ubuntu it only listens on localhost by default:

```bash
sudo apt install postgresql
```

Create the role and database with a generated password:

```bash
DB_PASSWORD="$(openssl rand -base64 24)"; sudo -u postgres psql -c "create role finance login password '$DB_PASSWORD'"; echo "$DB_PASSWORD"
```

```bash
sudo -u postgres createdb -O finance finance
```

Add the password to the backend's environment, next to the storage settings:

```
DB_PASSWORD=<the generated password>
APP_STORAGE_TYPE=gcs
RECEIPTS_BUCKET=personal_finance_tracke
APP_AUTH_USERNAME=<your username>
APP_AUTH_PASSWORD_HASH={bcrypt}<the bcrypt hash>
```

Flyway creates the tables on the backend's first start.

### Bucket access

The `finance-backend` service account needs to create objects (uploads, backups), read them (receipt images) and delete them (an image whose database row could not be saved is removed again). `roles/storage.objectUser` covers all three:

```bash
gcloud storage buckets add-iam-policy-binding gs://personal_finance_tracke --member=serviceAccount:finance-backend@meesbar-staging.iam.gserviceaccount.com --role=roles/storage.objectUser
```

### Backups

`ops/backup-db.sh` dumps the database and copies it to `gs://personal_finance_tracke/db-backups/finance-<UTC time>.dump`. Run it nightly from cron as a user that can run `pg_dump` for the database, for example in `sudo -u postgres crontab -e` (adjust the path):

```
15 3 * * * /opt/finance/backend/ops/backup-db.sh
```

Run it once by hand the same way (`sudo -u postgres /opt/finance/backend/ops/backup-db.sh`) and check that the dump shows up with `gcloud storage ls gs://personal_finance_tracke/db-backups/`. Cron mails failures to the local user, so a silent nightly failure is only noticed by looking at that folder.

Old dumps are not deleted yet. To restore a dump into an empty `finance` database:

```bash
pg_restore -d finance finance-20261209T031500Z.dump
```
