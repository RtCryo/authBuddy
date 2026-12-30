# Spec Delta

## MODIFIED Requirements

### Requirement: Sign-in, registration, and token metrics are bounded
`auth-service` SHALL expose `authbuddy_signin_attempts_total` with an `outcome` label limited to `success`, `invalid_credentials`, and `rate_limited`; `authbuddy_registrations_total` with an `outcome` label limited to `success`, `rejected`, and `disabled`; and `authbuddy_tokens_issued_total`. A sign-in or registration refused because of its origin SHALL NOT be counted by either of the first two. No metric SHALL carry an account identifier, e-mail address, client address, or other unbounded label value.

#### Scenario: Successful and failed sign-in
- **WHEN** an account signs in with the right password and then with a wrong one
- **THEN** `authbuddy_signin_attempts_total{outcome="success"}` and `{outcome="invalid_credentials"}` each increase by one, and `authbuddy_tokens_issued_total` does not change

#### Scenario: Rate limited sign-in
- **WHEN** the attempt limiter rejects a sign-in
- **THEN** `authbuddy_signin_attempts_total{outcome="rate_limited"}` increases by one

#### Scenario: Registration disabled
- **WHEN** a client registers while registration is disabled
- **THEN** `authbuddy_registrations_total{outcome="disabled"}` increases by one

#### Scenario: Many accounts
- **WHEN** many different accounts sign in and register
- **THEN** the number of `authbuddy_*` series does not grow and no series carries personal data

#### Scenario: Refused origin
- **WHEN** a sign-in or registration arrives without the auth host's origin
- **THEN** no `authbuddy_*` counter changes
