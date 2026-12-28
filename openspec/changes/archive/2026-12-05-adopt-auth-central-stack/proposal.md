# Proposal

## Why

homeBuddy moves to one central Compose project (root change [`add-homebuddy-central-stack`](https://github.com/RtCryo/homeBuddy/blob/main/openspec/changes/archive/2026-12-05-add-homebuddy-central-stack/proposal.md)). authBuddy's own stack still joins the shared `homebuddy` network, publishes host ports through its override file, and names its services by short keys. The central stack needs authBuddy's containers on internal networks only, with container-name service keys and the shared hardening baseline, so that the identity service is reachable only by the product APIs and UIs that need it.

## What Changes

- authBuddy's `docker-compose.yml` becomes a service file that the root Compose file includes. Its service keys become the container names `authbuddy-postgres` and `authbuddy-auth-service`.
- `auth-service` leaves the `homebuddy` network. It joins `finanzbuddy-identity` and `calendarbuddy-identity` with the alias `auth`, the internal backend network `authbuddy-backend` with PostgreSQL, and `authbuddy-metrics`.
- Every container meets the hardening baseline of `homebuddy-container-hardening`: a non-root user, a read-only root file system with named writable paths, dropped capabilities, and memory and process limits.
- `docker-compose.override.yml` is removed. Its host ports are dropped, and local builds move to the root build mode.
- `.env.example` marks `POSTGRES_PASSWORD` as `@generate`, and no longer ships a working database password for host runs.
- **BREAKING**: authBuddy no longer starts from its own folder. It starts through the root workspace, and `auth-service` no longer answers on the `homebuddy` network.

## Capabilities

### New Capabilities

- None.

### Modified Capabilities

- `compose-deployment`: the stack becomes a service of the central stack, with container-name keys, identity and backend networks, the hardening baseline, `@generate` secrets, and without the override file.

## Impact

- `docker-compose.yml`, `docker-compose.override.yml` (removed), `.env.example`, deployment documentation in `README.md` and `docs/ARCHITECTURE.md`.
- No change to the API, token format, JWKS contract, or database schema.
- Depends on the root bootstrap, shared networks, and build file of `add-homebuddy-central-stack`. The root capabilities `homebuddy-stack`, `homebuddy-container-hardening`, and `homebuddy-deployment` are referenced, not restated.
