# Spec Delta

## MODIFIED Requirements

### Requirement: auth-service network membership
`authbuddy-postgres` SHALL join only `authbuddy-backend`, with the alias `postgres`. `authbuddy-auth-service` SHALL join `authbuddy-backend`, the external identity networks `finanzbuddy-identity`, `calendarbuddy-identity`, and `voicebuddy-identity` with the alias `auth`, and the external network `authbuddy-metrics`. It SHALL NOT join `homebuddy-edge`, `homebuddy-ingress`, or any other product network. Startup SHALL fail with a message naming a missing external network.

#### Scenario: A product API fetches the signing keys
- **WHEN** `calendarbuddy-calendar-api` requests `http://auth:8080/.well-known/jwks.json`
- **THEN** the request reaches `authbuddy-auth-service` over `calendarbuddy-identity` and receives the published keys

#### Scenario: voiceBuddy reaches the identity service
- **WHEN** `voicebuddy-app` requests `http://auth:8080/.well-known/jwks.json`
- **THEN** the request reaches `authbuddy-auth-service` over `voicebuddy-identity`

#### Scenario: A product UI cannot reach the database
- **WHEN** a process in `calendarbuddy-ui` resolves `postgres`
- **THEN** the name does not resolve, because the UI is not a member of `authbuddy-backend`

#### Scenario: Prometheus scrapes auth-service
- **WHEN** the central Prometheus connects to `authbuddy-auth-service:8080`
- **THEN** the connection succeeds over `authbuddy-metrics`
