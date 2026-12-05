# Migrating finanzBuddy users to homeBuddy accounts

This runbook moves the existing finanzBuddy users to authBuddy **without changing their passwords**. It implements the migration plan of the change `add-identity-service` and the rollout order of the root change `establish-homebuddy-platform`.

The export file contains password hashes. Treat it as a secret: keep it out of Git and chat, restrict its permissions, and delete it when the import is done.

## Before you start

The central stack creates new, empty databases and migrates no application data. This runbook carries over the accounts only. The order is:

1. Export the users (step 1) while the **earlier finanzBuddy stack** is still running. The central finanzBuddy database container has the same name, so export before the first `up`, and then stop the earlier stacks. Their volumes stay untouched.
2. Run `scripts/homebuddy.sh init` in the root workspace, which creates the `.env` files, and set **`AUTH_REGISTRATION_ENABLED=false`** in authBuddy's `.env`, so nobody can claim an existing finanzBuddy email before the import.
3. Start the central stack (`scripts/homebuddy.sh up` in the root workspace) and import (step 2).

## 1. Export the finanzBuddy users

finanzBuddy stores users in `users(id, email, password_hash, ...)`. Emails are already lower-case and unique. Run the export inside the finanzBuddy database container, so the credentials stay in the container's environment. Keep the file outside the repositories, for example in your home folder:

```bash
docker exec finanzbuddy-postgres sh -c \
  'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "\copy (select email, password_hash from users order by id) to stdout with csv header"' \
  > "$HOME/users.csv"
chmod 600 "$HOME/users.csv"
```

On Windows run this in Git Bash or PowerShell 7+. Windows PowerShell 5.1 writes redirected output as UTF-16, which the import rejects.

The file starts with the header `email,password_hash`. Note the number of users:

```bash
docker exec finanzbuddy-postgres sh -c \
  'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -t -A -c "select count(*) from users"'
```

## 2. Run the import

The import is an operator-only command. It starts the application without a web server and without signing keys, so it is never reachable over HTTP. It needs only the database settings.

Run it from the root workspace as a one-off container next to the running database. The file is mounted read-only, and the command prints its counts and exits:

```bash
docker compose run --rm --no-deps -T \
  -v "$HOME/users.csv:/import/users.csv:ro" \
  authbuddy-auth-service import-legacy --file=/import/users.csv
```

The volume needs an absolute path. After `up --build`, add `-f docker-compose.yml -f docker-compose.build.yml` after `docker compose`. In Git Bash on Windows, prefix the command with `MSYS_NO_PATHCONV=1` and write the file's Windows path.

Both `--file=users.csv` and `--file users.csv` are accepted. Exit codes: `0` finished, `1` the file cannot be read, `2` the `--file` argument is missing.

The command prints counts only, never emails or hashes:

```text
import-legacy: created=42 skipped=0 invalid=0
```

| Count | Meaning |
|---|---|
| `created` | New accounts, each with a new UUID and the BCrypt hash unchanged |
| `skipped` | Emails that already exist (ignoring case), including repeated rows; the existing account is not touched |
| `invalid` | Rows with a malformed email or a hash that is not BCrypt; they are never printed, so check the source rows in finanzBuddy |

Running it again with the same file is safe: every row is reported as `skipped`.

## 3. Verify

- `created + skipped` equals the number of users exported. If `invalid` is not `0`, correct the affected rows in the export file or in the earlier finanzBuddy database, and run the import again; rows already imported are skipped.
- Sign in with a known finanzBuddy account against authBuddy and confirm `200` with a token. The stack publishes no host port, so call the service from inside its container:

  ```bash
  docker exec authbuddy-auth-service \
    wget -q -O - --header 'Content-Type: application/json' \
    --post-data '{"email":"<known user>","password":"<known password>"}' \
    http://localhost:8080/auth/login
  ```

## 4. Clean up

Delete `$HOME/users.csv` and any copy of it.

## 5. Open registration

Set `AUTH_REGISTRATION_ENABLED=true` in authBuddy's `.env` and run `scripts/homebuddy.sh up` again.

## Rollback

- To return to the earlier stacks, run `scripts/homebuddy.sh down`, check out the previous commits of the four repositories, and start the stacks the old way. Their volumes and the old password hashes are unchanged; anything entered in the central stack stays in its own volumes.
- A wrong or partial import needs no cleanup: fix the source data and run the import again; existing accounts are skipped, never overwritten.
