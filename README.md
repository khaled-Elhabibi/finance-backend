# finance-backend

Spring Boot 4.2, Java 17, Maven. Receipt images live in a Google Cloud Storage bucket (or a local folder in dev). Receipt details live in PostgreSQL, with the schema managed by Flyway (`src/main/resources/db/migration`).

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

Then, with sign-up open so you can create an account:

```bash
SIGNUP_ENABLED=true ./mvnw spring-boot:run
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
| `SIGNUP_ENABLED` | `false` | Whether new accounts can be created. Keep it off in production until each user only sees their own data (FIN-20) |
| `SESSION_COOKIE_SECURE` | `false` | Send the session cookie over HTTPS only. Turn on once the site has HTTPS (FIN-11) |

## Accounts and sessions

Accounts are in the `users` table, with passwords hashed by PBKDF2. Sign-in sessions are kept in Postgres (`spring_session` tables, Spring Session JDBC), so a redeploy doesn't sign anyone out; they expire after 14 days without use. The browser gets an HttpOnly `SESSION` cookie.

Every request that changes something (POST, PUT, PATCH, DELETE) needs the CSRF token: the backend sets an `XSRF-TOKEN` cookie on any response, and the client sends its value back in the `X-XSRF-TOKEN` header. The frontend does this for every API call.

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
