# Tasks

## 1. Prerequisites

- [x] 1.1 Confirm that `adopt-single-sign-on` of all three products is archived, released, and set in the installation, then create the branch `remove-direct-sign-in` from the updated `main`. Verify with a request to `/api/auth/login` on each product's host that it answers 404, and that the requirements modified here match `openspec/specs/` apart from this change's edits.
  The orchestrator confirmed the installation: the three products run 3.0.0 with one sign-in, and `login` and `register` answer 404 on each product host.

## 2. auth-service

- [x] 2.1 Refuse `login` and `register` without the auth host's origin by design decision 1, and remove the token from their answers. Verify with endpoint tests: correct and wrong credentials with a product's origin, no origin, and the auth host's; no metric for a refused origin; and that the attempts of an account are not used up.
- [x] 2.2 Remove `JWT_EXPIRATION_MS` and `token-expiration-ms` from code, `application.yml`, `docker-compose.yml`, and `.env.example`. Verify with a test that a token lives for 15 minutes while the variable is set to 24 hours.
- [x] 2.3 Rewrite tests that obtain a token through `login` so that they use the flow of `single-sign-on`. Verify that no test helper can still get a token for a password.

## 3. Documentation

- [x] 3.1 Update endpoints, tokens, key rotation (wait 24 hours once after this update, 15 minutes from then on), and ending all tokens in `docs/ARCHITECTURE.md`, and the check in `docs/MIGRATION.md`. Verify that a search for `JWT_EXPIRATION_MS` finds only the changelog and archived changes.
  Also expected: this change, the upgrade note in `docs/ARCHITECTURE.md`, the test that sets the variable, the scenario in `openspec/specs/single-sign-on/`, and a local `.env`.

- [x] 3.2 Remove the sentence about the products' own forms from the overview, and keep one history entry for both forms within an authorization (design decision 4). Verify with UI tests, including Back at the auth host opened directly.

## 4. Completion

- [x] 4.1 Run `./mvnw verify` in `auth-service/` (needs Docker; ask first) and `openspec validate remove-direct-sign-in --strict`. Verify that both pass.
- [ ] 4.2 With the owner's consent, run the version in the local stack. Verify that no endpoint on any host returns a token for a password and that all three products sign in, renew, and sign out.
  Open on purpose: the orchestrator checks this in the installation after the release.
- [x] 4.3 Archive the change, then open the pull request with a title that marks the breaking change (`feat!:`).
