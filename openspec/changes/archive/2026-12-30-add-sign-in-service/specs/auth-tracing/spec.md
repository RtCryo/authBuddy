# Spec Delta

## MODIFIED Requirements

### Requirement: auth-service spans hold no credentials or personal data
Spans of `auth-service` SHALL NOT contain passwords, password hashes, tokens, signing keys, session identifiers, renewal credentials, authorization codes, PKCE verifiers, query strings, redirect addresses, `Authorization` or cookie headers, request or response bodies, or e-mail addresses. Span names SHALL use route templates.

#### Scenario: Search traces for credentials
- **WHEN** an operator signs in with a known test password and e-mail address and searches the stored spans for them and for the issued token
- **THEN** none is found

#### Scenario: Search traces after single sign-on
- **WHEN** an operator signs in through a product, renews, and signs out, and searches spans and log lines for the cookies, the code, and the verifier
- **THEN** none is found
