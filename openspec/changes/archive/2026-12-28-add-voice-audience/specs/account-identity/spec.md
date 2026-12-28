# Spec Delta

## MODIFIED Requirements

### Requirement: Accounts sign in and receive tokens valid for all homeBuddy services
`POST /auth/login` SHALL return `{ token, email }` for correct credentials and 401 otherwise without revealing which part was wrong. Tokens SHALL conform to the root `homebuddy-identity-contract`: RS256 JWTs with a key id, issuer `homebuddy-auth`, the account UUID as subject, the email, audiences `finanzbuddy`, `calendarbuddy`, and `voicebuddy`, and a configurable expiry. Repeated failed attempts SHALL be rate limited with 429.

#### Scenario: Sign in
- **WHEN** an account signs in with correct credentials
- **THEN** the returned token is accepted by finanzBuddy, calendarBuddy, and voiceBuddy

#### Scenario: Wrong password
- **WHEN** a sign-in uses a wrong password or unknown email
- **THEN** the system returns 401 with the same response for both cases

#### Scenario: Too many attempts
- **WHEN** more than the configured number of sign-in attempts arrive for one email within a minute
- **THEN** further attempts return 429 until the window passes
