# Design

## Context

The root change `add-homebuddy-central-stack` defines the central project, the shared networks, the hardening baseline, and the host-port rule. This change applies them to authBuddy only. Decisions that the root change already makes are referenced by number and are not repeated here.

## Decisions

### 1. Service keys and networks

Service keys are the container names (root decision 1). Inside the stack, PostgreSQL keeps the DNS name `postgres` as an alias on `authbuddy-backend`, so the `SPRING_DATASOURCE_URL` value stays `jdbc:postgresql://postgres:5432/...`.

| Container | Networks | Alias |
|---|---|---|
| `authbuddy-postgres` | `authbuddy-backend` | `postgres` |
| `authbuddy-auth-service` | `authbuddy-backend` | (none) |
| `authbuddy-auth-service` | `finanzbuddy-identity` | `auth` |
| `authbuddy-auth-service` | `calendarbuddy-identity` | `auth` |
| `authbuddy-auth-service` | `authbuddy-metrics` | (none) |

`authbuddy-backend` is declared in this file with `internal: true`. The identity and metrics networks are external, as the root bootstrap creates them. The file does not use the `default` network and does not join `homebuddy`, `homebuddy-edge`, or `homebuddy-ingress`.

Alternative considered: keep `auth` as a name on `homebuddy-edge`. Rejected by root decision 2, because it would give Traefik a route to the identity service.

### 2. Hardening baseline per container

Every container carries the common fields of root decision 8 (`no-new-privileges`, `cap_drop: ALL`, `read_only: true`, `restart: unless-stopped`, log rotation, a healthcheck). The values that differ are these:

| Container | User | Writable paths | Memory / PIDs | Capabilities |
|---|---|---|---|---|
| `authbuddy-postgres` | `70:70` | the `authbuddy-postgres-data` volume at `/var/lib/postgresql`; tmpfs at `/var/run/postgresql` and `/tmp` | 512m / 256 | none |
| `authbuddy-auth-service` | `app` (the image's non-root user) | tmpfs at `/tmp` | 768m / 512 | none |

The PostgreSQL user matches the file ownership that the image uses, so the data volume does not need a privileged init container. The starting limits follow root decision 8 and are tuned during root task 6.2.

### 3. Secrets

`POSTGRES_PASSWORD` is marked `@generate` in `.env.example` (root decision 4 and `homebuddy-stack`). The database password is not a host-run credential in this repository, so the host-run `SPRING_DATASOURCE_PASSWORD` line is left empty with a comment that tells the operator to copy `POSTGRES_PASSWORD` when running the jar directly. An empty value is not a known placeholder, so the bootstrap does not warn about it.

The signing key `./secrets/auth-signing-key.pem` is mounted only into `authbuddy-auth-service` (`homebuddy-container-hardening`, secret scope). The bootstrap creates the key when it is missing; this change does not change where the key lives.

On a Linux host the bind-mounted signing key keeps the host's owner and mode, so the non-root user `app` needs a group that may read it. auth-service joins the group `52000` with `group_add`, and the root workspace's `init` gives that group read access (root capability `homebuddy-stack`, root design decision 4).

### 4. Client address for the rate limit

The sign-in rate limit counts per client address as the edge received it (`AUTH_RATE_LIMIT_MAX_ATTEMPTS`). Requests reach `auth-service` through a product UI's `/api/auth/` proxy, which sets `X-Forwarded-For` from the edge (root decision 9). The service trusts forwarded headers only from loopback and `172.16.0.0/12`, so this change keeps that behavior; the root bootstrap gives the identity networks fixed subnets in that range. Root task 5.1 verifies that two clients behind the same proxy are limited separately. On Rancher Desktop the edge cannot tell home devices apart (root capability `homebuddy-edge`), so they share one counter there.

### 5. Local development

The override file is removed and its host ports are not replaced: no mode publishes authBuddy ports. The database is reached with `docker exec`. Local builds of `authbuddy-auth-service:dev` come from the root build file, so this repository has no build section for production images.

## Risks / Trade-offs

- [Read-only root file system breaks a Spring path that writes outside `/tmp`] → Found during root task 6.2 with `docker inspect` and write probes; the exception is listed in `security/hardening-exceptions.json` with its reason, not by dropping `read_only`.
- [A developer no longer has direct host access to the API and database] → The database is reached with `docker exec -it authbuddy-postgres psql`, and the API through a product UI.
