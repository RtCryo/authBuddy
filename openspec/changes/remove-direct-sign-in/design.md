# Design

## Context

[`add-sign-in-service`](../archive/2026-12-30-add-sign-in-service/design.md) lets the `Origin` header decide whether `login` and `register` start a session or return a token (its decision 4). Moved products no longer forward these paths.

## Goals / Non-Goals

**Goals:** no way remains to get a token for a password alone.

**Non-Goals:** revoking tokens that were issued before the update.

## Decisions

### 1. Refuse before checking the password

A request without the auth host's origin gets 403 before the attempt limit and the password check. It can neither test passwords nor use up the attempts of an account. It is not counted as a sign-in attempt.

*Alternative:* accept such requests and return `{ email }`. Rejected: this would still tell whether a password is right, without any use for it.

The header can be forged outside a browser. That is no loss: such a client could also use the sign-in page's request, and it gets a session cookie but no token.

### 2. The lifetime is no setting any more

The contract allows at most 15 minutes, and a shorter time has no use here. A setting that may only be lowered would need validation and documentation for nobody.

### 3. Tokens from before the update expire by themselves

A token issued shortly before the update stays valid for up to 24 hours. The products have already removed theirs from the browser's storage. The operator can end all of them at once by changing the signing key without keeping the previous one; `docs/ARCHITECTURE.md` describes this.

### 4. One history entry for both forms within an authorization

The link from signing in to creating an account adds a history entry. After success the callback replaces only the page of the form, so Back leads to the other form, which sends the signed-in browser to the callback again. Within an authorization the links between the two pages therefore replace the entry. Back from either form then leaves authBuddy, as it does from the sign-in page; each page still links to the other. Without an authorization the links add an entry as before, so Back works as usual for someone who opened the auth host.

## Risks / Trade-offs

- [A product was forgotten or set back] → Its form then shows an error for every attempt. The first task checks the running versions of all products.
- [A page opened before the product moved still has its old form] → Signing in there fails until the page is reloaded.

## Migration Plan

1. Check that the three products run versions with `adopt-single-sign-on`.
2. Set the new `AUTHBUDDY_VERSION` and run `homebuddy up`.

**Rollback:** set the previous version, before setting back any product. No data changes. `docs/ARCHITECTURE.md` holds the upgrade notes.
