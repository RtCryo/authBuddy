# Compose Deployment Specification

## Purpose

Defines how authBuddy runs and how other homeBuddy services reach it.

## Requirements

### Requirement: Production runs the released auth-service image
The Compose file SHALL run `authbuddy-auth-service` and `authbuddy-ui` from `ghcr.io/rtcryo/authbuddy-<component>:${AUTHBUDDY_VERSION}` without `build:` sections, and SHALL fail with a message naming `AUTHBUDDY_VERSION` when the variable is unset, as root capability `homebuddy-delivery` requires. `.env.example` SHALL define `AUTHBUDDY_VERSION` with the latest released version. The repository SHALL NOT contain `docker-compose.override.yml`. Local builds of both components SHALL come from the root build mode, which tags them `authbuddy-<component>:dev`. Networks, aliases, and ports are unchanged from the requirements above.

#### Scenario: Deploy a release
- **WHEN** an operator sets `AUTHBUDDY_VERSION=1.0.0` in `.env` and runs `scripts/homebuddy.sh up` in the root workspace
- **THEN** `authbuddy-auth-service` and `authbuddy-ui` run the `1.0.0` images and keep their aliases and networks

#### Scenario: Version variable missing
- **WHEN** the central stack starts while `AUTHBUDDY_VERSION` is unset
- **THEN** Compose fails with a message naming `AUTHBUDDY_VERSION`

#### Scenario: Local development
- **WHEN** a developer runs `scripts/homebuddy.sh up --build` in the root workspace
- **THEN** both components are built from the working tree and tagged `authbuddy-<component>:dev`

### Requirement: authBuddy is a service of the central stack
The repository SHALL provide one Compose file, `docker-compose.yml`, which the root `docker-compose.yml` includes. That file SHALL define only the services `authbuddy-postgres`, `authbuddy-auth-service`, and `authbuddy-ui`, each keyed by its container name (root capability `homebuddy-stack`). It SHALL NOT define Traefik, a Compose profile, a host port, a `default` network, or a `docker-compose.override.yml` counterpart. Configuration SHALL come from `.env`, documented by `.env.example`, and each service SHALL have a health check. Signing keys and database credentials SHALL NOT be committed.

#### Scenario: Start with the central stack
- **WHEN** an operator runs the root bootstrap and `up` in the root workspace
- **THEN** `authbuddy-postgres`, `authbuddy-auth-service`, and `authbuddy-ui` start in the single project `homebuddy`, and no authBuddy container publishes a host port

#### Scenario: Not exposed publicly
- **WHEN** the central stack is running
- **THEN** `authbuddy-auth-service` is reachable only from the identity networks, its metrics network, and the containers of its own backend network, and not through Traefik or any host port

### Requirement: auth-service network membership
`authbuddy-postgres` SHALL join only `authbuddy-backend`, with the alias `postgres`. `authbuddy-auth-service` SHALL join `authbuddy-backend`, the external identity networks `finanzbuddy-identity`, `calendarbuddy-identity`, `voicebuddy-identity`, and `authbuddy-identity` with the alias `auth`, and the external network `authbuddy-metrics`. It SHALL NOT join `homebuddy-edge`, `homebuddy-ingress`, or any other product network. Startup SHALL fail with a message naming a missing external network.

#### Scenario: A product API fetches the signing keys
- **WHEN** `calendarbuddy-calendar-api` requests `http://auth:8080/.well-known/jwks.json`
- **THEN** the request reaches `authbuddy-auth-service` over `calendarbuddy-identity` and receives the published keys

#### Scenario: voiceBuddy reaches the identity service
- **WHEN** `voicebuddy-app` requests `http://auth:8080/.well-known/jwks.json`
- **THEN** the request reaches `authbuddy-auth-service` over `voicebuddy-identity`

#### Scenario: A product UI cannot reach the database
- **WHEN** a process in `calendarbuddy-ui` resolves `postgres`
- **THEN** the name does not resolve, because the UI is not a member of `authbuddy-backend`

#### Scenario: Prometheus scrapes auth-service
- **WHEN** the central Prometheus connects to `authbuddy-auth-service:8080`
- **THEN** the connection succeeds over `authbuddy-metrics`

