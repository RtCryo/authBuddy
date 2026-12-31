# Changelog

## [3.0.0](https://github.com/RtCryo/authBuddy/compare/v2.2.0...v3.0.0) (2026-12-30)


### ⚠ BREAKING CHANGES

* POST /auth/login and POST /auth/register accept requests from authBuddy's own pages only and never return a token; other requests get 403. The setting JWT_EXPIRATION_MS is removed, and every token lives for 15 minutes. Before updating, finanzBuddy, calendarBuddy, and voiceBuddy 3.0.0 or later must run in the installation.

### Features

* stop returning tokens for a password ([#30](https://github.com/RtCryo/authBuddy/issues/30)) ([6cb756c](https://github.com/RtCryo/authBuddy/commit/6cb756cbf825130c6dee68fb449f6ffd771fdd82))

## [2.2.0](https://github.com/RtCryo/authBuddy/compare/v2.1.0...v2.2.0) (2026-12-30)


### Features

* add single sign-on and the homeBuddy sign-in pages ([#27](https://github.com/RtCryo/authBuddy/issues/27)) ([72914df](https://github.com/RtCryo/authBuddy/commit/72914df38f6ad27eea3f63b4b2916de205729b46))

## [2.1.0](https://github.com/RtCryo/authBuddy/compare/v2.0.0...v2.1.0) (2026-12-28)


### Features

* issue the voicebuddy audience ([#23](https://github.com/RtCryo/authBuddy/issues/23)) ([c2dbf1f](https://github.com/RtCryo/authBuddy/commit/c2dbf1f2ecc14f0869409d5376597635a05daae4))


### Bug fixes

* **deps:** update dependency org.springframework.boot:spring-boot-starter-parent to v4.2.1 ([#22](https://github.com/RtCryo/authBuddy/issues/22)) ([64de7a4](https://github.com/RtCryo/authBuddy/commit/64de7a43ff8351a80e7488ff4f4ac02fe5a328d4))

## [2.0.0](https://github.com/RtCryo/authBuddy/compare/v1.0.0...v2.0.0) (2026-12-05)


### ⚠ BREAKING CHANGES

* **deploy:** join the central homeBuddy stack ([#19](https://github.com/RtCryo/authBuddy/issues/19))

### Features

* **auth-service:** export traces to the homeBuddy collector ([#13](https://github.com/RtCryo/authBuddy/issues/13)) ([6168b70](https://github.com/RtCryo/authBuddy/commit/6168b7095c6b4b93c73cf6800d4bb3d641ed9ed8))
* **deploy:** join the central homeBuddy stack ([#19](https://github.com/RtCryo/authBuddy/issues/19)) ([11649ef](https://github.com/RtCryo/authBuddy/commit/11649ef0f978171b09e3a6781b7b82c7dac10c70))


### Bug fixes

* **deps:** update dependency org.springframework.boot:spring-boot-starter-parent to v4.2.0 ([#15](https://github.com/RtCryo/authBuddy/issues/15)) ([88206c1](https://github.com/RtCryo/authBuddy/commit/88206c1fe2967aa9bb4745eb63c7a1d3f031a914))

## 1.0.0 (2026-11-15)


### Continuous integration

* adopt the homeBuddy delivery contract ([#6](https://github.com/RtCryo/authBuddy/issues/6)) ([e70ee05](https://github.com/RtCryo/authBuddy/commit/e70ee05d1cf0c08bf5e5cf3a5860c65575900b7d))

## Changelog
