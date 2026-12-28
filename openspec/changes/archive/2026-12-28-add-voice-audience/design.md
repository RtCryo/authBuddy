# Design

## Context

The issued audiences are a configuration property with a default in `AuthProperties`; no deployment overrides it. Each identity network is created by the root bootstrap with a fixed subnet.

## Goals / Non-Goals

**Goals:** add one audience and one network membership.

**Non-Goals:** per-account audiences, roles, or token changes of any other kind.

## Decisions

- Add `voicebuddy` to the default audiences instead of setting it in Compose, so that host runs, tests, and the stack issue the same tokens.
- Join `voicebuddy-identity` with the alias `auth`, like the existing identity networks, so that voiceBuddy uses the same JWKS URI and `/api/auth/` upstream as every product.

## Risks / Trade-offs

- [Starting this version without the new root bootstrap fails on the missing network] → Merge and deploy together with the root change.
