# Spec Delta

## REMOVED Requirements

### Requirement: authBuddy runs as its own stack on the homeBuddy network
**Reason**: The shared `homebuddy` network no longer exists as a place where services meet. Root capability `homebuddy-deployment` replaces it with the identity and backend networks, and the root `homebuddy-stack` runs authBuddy as part of the central project.
**Migration**: The membership and aliases are in the new requirement "authBuddy is a service of the central stack" and "auth-service network membership". Product UIs and APIs keep calling `http://auth:8080/`, now over their identity networks.

## ADDED Requirements

### Requirement: authBuddy is a service of the central stack
The repository SHALL provide one Compose file, `docker-compose.yml`, which the root `docker-compose.yml` includes. That file SHALL define only the services `authbuddy-postgres` and `authbuddy-auth-service`, each keyed by its container name (root capability `homebuddy-stack`). It SHALL NOT define Traefik, a Compose profile, a host port, a `default` network, or a `docker-compose.override.yml` counterpart. Configuration SHALL come from `.env`, documented by `.env.example`, and each service SHALL have a health check. Signing keys and database credentials SHALL NOT be committed.

#### Scenario: Start with the central stack
- **WHEN** an operator runs the root bootstrap and `up` in the root workspace
- **THEN** `authbuddy-postgres` and `authbuddy-auth-service` start in the single project `homebuddy`, and no authBuddy container publishes a host port

#### Scenario: Not exposed publicly
- **WHEN** the central stack is running
- **THEN** `authbuddy-auth-service` is reachable only from the identity networks, its metrics network, and the containers of its own backend network, and not through Traefik or any host port

### Requirement: auth-service network membership
`authbuddy-postgres` SHALL join only `authbuddy-backend`, with the alias `postgres`. `authbuddy-auth-service` SHALL join `authbuddy-backend`, the external identity networks `finanzbuddy-identity` and `calendarbuddy-identity` with the alias `auth`, and the external network `authbuddy-metrics`. It SHALL NOT join `homebuddy-edge`, `homebuddy-ingress`, or any other product network. Startup SHALL fail with a message naming a missing external network.

#### Scenario: A product API fetches the signing keys
- **WHEN** `calendarbuddy-calendar-api` requests `http://auth:8080/.well-known/jwks.json`
- **THEN** the request reaches `authbuddy-auth-service` over `calendarbuddy-identity` and receives the published keys

#### Scenario: A product UI cannot reach the database
- **WHEN** a process in `calendarbuddy-ui` resolves `postgres`
- **THEN** the name does not resolve, because the UI is not a member of `authbuddy-backend`

#### Scenario: Prometheus scrapes auth-service
- **WHEN** the central Prometheus connects to `authbuddy-auth-service:8080`
- **THEN** the connection succeeds over `authbuddy-metrics`

### Requirement: Hardening baseline for authBuddy containers
Both containers of this file SHALL meet the baseline of root capability `homebuddy-container-hardening`. `authbuddy-postgres` SHALL run as user `70:70` with writable paths limited to its data volume and the tmpfs mounts `/var/run/postgresql` and `/tmp`. `authbuddy-auth-service` SHALL run as the image's non-root user `app` with a writable tmpfs at `/tmp` only. Memory and process limits SHALL be 512 MiB and 256 processes for `authbuddy-postgres`, and 768 MiB and 512 processes for `authbuddy-auth-service`. Neither container SHALL hold a Linux capability, and the signing key SHALL be mounted only into `authbuddy-auth-service`.

#### Scenario: Write outside the writable paths
- **WHEN** a process in `authbuddy-auth-service` tries to create a file in `/app`
- **THEN** the write fails with a read-only file system error and the service keeps answering requests

#### Scenario: Inspect the running containers
- **WHEN** an operator inspects `authbuddy-postgres` and `authbuddy-auth-service`
- **THEN** both show `no-new-privileges`, no added capabilities, a read-only root file system, the users above, and the memory and process limits above

### Requirement: Client addresses reach auth-service for the rate limit
A request from a device that reaches `authbuddy-auth-service` through a product UI's `/api/auth/` proxy SHALL carry, in the forwarded headers set at the edge, the client address that the edge received (root capability `homebuddy-edge`, which also covers hosts that hide device addresses). `authbuddy-auth-service` SHALL count sign-in and registration attempts per that address, so that one client exceeding the limit does not block a client with another address behind the same proxy.

#### Scenario: Two clients behind the same proxy
- **WHEN** client A exceeds `AUTH_RATE_LIMIT_MAX_ATTEMPTS` sign-in attempts per minute and client B, which the edge receives with another address, signs in once
- **THEN** client A receives the rate-limit response and client B's sign-in succeeds

### Requirement: Secrets and example configuration
`.env.example` SHALL mark `POSTGRES_PASSWORD` with the value `@generate`, so that the bootstrap generates it on first use (root capability `homebuddy-stack`). It SHALL NOT contain a working database password. The host-run `SPRING_DATASOURCE_PASSWORD` SHALL be empty with a comment that says to copy `POSTGRES_PASSWORD` when running the jar directly. The signing key `./secrets/auth-signing-key.pem` SHALL be mounted only into `authbuddy-auth-service`.

#### Scenario: Fresh checkout
- **WHEN** the bootstrap creates `.env` from `.env.example` on a machine without one
- **THEN** `POSTGRES_PASSWORD` is a generated value that differs from every example value, and no secret appears in tracked files

## MODIFIED Requirements

### Requirement: Production runs the released auth-service image
The Compose file SHALL run `authbuddy-auth-service` from `ghcr.io/rtcryo/authbuddy-auth-service:${AUTHBUDDY_VERSION}` without a `build:` section, and SHALL fail with a message naming `AUTHBUDDY_VERSION` when the variable is unset, as root capability `homebuddy-delivery` requires. `.env.example` SHALL define `AUTHBUDDY_VERSION` with the latest released version. The repository SHALL NOT contain `docker-compose.override.yml`. Local builds of `authbuddy-auth-service` SHALL come from the root build mode, which tags the image `authbuddy-auth-service:dev`. Networks, aliases, and ports are unchanged from the requirements above.

#### Scenario: Deploy a release
- **WHEN** an operator sets `AUTHBUDDY_VERSION=1.0.0` in `.env` and runs `scripts/homebuddy.sh up` in the root workspace
- **THEN** `authbuddy-auth-service` runs the `1.0.0` image and keeps its aliases and networks

#### Scenario: Version variable missing
- **WHEN** the central stack starts while `AUTHBUDDY_VERSION` is unset
- **THEN** Compose fails with a message naming `AUTHBUDDY_VERSION`

#### Scenario: Local development
- **WHEN** a developer runs `scripts/homebuddy.sh up --build` in the root workspace
- **THEN** `authbuddy-auth-service` is built from the working tree and tagged `authbuddy-auth-service:dev`
