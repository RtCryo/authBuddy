# authBuddy UI instructions

Follow [DESIGN_SYSTEM.md](DESIGN_SYSTEM.md), which links to calendarBuddy's reference, and the root [homeBuddy UI family contract](../../openspec/specs/homebuddy-ui-family/spec.md). A shared token, size, or pattern is changed in calendarBuddy's reference first; record a deviation here with its reason.

- Never show text from the address. The product's name comes from the fixed list in `src/products.ts`.
- Never put an email or a password into an address, and never store one in the browser.
- Every control needs a visible label or accessible name, keyboard focus, and a narrow layout. Links in text are underlined.
- `nginx.conf` forwards exactly five paths of auth-service. A new one needs a change of the capability `compose-deployment`.
- Run `npm run lint`, `npm test`, and `npm run build`.
