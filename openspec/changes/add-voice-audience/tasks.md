# Tasks

## 1. Audience

- [x] 1.1 Add `voicebuddy` to the default audiences in `AuthProperties` and update the tests that assert the audiences. Verify with `./mvnw verify` in `auth-service/`.

## 2. Deployment and documentation

- [x] 2.1 Join `authbuddy-auth-service` to the external network `voicebuddy-identity` with the alias `auth` in `docker-compose.yml`. Verify with `docker compose config` in the root workspace once the root change includes the network.
- [x] 2.2 Update `docs/ARCHITECTURE.md` with the audience and the network. Verify that it matches `docker-compose.yml`.
