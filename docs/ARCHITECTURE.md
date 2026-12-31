# authBuddy architecture

authBuddy is the homeBuddy identity service. System-wide ownership, and contracts are documented in the root [`docs/ARCHITECTURE.md`](../../docs/ARCHITECTURE.md); this file covers only what is internal to authBuddy.

## Components

| Component | Technology | Responsibility |
|---|---|---|
| `auth-service` | Spring Boot 4.2, Java 25, Spring Security, JPA, Liquibase | Accounts, sessions, single sign-on, token issuance, JWKS, legacy import |
| `ui` | React 19, Vite, unprivileged nginx | Pages for signing in, creating an account, and signing out |
| PostgreSQL | database `authbuddy` | Accounts, sessions, authorization codes, renewals |

`authbuddy-ui` serves the pages at `auth.<HOMEBUDDY_DOMAIN>` and `auth.localhost`. It and the product UIs reach `auth-service` through their `/api/auth/` proxies, each over its own identity network, where `auth-service` is reachable as `auth`.

## Contracts

The root capabilities live under [`../../openspec/`](../../openspec/) (`openspec/specs/`, synced from the archived umbrella change `establish-homebuddy-platform`).

- Tokens issued: `homebuddy-identity-contract` (RS256, issuer `homebuddy-auth`, subject = account UUID).
- Signing in once for all products: `homebuddy-single-sign-on`, added by the root change `add-single-sign-on`; the authBuddy instance is the capability `single-sign-on`.
- Network, aliases, and ports: `homebuddy-deployment`. No host port is published.

## Endpoints

