# Spec Delta

## ADDED Requirements

### Requirement: Session metrics are bounded
`auth-service` SHALL expose `authbuddy_code_exchanges_total` and `authbuddy_renewals_total`, each with an `outcome` label limited to `success` and `refused`, and `authbuddy_sessions_ended_total` with a `reason` label limited to `signed_out`, `replaced`, and `expired`. A request refused because of its origin SHALL count as `refused`. No label SHALL carry a client address, account, or other unbounded value.

#### Scenario: Use and sign out
- **WHEN** a product exchanges a code, renews twice, and signs out
- **THEN** exchanges with `success` rise by one, renewals with `success` by two, ended sessions with `signed_out` by one, and `authbuddy_tokens_issued_total` by three

#### Scenario: Server error during a renewal
- **WHEN** a renewal fails because the database is unavailable
- **THEN** it is not counted as `refused`
