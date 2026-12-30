# Spec Delta

## RENAMED Requirements

- FROM: `### Requirement: A release publishes the auth-service image`
- TO: `### Requirement: A release publishes the authBuddy images`

## MODIFIED Requirements

### Requirement: authBuddy follows the homeBuddy delivery contract
authBuddy SHALL satisfy the root capability `homebuddy-delivery` (CI baseline, `ci` gate, Conventional Commits, release-please releases, image publication, production on released images) and SHALL NOT restate it. Its deployable components are `auth-service` and `ui`; their images are `ghcr.io/rtcryo/authbuddy-auth-service` and `ghcr.io/rtcryo/authbuddy-ui`. Its CI SHALL, for `auth-service`, check formatting with Spotless and run `./mvnw verify`, SHALL run lint, tests, and the build of `ui`, and SHALL build both images without pushing them.

#### Scenario: Formatting violation
- **WHEN** a pull request changes a Java file in `auth-service` so that `spotless:check` fails
- **THEN** `ci` fails

#### Scenario: Documentation-only pull request
- **WHEN** a pull request changes only files under `docs/`
- **THEN** neither the Maven job nor the UI job runs, and `ci` is reported as successful

### Requirement: A release publishes the authBuddy images
Each authBuddy release SHALL publish `ghcr.io/rtcryo/authbuddy-auth-service` and `ghcr.io/rtcryo/authbuddy-ui` with the tags `X.Y.Z` and `X.Y` as specified by the root capability `homebuddy-delivery`, built from `auth-service/Dockerfile` and `ui/Dockerfile` with the build arguments `VERSION` and `REVISION`.

#### Scenario: authBuddy releases v1.0.0
- **WHEN** the release pull request for `v1.0.0` is merged
- **THEN** both images exist with the tags `1.0.0` and `1.0` and a provenance attestation, and the GitHub Release lists them with their digests