| Endpoint | Access | Behavior |
|---|---|---|
| `POST /auth/register` | origin of the auth host | Creates an account, [starts a session](#registering-and-signing-in), and returns `201 { email }`; `409` for a duplicate email (any case, surrounding whitespace ignored), `400` for invalid input, `403` for a missing or other `Origin` and while `AUTH_REGISTRATION_ENABLED=false`, `429` when rate limited |
| `POST /auth/login` | origin of the auth host | Starts a session and returns `200 { email }`; `401` with the same response for a wrong password and an unknown email, `403` for a missing or other `Origin`, `429` when rate limited |
| `GET /auth/authorize` | navigation at the auth host | `303` to the product's callback with code and `state` in the fragment, or to `/sign-in` with the same parameters when there is no session; `400` without a redirect for anything that is not valid |
| `POST /auth/token` | origin of the client | Exchanges a code: `200 { token, email, accountId, expiresInSeconds }` and the renewal cookie; one and the same `400` for every refusal, which uses up the code |
| `POST /auth/refresh` | origin of the client | `200` with the same fields; `401` when the cookie is missing or unknown or the session has ended |
| `POST /auth/logout` | origin of the client, or the auth host | Ends the session and removes the cookie of that host: `204`, also without a session |
| `GET /auth/session` | session cookie | `200 { email }` or `401`; does not count as use |
| `GET /.well-known/jwks.json` | public | Public keys of the current signing key and every previous key, each with its `kid` |
| `GET /actuator/health/**` | public | Health probes |

Everything else is denied. Errors are RFC 9457 problem details that never echo submitted values. Every `POST` endpoint answers `403` for a missing or other `Origin` and changes nothing then; a code stays usable. Answers carry `Cache-Control: no-store`, and there are no CORS headers.

## Accounts

`accounts(id uuid, email, email_normalized unique, password_hash, created_at, updated_at)`. `email_normalized` is the trimmed, lower-cased email; `email` keeps the casing the family typed. Passwords are BCrypt hashes; register accepts 8 to 72 UTF-8 bytes because BCrypt ignores bytes beyond 72. Sign-in verifies against a dummy hash for unknown emails so both failures take the same time.

## Single sign-on

The code lives in the package `com.homebuddy.auth.session`. The flow and its rationale are in the root contract; this section covers what authBuddy decides.

### Clients and hosts

`Product` lists the clients, `Hosts` the addresses. The bases are `HOMEBUDDY_DOMAIN` (from the root project, default `homebuddy.home.arpa`) and `localhost`; the service does not start when the domain is not a valid host name.

| Client | Origin | Callback |
|---|---|---|
| `finanzbuddy` | `https://finanz.<base>` | `<origin>/auth/callback` |
| `calendarbuddy` | `https://calendar.<base>` | `<origin>/auth/callback` |
| `voicebuddy` | `https://voice.<base>` | `<origin>/auth/callback` |

Origins and callbacks are compared as whole strings. A new product is added here together with its audience. The two bases are separate groups: a session of `auth.localhost` authorizes only products under `localhost`.

### Registering and signing in

`POST /auth/login` and `/auth/register` serve authBuddy's own pages only: with the `Origin` `https://auth.<base>` they start a session, set its cookie, end the session that the browser had before, and return `{ email }`. No request gets a token for a password. Every other request is refused with the same `403` before the attempt limit and the password check, so it cannot test a password, use up the attempts of an account, or learn whether an account exists, and no metric counts it. Input that is not valid gets `400` from any origin. A client outside a browser can forge the header; it then gets what the sign-in page gets, a session cookie and no token.

### Tables

| Table | Columns |
|---|---|
| `sign_in_sessions` | `id`, `token_hash` (unique), `account_id`, `base`, `created_at`, `last_used_at` |
| `authorization_codes` | `code_hash`, `session_id`, `client`, `redirect_uri`, `code_challenge`, `expires_at`, `used_at`, `renewal_id` |
| `renewals` | `id`, `token_hash` (unique), `session_id`, `client`, `created_at`, `ended_at` (its code was presented again) |

Values are 32 random bytes in Base64url and are stored only as SHA-256 hashes. Codes and renewals are deleted with their session.

### Lifetimes

| What | Lifetime |
|---|---|
| Code | 60 seconds, one use; a second use ends the renewal of the first, whose cookie then only signs out |
| Token from the exchange or a renewal | 15 minutes, a constant |
| Session | 30 days without use, 90 days in total; the last use is recorded at most once an hour |
| Cookies | `__Host-homebuddy-session` at the auth host (`SameSite=Lax`) and `__Secure-homebuddy-renewal` at each product (`SameSite=Strict`, `Path=/api/auth/`), both until the session's 90 days are over |

An exchange claims its code with one conditional `UPDATE`, so of two parallel ones at most one succeeds. Transactions lock the session before its codes and renewals, so signing out and a renewal cannot cross. `SessionCleanup` deletes expired sessions and old codes every hour, in server mode only; whether a credential is valid never depends on it. A refused renewal leaves the cookie alone, because another tab may just have received a new one. When a request carries two renewal cookies, neither renews, because a sibling host could have set one of them for the parent domain; signing out ends both.

## Sign-in pages

`ui/` is a React application with three pages; its palette and patterns are in [`ui/DESIGN_SYSTEM.md`](../ui/DESIGN_SYSTEM.md).

- `/sign-in` and `/register` keep the query of the authorization. A browser that is signed in already continues without a form. After success the page opens `/api/auth/authorize` with the same query, or `/` without one. Within an authorization the links between the two forms replace the history entry, so that Back after registering does not reach the other form, which would send the browser to the callback a second time. The product's name comes from a fixed list; no text from the address is shown.
- `/` shows the email, links to the products of the same group of hosts, and sign-out.
- `/api/auth/authorize` shows the application when the authorization is refused (400) or gets no answer (500, 502, 503, 504); the status stays. The page asks `GET /api/auth/session` to tell the two apart: any answer, also 401, means that auth-service runs.

nginx forwards exactly `authorize`, `login`, `register`, `session`, and `logout` under `/api/auth/`; every other path below `/api` gets 404, because exchange and renewal belong to the products' hosts. It passes on cookies and `Origin`, takes the client address from the edge, and looks up `auth` for each request, so the pages load while auth-service is down.

## Tokens and keys

- Tokens: RS256 JWT with a `kid` header and the claims defined by the root contract. They are issued only by the exchange of a code and by a renewal, and live for 15 minutes; no setting changes that.
- Signing key: an RSA key of at least 2048 bits, PKCS#8 PEM, from `AUTH_SIGNING_KEY` (use `\n` for line breaks) or the file named by `AUTH_SIGNING_KEY_FILE`. The service refuses to start without a valid key.
- `kid` is the RFC 7638 SHA-256 thumbprint, so it is stable across restarts.
- Rotation runbook: (1) generate a new key; (2) set it as `AUTH_SIGNING_KEY` and put the old public key into `AUTH_PREVIOUS_PUBLIC_KEYS`; (3) restart; consumers pick up the new `kid` from the JWKS without a restart; (4) after at least one token lifetime, 15 minutes, remove the old public key and restart. Once, after [the update to 3.0.0](#upgrading-to-300-and-going-back), wait 24 hours from the update, because tokens issued before it for a password stay valid that long.
- Ending all tokens at once, for example after a key has leaked: set a new `AUTH_SIGNING_KEY` (or replace `secrets/auth-signing-key.pem`), leave `AUTH_PREVIOUS_PUBLIC_KEYS` empty, and run `scripts/homebuddy.sh down` and `up` in the root workspace. The restart of the products matters, because they keep the keys they have read for a while. Sign-ins stay: open products renew with tokens of the new key. To end a sign-in too, sign out in that browser.

## Abuse protection

Failed sign-ins and all registration attempts are limited by an in-memory sliding window, separately per client IP and per email (`AUTH_RATE_LIMIT_MAX_ATTEMPTS`, default 10 per minute), and answer `429` with `Retry-After`; a successful sign-in does not count, and neither does a request that is refused for its `Origin`. The client IP comes from `X-Forwarded-For` only when the request arrives from loopback or the Docker bridge range `172.16.0.0/12` (`server.tomcat.remoteip.internal-proxies`), never from home-LAN ranges such as `192.168.0.0/16` or `10.0.0.0/8`, so product UI proxies must forward the header (`proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for`). The limiter is per instance and resets on restart.

## Legacy import

`java -jar auth-service.jar import-legacy --file=users.csv` imports finanzBuddy users (`email,password_hash`) as accounts with new UUIDs and unchanged BCrypt hashes. The command starts with `auth.mode=import-legacy`: no web server, endpoints, or signing keys exist in that mode, so it cannot be reached over HTTP. Rows are inserted with `ON CONFLICT DO NOTHING`, which makes runs idempotent and keeps emails and hashes out of error messages; only counts are printed. See [`MIGRATION.md`](MIGRATION.md).

## Deployment

`docker-compose.yml` is a service file of the central homeBuddy project `homebuddy` (root `docker-compose.yml`). It defines PostgreSQL (`authbuddy-postgres`, volume `authbuddy-postgres-data`), `auth-service` (`authbuddy-auth-service`), and `authbuddy-ui`, all with health checks and the hardening baseline of the root capability `homebuddy-container-hardening`: no added capabilities, `no-new-privileges`, read-only root file systems, PostgreSQL as `70:70`, `auth-service` as the non-root user `app`, and the UI as `101`.

Networks: `authbuddy-backend` (internal, PostgreSQL reachable as `postgres`); `finanzbuddy-identity`, `calendarbuddy-identity`, `voicebuddy-identity`, and `authbuddy-identity` (auth-service reachable as `auth`, one per consumer so that none shares a network with another; the last one is for authBuddy's own UI); `homebuddy-edge` (only `authbuddy-ui`, which Traefik reaches there); `authbuddy-metrics` (scraped by the central Prometheus). The root bootstrap creates the external networks. No container publishes a host port.

- Setup: copy `.env.example` to `.env`; the bootstrap generates `POSTGRES_PASSWORD` and creates `secrets/auth-signing-key.pem` when it is missing. Then run `scripts/homebuddy.sh up` in the root workspace.
- Domain: `HOMEBUDDY_DOMAIN` comes from the root `.env` through Compose and is not repeated in this repository's `.env`.
- Release: set `AUTHBUDDY_VERSION` in `.env` and run `scripts/homebuddy.sh up`. The file does not build, and it fails naming the variable when the variable is missing.
- Local development: `scripts/homebuddy.sh up --build` builds both components from the working tree (tagged `authbuddy-<component>:dev`). No host port is published; the database is reached with `docker exec`.
- Secrets: the signing key is mounted as the Docker secret `auth_signing_key` and read through `AUTH_SIGNING_KEY_FILE`, so it never appears in the container environment or an image layer. `.env` and `secrets/` are ignored by Git. The mounted file must be readable by the container user; on a Linux host use `chmod 0644` on the file inside a `0700` directory, or inject the key through `AUTH_SIGNING_KEY` instead.
- Images: multi-stage builds (Maven, then a JRE-only Alpine image running as a non-root user; Node.js, then unprivileged nginx).

## Delivery and releases

authBuddy follows the root capability `homebuddy-delivery`; its authBuddy instance is the [`delivery`](../openspec/specs/delivery/spec.md) capability: one `ci` check on pull requests to `main`, Conventional Commits pull-request titles, and release-please releases. Merging the release pull request tags `vX.Y.Z` and publishes `ghcr.io/rtcryo/authbuddy-auth-service` and `ghcr.io/rtcryo/authbuddy-ui` with the tags `X.Y.Z` and `X.Y`, provenance attestations, and the digests in the release notes. To deploy, set `AUTHBUDDY_VERSION` in `.env`, run `docker compose -f docker-compose.yml pull` and `up -d`. To roll back, set the previous version and run the same commands; if the newer release changed an existing table with a Liquibase changeset, roll that changeset back first, because an older image does not know the newer schema. Changesets that only add tables can stay: Liquibase ignores what it does not know, and Hibernate validates only the tables it maps. `002-sign-in-sessions` is one of these. The first release with `authbuddy-ui` is a border: older versions have no such image, so going back below it also needs the previous commit of `docker-compose.yml`, and the file must not be deployed before that release is published and named in `.env`. Release pull requests are created with the repository secret `RELEASE_PLEASE_TOKEN`, a fine-grained personal access token limited to this repository (Contents and Pull requests: read and write), because pull requests created with the default `GITHUB_TOKEN` do not trigger CI. The token expires one year after its creation on 2026-11-08, so replace it before 2027-11-08; once it expires, `release.yml` fails at the release-please step and no release pull request appears.

### Upgrading to 3.0.0 and going back

3.0.0 removes the direct sign-in. Before the update, every product in the installation must sign in through the auth host (`adopt-single-sign-on`): finanzBuddy 3.0.0 or later, calendarBuddy 3.0.0 or later, and voiceBuddy 3.0.0 or later. An older version's own form fails on every attempt, and so does a form that was open before its product moved until the page is reloaded. Then set `AUTHBUDDY_VERSION` and run `scripts/homebuddy.sh up`.

- `JWT_EXPIRATION_MS` is gone. A line in an existing `.env` has no effect and does not stop the start; delete it.
- Tokens issued before the update stay valid for up to 24 hours. [Changing the signing key](#tokens-and-keys) ends them at once.
- Anything else that called `POST /auth/login` or `/auth/register` for a token, such as a script, gets `403`.

Going back: 3.0.0 changes no table, so set `AUTHBUDDY_VERSION=2.2.0` and run `up`; accounts and sign-ins stay. 2.2.0 returns 24-hour tokens for passwords again. The current `docker-compose.yml` no longer passes `JWT_EXPIRATION_MS` to it, so for a lifetime other than 24 hours use the earlier commit of the file as well. A product version with its own form works again only after authBuddy is back at 2.2.0, so go back with authBuddy first and then with the product.

## Status

Implemented: scaffold, `accounts` migration, register and login, RS256 issuance, the JWKS, the legacy import, the migration runbook, the Docker stack, and the CI workflow (change `add-identity-service`, archived); sessions, codes, renewal, and the sign-in pages (change `add-sign-in-service`); no token for a password any more (change `remove-direct-sign-in`).

## Metrics

`auth-service` serves Prometheus metrics at `/actuator/prometheus` on port 8080 without authentication. The central Prometheus of the root stack scrapes `authbuddy-auth-service:8080` over `authbuddy-metrics` (root capability `homebuddy-monitoring`); the path is not served through any product UI proxy, which forwards only `/api/auth/`. Besides the standard HTTP and JVM metrics it exposes business metrics whose only label is a fixed `outcome` or `reason`: `authbuddy_signin_attempts_total` (`success`, `invalid_credentials`, `rate_limited`), `authbuddy_registrations_total` (`success`, `rejected`, `disabled`), `authbuddy_code_exchanges_total` and `authbuddy_renewals_total` (`success`, `refused`; a server error is neither), `authbuddy_sessions_ended_total` (`signed_out`, `replaced`, `expired`; the last one counts when the cleanup deletes the session), and `authbuddy_tokens_issued_total`, which also counts every renewal. They never carry an account id, e-mail address, or client address. The dashboards live in the root `monitoring/` folder.

## Tracing

`auth-service` records a trace for every incoming request except `/actuator/**` and sends it with OTLP over HTTP to the central collector `homebuddy-alloy:4318` over `authbuddy-metrics` (root capability [`homebuddy-tracing`](https://github.com/RtCryo/homeBuddy/blob/main/openspec/specs/homebuddy-tracing/spec.md), service capability [`auth-tracing`](../openspec/specs/auth-tracing/spec.md)), using Spring Boot's OpenTelemetry starter. Resource attributes: `service.name = authbuddy-auth-service`, `service.namespace = authbuddy`. A JWKS request from a traced product API continues that API's trace through its W3C `traceparent` header; `auth-service` makes no outgoing calls.

- **Configuration.** `application.yml` sets sampling to 1.0, the resource attributes, and switches off the OTLP metrics and log export that the starter would add. The export endpoint is set only in `docker-compose.yml` (`MANAGEMENT_OPENTELEMETRY_TRACING_EXPORT_OTLP_ENDPOINT`), so tests and host runs export nothing. `AUTH_SERVICE_TRACING_SAMPLING_PROBABILITY` in `.env` lowers the sampling probability.
- **Filtered spans.** `TracingConfiguration` keeps `/actuator/**` (health checks and scrapes) out of the traces: it drops their server span before export and skips the Spring Security observations inside them, whose spans would otherwise be exported without a parent. The HTTP metrics still count these requests.
- **Logs.** The default console pattern carries `[<traceId>-<spanId>]` inside a trace, which the central Grafana links to the trace. Every sign-in writes one line with its outcome only (`Sign-in succeeded`, `Sign-in rejected: invalid credentials`, `Sign-in rejected: rate limited`).
- **Privacy.** Spans hold the route, method, status, and Spring Security's decision spans; no headers, bodies, query strings, redirect addresses, passwords, tokens, codes, or e-mail addresses. Log lines name none of them either.
- **Outages.** Spans that cannot be exported are dropped with a warning; sign-in is unaffected.
