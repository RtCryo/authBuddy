# authBuddy UI

React application for signing in to homeBuddy at `auth.<HOMEBUDDY_DOMAIN>` and `auth.localhost`: `/sign-in`, `/register`, and the overview `/` with sign-out. See the [service architecture](../docs/ARCHITECTURE.md) and the [design system](DESIGN_SYSTEM.md).

The development server shows the pages but cannot sign in, because auth-service accepts only the origin of the auth host. Use `scripts/homebuddy.sh up --build` in the root workspace for that.
