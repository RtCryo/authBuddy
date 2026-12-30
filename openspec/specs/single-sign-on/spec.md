# single-sign-on Specification

## Purpose
Defines how authBuddy implements the root capability `homebuddy-single-sign-on`: authorization, exchange, renewal, sessions, sign-out, and storage.

## Requirements

### Requirement: Products and their callback addresses are fixed
auth-service SHALL know exactly the clients `finanzbuddy`, `calendarbuddy`, and `voicebuddy`, with the origins `https://finanz.<base>`, `https://calendar.<base>`, and `https://voice.<base>`, where `<base>` is `HOMEBUDDY_DOMAIN` or `localhost`. The callback address of a client SHALL be `/auth/callback` on its origin and SHALL be compared as a whole. auth-service SHALL refuse to start when `HOMEBUDDY_DOMAIN` is not a valid host name.

#### Scenario: Similar address
- **WHEN** an authorization names `https://calendar.<HOMEBUDDY_DOMAIN>.example.com/auth/callback`, another port, `http`, or an additional path or query
- **THEN** it is refused

#### Scenario: Invalid domain
- **WHEN** `HOMEBUDDY_DOMAIN` is `https://buddy.home.arpa/`
- **THEN** the service does not start and names the setting

### Requirement: The authorization endpoint issues codes
`GET /auth/authorize` SHALL accept `client_id`, `redirect_uri`, `state`, `code_challenge`, and `code_challenge_method=S256`. With a session of the same base it SHALL redirect to the callback with the code and the unchanged `state` in the URL fragment. Without one it SHALL redirect to the sign-in page and keep the parameters. When a parameter is missing or not valid, it SHALL answer 400 without a redirect and without a code.

#### Scenario: Signed in
- **WHEN** a browser with a session opens a valid authorization of calendarBuddy
- **THEN** it is redirected to calendarBuddy's callback with code and `state` after `#`

#### Scenario: Not signed in
- **WHEN** a browser without a session opens it
- **THEN** it is redirected to the sign-in page, and after signing in the same authorization succeeds

#### Scenario: Plain challenge
- **WHEN** the challenge method is `plain` or missing
- **THEN** the answer is 400

#### Scenario: Other group of hosts
- **WHEN** a browser with a session at `auth.localhost` asks there for a callback under `HOMEBUDDY_DOMAIN`
- **THEN** the answer is 400

### Requirement: A code is exchanged once for a token and a renewal cookie
`POST /auth/token` SHALL accept JSON with `clientId`, `code`, `codeVerifier`, and `redirectUri`. For a valid code it SHALL return `{ token, email, accountId, expiresInSeconds }` and set the cookie `__Secure-homebuddy-renewal` with `HttpOnly`, `Secure`, `SameSite=Strict`, `Path=/api/auth/`, no `Domain`, and an expiry at the end of the session's 90 days. Every other request from an allowed origin SHALL get 400 with one and the same answer, whatever the reason, and SHALL use up the code it names. A second use SHALL end the renewal that the first one created.

#### Scenario: Two exchanges at the same time
- **WHEN** the same code is presented twice in parallel
- **THEN** at most one request receives a token, and the renewal cookie issued for it no longer works

#### Scenario: Expired code
- **WHEN** a code is presented 61 seconds after it was issued
- **THEN** the answer is 400

#### Scenario: Wrong verifier, then the right one
- **WHEN** a code is presented with a wrong verifier and then with the right one
- **THEN** both requests are refused

#### Scenario: Code of a session that has ended
- **WHEN** the user signs out between the authorization and the exchange
- **THEN** no token is issued

### Requirement: A renewal returns a new token while the session is active
`POST /auth/refresh` SHALL return the same fields as the exchange for a renewal cookie whose session is active and whose client matches the request's origin. It SHALL leave the cookie's value unchanged. It SHALL answer 401 only when the cookie is missing or unknown or the session has ended, and SHALL NOT remove the cookie then. Tokens from the exchange and the renewal SHALL expire 15 minutes after they were issued, regardless of any setting.

#### Scenario: Parallel renewals
- **WHEN** ten requests with the same cookie arrive at the same time
- **THEN** all ten receive a valid token

#### Scenario: Database unavailable
- **WHEN** the database cannot be reached during a renewal
- **THEN** the answer is a server error and not 401

#### Scenario: Longer lifetime configured
- **WHEN** `JWT_EXPIRATION_MS` is 24 hours
- **THEN** a renewed token still expires after 15 minutes

### Requirement: Sessions end by disuse, by age, and by signing out
A session SHALL be created only by signing in or creating an account at the auth host, with the cookie `__Host-homebuddy-session` (`HttpOnly`, `Secure`, `SameSite=Lax`, `Path=/`). It SHALL end after 30 days without an authorization or renewal, where the last use may be recorded with an inaccuracy of one hour, and 90 days after it was created. Signing in while the browser has a session SHALL end the previous one. `POST /auth/logout` SHALL end the session that the renewal or session cookie belongs to with all its renewals and codes, remove the cookie of that host, and answer 204, also when there is no active session. `GET /auth/session` SHALL tell the auth host's page the email of the active session, or answer 401, and SHALL NOT count as use.

#### Scenario: Limits
- **WHEN** a session was last used 29 days ago, 31 days ago, or was created 91 days ago
- **THEN** only the first one still renews

#### Scenario: Another account signs in
- **WHEN** a second account signs in at the auth host in the same browser
- **THEN** renewals issued for the first account are refused

#### Scenario: Sign out twice
- **WHEN** a browser signs out again with an old cookie
- **THEN** the answer is 204 and other sessions are not affected

#### Scenario: Restart
- **WHEN** auth-service restarts
- **THEN** sessions and renewals still work

### Requirement: Requests that change state name an allowed origin
`POST /auth/token`, `/auth/refresh`, and `/auth/logout` SHALL require an `Origin` header that belongs to the client of the code or cookie; signing out with the session cookie SHALL require the auth host's origin. A missing or other origin SHALL get 403, change nothing, and not use up a code. auth-service SHALL send no CORS headers.

#### Scenario: Missing origin
- **WHEN** a renewal arrives without an `Origin` header
- **THEN** the answer is 403

#### Scenario: Cookie of another product
- **WHEN** finanzBuddy's renewal cookie arrives with calendarBuddy's origin
- **THEN** the answer is 403 and no token is issued

### Requirement: Credentials are stored as hashes and removed after their end
Session identifiers, renewal credentials, and codes SHALL be random values of at least 256 bits and SHALL be stored only as SHA-256 hashes. Expired sessions with everything that belongs to them, and codes, SHALL be deleted at the latest two hours after a session ended or a code expired. Whether a credential is valid SHALL NOT depend on this deletion. Responses with a token, a code, or a cookie SHALL carry `Cache-Control: no-store`.

#### Scenario: Read the tables
- **WHEN** an operator compares the tables with the cookies and codes a browser received
- **THEN** none of the values is found

#### Scenario: Cleanup has not run
- **WHEN** an expired session is still in the table
- **THEN** its renewal is refused
