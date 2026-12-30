# Proposal

## Why

authBuddy checks a password and returns a token, but does not remember that somebody is signed in. Every product therefore has its own form and asks again. The root change [`add-single-sign-on`](../../../../openspec/changes/add-single-sign-on/proposal.md) defines one sign-in for all products; authBuddy has to provide it.

## What Changes

- **Sessions.** authBuddy remembers a browser's sign-in for 30 days without use and at most 90 days, and ends it on request.
- **Codes and renewal.** Products get their first token for an authorization code with PKCE and renew it through a cookie on their own host. These tokens live for 15 minutes.
- **Pages.** A new container `authbuddy-ui` serves signing in, creating an account, and an overview with links to the products and sign-out, in the neutral slate palette.
- **Mixed operation.** `POST /auth/login` and `POST /auth/register` keep returning tokens to products that have not moved yet. For authBuddy's own pages they start a session and return no token.
- **Operation.** Three new tables, metrics for exchanges, renewals, and ended sessions, a second released image, and the network `authbuddy-identity`.

## Capabilities

### New Capabilities

- `single-sign-on`: endpoints and rules for authorization, exchange, renewal, sessions, sign-out, and their storage.
- `sign-in-ui`: the pages at the auth host.

### Modified Capabilities

- `account-identity`: registering and signing in at the auth host start a session.
- `compose-deployment`: the container `authbuddy-ui`, the network `authbuddy-identity`, and the domain.
- `delivery`: the component `ui` and its image.
- `auth-metrics`: metrics of the new operations.
- `auth-tracing`: codes, verifiers, and cookies are never recorded.

## Impact

- **auth-service:** new package for sign-in sessions, a Liquibase changeset, `SecurityConfig`, `AuthProperties`, `AuthController`, `TokenService`, `AuthMetrics`.
- **New folder `ui/`:** React application, `nginx.conf`, `Dockerfile`, `DESIGN_SYSTEM.md`.
- **Repository:** `docker-compose.yml`, CI and release workflows, `AGENTS.md` and `openspec/config.yaml`, which say today that there is no UI, and `docs/`.
- **Order:** released together with the root part, which creates the network, the `auth.` routes, and the rate limits. The design follows calendarBuddy's reference from [`publish-shared-ui-reference`](../../../../calendarBuddy/openspec/changes/archive/2026-12-30-publish-shared-ui-reference/proposal.md), which should be merged before the pages are built; the server part does not wait for it.
- **Followed by:** `adopt-single-sign-on` in the products, then [`remove-direct-sign-in`](../remove-direct-sign-in/proposal.md).
- **Products:** nothing changes for them until they move.