### Requirement: Hardening baseline for authBuddy containers
Every container of this file SHALL meet the baseline of root capability `homebuddy-container-hardening`. `authbuddy-postgres` SHALL run as user `70:70` with writable paths limited to its data volume and the tmpfs mounts `/var/run/postgresql` and `/tmp`. `authbuddy-auth-service` SHALL run as the image's non-root user `app` with a writable tmpfs at `/tmp` only. `authbuddy-ui` SHALL run as user `101` with writable tmpfs mounts at `/tmp` and `/var/cache/nginx` only. Memory and process limits SHALL be 512 MiB and 256 processes for `authbuddy-postgres`, 768 MiB and 512 processes for `authbuddy-auth-service`, and 64 MiB and 64 processes for `authbuddy-ui`. No container SHALL hold a Linux capability, and the signing key SHALL be mounted only into `authbuddy-auth-service`.

#### Scenario: Write outside the writable paths
- **WHEN** a process in `authbuddy-auth-service` tries to create a file in `/app`
- **THEN** the write fails with a read-only file system error and the service keeps answering requests

#### Scenario: Inspect the running containers
- **WHEN** an operator inspects the three containers
- **THEN** each shows `no-new-privileges`, no added capabilities, a read-only root file system, its user above, and the memory and process limits above

### Requirement: Client addresses reach auth-service for the rate limit
A request from a device that reaches `authbuddy-auth-service` through authBuddy's UI or a product's `/api/auth/` proxy SHALL carry, in the forwarded headers set at the edge, the client address that the edge received (root capability `homebuddy-edge`, which also covers hosts that hide device addresses). `authbuddy-auth-service` SHALL count sign-in and registration attempts per that address, so that one client exceeding the limit does not block a client with another address behind the same proxy.

#### Scenario: Two clients behind the same proxy
- **WHEN** client A exceeds `AUTH_RATE_LIMIT_MAX_ATTEMPTS` sign-in attempts per minute and client B, which the edge receives with another address, signs in once
- **THEN** client A receives the rate-limit response and client B's sign-in succeeds

### Requirement: Secrets and example configuration
`.env.example` SHALL mark `POSTGRES_PASSWORD` with the value `@generate`, so that the bootstrap generates it on first use (root capability `homebuddy-stack`). It SHALL NOT contain a working database password. The host-run `SPRING_DATASOURCE_PASSWORD` SHALL be empty with a comment that says to copy `POSTGRES_PASSWORD` when running the jar directly. The signing key `./secrets/auth-signing-key.pem` SHALL be mounted only into `authbuddy-auth-service`.

#### Scenario: Fresh checkout
- **WHEN** the bootstrap creates `.env` from `.env.example` on a machine without one
- **THEN** `POSTGRES_PASSWORD` is a generated value that differs from every example value, and no secret appears in tracked files

### Requirement: The sign-in pages run in their own container
`authbuddy-ui` SHALL serve the pages with unprivileged nginx on port 8080 and join only `homebuddy-edge` and the external network `authbuddy-identity`. Under `/api/auth/` it SHALL forward to `http://auth:8080/auth/` only `authorize`, `login`, `register`, `session`, and `logout`, with cookies, the `Origin` header, and the client address, and SHALL answer every other path there with 404. It SHALL start and show its pages while auth-service is unavailable after both were started. When an authorization is refused or gets no answer, it SHALL show a page that explains this in place of the bare answer of the proxy. It SHALL NOT publish a host port.

#### Scenario: Other endpoints through the auth host
- **WHEN** a client requests `/api/auth/token`, `/api/auth/refresh`, `/api/auth/../actuator/prometheus`, or `/.well-known/jwks.json` at the auth host
- **THEN** none of these requests reaches auth-service

#### Scenario: auth-service restarts
- **WHEN** auth-service is restarted while a user opens the sign-in page
- **THEN** the page loads and says that signing in is temporarily unavailable when it is tried

#### Scenario: Authorization while auth-service is stopped
- **WHEN** a product sends the browser to the auth host and auth-service does not answer
- **THEN** a page says that signing in is temporarily unavailable and offers to try the same authorization again

### Requirement: The domain has one source
`authbuddy-auth-service` SHALL receive `HOMEBUDDY_DOMAIN` from the variables of the root project, with the default `homebuddy.home.arpa`. authBuddy's `.env.example` SHALL NOT define it.

#### Scenario: Other domain
- **WHEN** the operator sets `HOMEBUDDY_DOMAIN=buddy.home.arpa` in the root `.env` and runs `up`
- **THEN** authBuddy accepts callbacks at `https://calendar.buddy.home.arpa` and none under the former domain
