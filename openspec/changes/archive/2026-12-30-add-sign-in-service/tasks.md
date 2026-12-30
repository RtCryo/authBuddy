# Tasks

Sections 2 and 3 can run before calendarBuddy's reference is merged; section 4 needs it.

## 1. Preparation

- [x] 1.1 Create the branch `add-sign-in-service` from the updated `main`. Verify that the requirements modified here still match `openspec/specs/` apart from this change's edits, and that root task 2.2 (`HOMEBUDDY_DOMAIN` reaches the included Compose file) is done.

## 2. Sessions, codes, and renewal

- [x] 2.1 Add the three tables as a Liquibase changeset with a rollback, and the entities. Verify with the migration tests, forward and back, and that the present version starts with the new tables.
- [x] 2.2 Add clients, bases, and origins from `HOMEBUDDY_DOMAIN` by design decision 2. Verify with unit tests: all six callbacks, near misses in host, port, scheme, path, and query, and a start with an invalid domain.
- [x] 2.3 Start a session for `login` and `register` with the auth host's origin (design decision 4). Verify with endpoint tests: cookie attributes, no token in the answer, replacement of an earlier session, limits and metrics as before, and unchanged answers for a product's origin and for no origin.
- [x] 2.4 Implement `GET /auth/authorize` and `GET /auth/session`. Verify every scenario of "The authorization endpoint issues codes", and that `session` does not extend the sign-in.
- [x] 2.5 Implement `POST /auth/token`. Verify every scenario of the exchange requirement, including two parallel requests against PostgreSQL.
- [x] 2.6 Implement `POST /auth/refresh`. Verify every scenario of the renewal requirement, ten parallel requests, and, with a simulated clock, the limits of 30 and 90 days and the hourly recording of the last use.
- [x] 2.7 Implement `POST /auth/logout` for products and the auth host. Verify that renewals and unused codes end, other sessions stay, and a renewal running at the same time cannot revive the session.
- [x] 2.8 Open exactly the new paths in `SecurityConfig`, and check the origin in one place. Verify with a test for each endpoint: missing, foreign, and another product's origin, no CORS headers, and `Cache-Control: no-store`.
- [x] 2.9 Add the hourly cleanup, only in server mode. Verify with a simulated clock what is deleted and what stays, and that the import command does not start it.

## 3. Observability

- [x] 3.1 Add the metrics. Verify in `AuthMetricsTests` every label value and that a server error is not counted as refused.
- [x] 3.2 Keep credentials, query strings, and redirect addresses out of spans, logs, and error answers. Verify in `TracingTests` and with captured log output for a complete flow and for each refusal.

## 4. Pages

- [x] 4.1 Create `ui/` with the tools and versions of calendarBuddy's UI, the slate palette, and `DESIGN_SYSTEM.md`. Verify that lint, tests, and build pass and that the contrasts of design decision 7 are confirmed by calculation.
- [x] 4.2 Build signing in and creating an account. Verify with tests every scenario of the first two requirements of `sign-in-ui`, including passwords of 7 and 73 bytes and 429 with and without `Retry-After`.
- [x] 4.3 Build the overview and the page for an authorization that is not valid or gets no answer. Verify with tests: both bases, signing out, a failed sign-out, no session, and that trying again keeps the authorization.
- [x] 4.4 Write `nginx.conf` and `Dockerfile`. Verify with a running container that only the five paths are forwarded, that `Origin`, cookies, and the client address arrive, that a refused authorization shows the page with status 400, and that without auth-service the pages load and an authorization shows the page instead of nginx's own error.

## 5. Deployment and delivery

- [x] 5.1 Add `authbuddy-ui`, the network `authbuddy-identity`, and `HOMEBUDDY_DOMAIN` to `docker-compose.yml`. Verify with `docker compose config` and the root hardening check.
- [x] 5.2 Add `ui` to the CI and release workflows, and to the filters. Verify that `ci` runs the new job for a change in `ui/` and skips it for one in `docs/`, and that the release matrix names both images.
- [x] 5.3 Update `AGENTS.md`, `openspec/config.yaml`, `docs/ARCHITECTURE.md` (components, endpoints, tables, sessions, networks, metrics), and `docs/README.md`. Verify that no text says that authBuddy has no UI and that all links resolve.

## 6. Completion

- [x] 6.1 Run `./mvnw verify` in `auth-service/` (needs Docker; ask first), lint, tests, and build in `ui/`, and `openspec validate add-sign-in-service --strict`. Verify that all pass.
- [x] 6.2 Review the change for security with the scenarios of the root capability `homebuddy-single-sign-on` as a checklist. Verify that each one that concerns authBuddy has a test, and that open findings are fixed or accepted by the owner.
- [x] 6.3 With the owner's consent, start the local stack with the root branch. Verify that signing in at the auth host works under both bases and at 360 and 1440 px, that no accessibility violation is reported, and that all three products still sign in with their own forms.
- [x] 6.4 Archive the change, then open the pull request, to be merged together with the root part.
