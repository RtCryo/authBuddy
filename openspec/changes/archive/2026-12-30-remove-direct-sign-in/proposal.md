# Proposal

## Why

While the products move to single sign-on, `POST /auth/login` and `POST /auth/register` still return a 24-hour token for a password. Once every product uses the new flow, this path has no user left and undermines two rules of the root change [`add-single-sign-on`](../../../../../openspec/changes/add-single-sign-on/proposal.md): tokens live for at most 15 minutes, and signing out ends them everywhere.

## What Changes

- **BREAKING:** both endpoints accept only requests from authBuddy's own pages and never return a token. Other requests get 403.
- **BREAKING:** the setting `JWT_EXPIRATION_MS` is removed. Every token lives for 15 minutes.
- The pages no longer mention products with their own sign-in form.
- Within an authorization, the links between signing in and creating an account replace the history entry.
- Accounts, sessions, and the products do not change.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `account-identity`: registering and signing in never return a token.
- `auth-metrics`: signing in issues no token, and refused origins are not counted.
- `sign-in-ui`: Back after success does not return to the other form of an authorization.

## Impact

- **auth-service:** `AuthController`, `AuthResponse`, `TokenService`, `AuthProperties`, `application.yml`, and tests.
- **ui:** the overview's sign-out hint and the links between the two forms.
- **Configuration:** `docker-compose.yml` and `.env.example`. A leftover `JWT_EXPIRATION_MS` in an existing `.env` has no effect.
- **Documentation:** `docs/ARCHITECTURE.md` and `docs/MIGRATION.md`, whose check signs in with `curl` today.
- **Order:** last step. It is released only after `adopt-single-sign-on` of calendarBuddy, finanzBuddy, and voiceBuddy runs in the installation.
- **Release:** a new major version.
- **Rollback of a product** to a version with its own form needs the previous authBuddy version first.
