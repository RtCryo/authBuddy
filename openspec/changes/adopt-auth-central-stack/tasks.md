# Tasks

## 1. Compose stack

- [x] 1.1 Rename the service keys to `authbuddy-postgres` and `authbuddy-auth-service`, and update `depends_on` to match.
- [x] 1.2 Replace the `default` and `homebuddy` networks with `authbuddy-backend` (internal, alias `postgres` on PostgreSQL), `finanzbuddy-identity` and `calendarbuddy-identity` (alias `auth` on auth-service), and `authbuddy-metrics`. Declare the external networks as the root bootstrap creates them.
- [x] 1.3 Remove every `ports` entry, the Traefik-related text, and the `homebuddy` network from the file.
- [x] 1.4 Add the hardening fields of design decision 2 to both services: `user`, `read_only`, `cap_drop: [ALL]`, `security_opt: [no-new-privileges:true]`, `tmpfs`, `mem_limit`, `pids_limit`, `logging`, and `restart: unless-stopped`.
- [x] 1.5 Keep the signing key secret mounted only into `authbuddy-auth-service`.
- [x] 1.6 Delete `docker-compose.override.yml`.

## 2. Configuration

- [x] 2.1 `.env.example`: set `POSTGRES_PASSWORD=@generate`, empty `SPRING_DATASOURCE_PASSWORD` with the copy-from-`POSTGRES_PASSWORD` comment, and keep `AUTHBUDDY_VERSION` at the latest release.
- [x] 2.2 Confirm that `auth-service` still reads `AUTH_SIGNING_KEY_FILE` and that the health checks still work with the `tmpfs` mounts.
  - Result: The service reads `/run/secrets/auth_signing_key` (the served JWKS matches the mounted key) and is healthy with the `/tmp` tmpfs.

## 3. Documentation

- [x] 3.1 Replace the manual `docker network create` instructions in the README and deployment docs with the root `scripts/homebuddy.sh up` workflow, and state that no host port is published.
- [x] 3.2 Update `docs/ARCHITECTURE.md` with the networks of design decision 1 and state that no host port is published.

## 4. Verification

- [x] 4.1 Run `openspec validate adopt-auth-central-stack --strict` in this repository.
- [x] 4.2 With the root change in place, `docker compose -f docker-compose.yml config` in the root workspace lists both containers and no `ports` for them.
  - Result: The root configuration lists `authbuddy-auth-service` and `authbuddy-postgres`, neither with `ports`.
- [x] 4.3 Run the root hardening check (root task 4.1) on this repository's containers and record the result.
  - Result: `scripts/ci/check-hardening.sh` passes both containers in the default and build modes, with no exception.
