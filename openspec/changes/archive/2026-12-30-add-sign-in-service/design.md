# Design

## Context

The flow, cookies, lifetimes, and the separate container are decided in the root [design](../../../../../openspec/changes/add-single-sign-on/design.md) and not repeated. This document covers what authBuddy decides itself.

auth-service is stateless today: Spring Security permits four paths and denies everything else, `Clock` is injected, and `AttemptLimiter` counts by address and email. The products' nginx passes the `Origin` header on; voiceBuddy's server does not.

## Goals / Non-Goals

**Goals:** a small, completely tested implementation of the root contract; products that have not moved notice nothing.

**Non-Goals:** a general OAuth server, configurable clients, signing in from a Vite development server, and a list of sessions for the user.

## Decisions

### 1. Own controllers instead of Spring Authorization Server

The root design leaves this choice open. Codes with PKCE for three fixed clients are a small part; the renewal per host, the `Origin` check, and the common sign-out would have to be built beside the framework and against its session model. Own code of a few classes is easier to check against the contract. Random values come from `SecureRandom` (32 bytes, Base64url), and comparisons run on SHA-256 hashes.

### 2. Clients are part of the code

| Client | Host label | Name shown |
|---|---|---|
| `finanzbuddy` | `finanz` | finanzBuddy |
| `calendarbuddy` | `calendar` | calendarBuddy |
| `voicebuddy` | `voice` | voiceBuddy |

Together with the bases `HOMEBUDDY_DOMAIN` and `localhost`, this gives six origins `https://<label>.<base>` and callbacks `<origin>/auth/callback`, compared as whole strings. A new product needs a root change for its audience anyway. The service does not start when `HOMEBUDDY_DOMAIN` is not a valid host name.

### 3. Endpoints

| Endpoint | Allowed origin | Success | Refusal |
|---|---|---|---|
| `GET /auth/authorize` | navigation at the auth host | 303 to the callback or to `/sign-in` | 400, no redirect |
| `POST /auth/token` | the client's | 200 token, sets the renewal cookie | 400 |
| `POST /auth/refresh` | the client's | 200 token | 401 |
| `POST /auth/logout` | the client's or the auth host | 204, removes the cookie | 403 for another origin |
| `GET /auth/session` | auth host | 200 `{ email }` | 401 |

Exchange and renewal return `{ token, email, accountId, expiresInSeconds }`. `expiresInSeconds` spares the browser a comparison with its own clock, which may be wrong. `accountId` lets a page notice that another account has signed in meanwhile. Every response carries `Cache-Control: no-store`.

A wrong origin gets 403, not 401, because a product must take only a real refusal of the renewal as "signed out".

### 4. The origin decides what login and register return

A request with the auth host's `Origin` starts a session and gets `{ email }`. Any other request gets the token as before. So no second pair of endpoints is needed, and the later change only removes the second branch. The attempt limit, metrics, and log lines are the same for both.

If the browser already has a session, it is ended when the new one starts. Otherwise products of the previous account would keep running after another member of the family has signed in.

### 5. Tables

| Table | Columns |
|---|---|
| `sign_in_sessions` | `id`, `token_hash` (unique), `account_id`, `base`, `created_at`, `last_used_at` |
| `authorization_codes` | `code_hash`, `session_id`, `client`, `redirect_uri`, `code_challenge`, `expires_at`, `used_at`, `renewal_id` |
| `renewals` | `id`, `token_hash` (unique), `session_id`, `client`, `created_at`, `ended_at` |

Codes and renewals are deleted with their session through the foreign key. `base` keeps the group of hosts apart: an authorization for a `localhost` product needs a session from `auth.localhost`.

- **Exchange** marks the code as used with one conditional `UPDATE`, so of two parallel exchanges only one succeeds. A second use sets `ended_at` on the renewal named by `renewal_id`: its cookie no longer renews, but signing out with it still ends the session. A wrong verifier uses up the code.
- **Renewal** reads session and renewal in one transaction and writes `last_used_at` at most once an hour, because ten tabs would otherwise write the same row all day. 30 days are not measured more precisely than that.
- **A repeated sign-in of a product** adds a renewal and leaves older ones of the same session. Two tabs may finish at the same time, and it is not known whose cookie the browser keeps.
- **Cleanup** runs hourly and deletes expired sessions and codes older than one hour. Until then a used code is still recognized. Validity never depends on the cleanup.

A refused renewal does not remove the cookie: another tab may have received a new one a moment before. A request with two renewal cookies does not renew, because a sibling host can set one for the parent domain; signing out ends the session of each.

### 6. Token lifetime

Tokens of the new endpoints always live for 15 minutes; this is a constant, not a setting, because the contract limits it. `JWT_EXPIRATION_MS` applies only to the old responses until they are removed.

### 7. Pages

React with the versions and tools of the other UIs, three routes, and no router state worth keeping:

- `/sign-in` and `/register` keep the query of the authorization. After success they go to `/api/auth/authorize` with the same query, or to `/` without one. The product's name comes from a fixed list by `client_id`; no text from the address is shown.
- `/` shows the email, links to the three products of the same base, and sign-out. Without a session it leads to `/sign-in`.
- A refused authorization keeps its status 400, and nginx answers with the application, which explains that the link is not valid and leads to `/`. When auth-service does not answer (502, 504), the application says so and offers to try again. The page asks `GET /api/auth/session` to tell the two apart: any answer, also 401, means that the service runs.

nginx forwards only `authorize`, `login`, `register`, `session`, and `logout`; every other path under `/api/auth/` gets 404. Exchange and renewal belong to the products' hosts.

The palette, computed with the WCAG formula:

| Token | Value | Pairs |
|---|---|---|
| `--color-primary`, `--color-focus` | `#475569` | 7.58:1 on white, 7.07:1 on the page, 6.63:1 on the soft surface |
| `--color-primary-dark` | `#334155` | 10.35:1 on white, 9.06:1 on the soft surface |
| `--color-page` | `#F6F7F9` | muted text 5.37:1 |
| `--color-primary-soft-surface` | `#EDF0F4` | muted text 5.04:1, control border 3.51:1 |

Slate is close to the muted text color `#59677A`. Links are therefore underlined, and the primary action is a filled button.

## Risks / Trade-offs

- [Own security code] → Few classes, one test for each scenario of the root contract, and a security review before the release.
- [`authbuddy_tokens_issued_total` rises with every renewal, so its panel looks different] → The root change adapts the dashboard; signing in has its own metric.
- [An address passed on by a proxy is wrong and all clients share one limit] → As today; the new container joins an identity network inside the trusted range.
- [A lost database signs everybody out] → Acceptable; they enter the password again.
- [Another host under the same domain can plant a renewal cookie in a browser that has none] → Accepted by the owner on 2026-12-30, with the reasons in the risks of the root change `add-single-sign-on`. The cookie keeps its name and the path `/api/auth/`.

## Migration Plan

1. Merge together with the root part and run `homebuddy up`. The new tables are additions.
2. Check signing in at the auth host while all products still use their own forms.

**Rollback:** set the previous version and remove the service from the Compose file by going back to the previous commit. The older image runs with the additional tables.
