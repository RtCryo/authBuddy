# Proposal

## Why

The root change [`add-homebuddy-voice`](../../../../../openspec/changes/archive/2026-12-28-add-homebuddy-voice/proposal.md) adds voiceBuddy, a new homeBuddy service. Per root capability `homebuddy-identity-contract`, a new service receives its audience from authBuddy and reaches authBuddy over its own identity network.

## What Changes

- Issued tokens carry the audience `voicebuddy` in addition to `finanzbuddy` and `calendarbuddy`.
- `authbuddy-auth-service` joins `voicebuddy-identity` with the alias `auth`.
- Documentation names voiceBuddy as a consumer.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `account-identity`: tokens include the audience `voicebuddy`.
- `compose-deployment`: membership in `voicebuddy-identity`.

## Impact

- `AuthProperties` (default audiences), its tests, `docker-compose.yml`, `docs/ARCHITECTURE.md`.
- No database, API, or configuration variable changes. Existing tokens stay valid for finanzBuddy and calendarBuddy; users sign in again once to use voice control.
- Release order: the Compose change needs the network that the new root bootstrap creates, so it is merged together with the root and calendarBuddy changes.
