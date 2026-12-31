# sign-in-ui Specification

## Purpose
Defines authBuddy's pages at the auth host for signing in, creating an account, and signing out.

## Requirements

### Requirement: Users sign in and create accounts on authBuddy's pages
The UI SHALL provide `/sign-in` and `/register` with the shared authentication layout, homeBuddy branding, and the slate palette of the root capability `homebuddy-ui-family`. The pages SHALL say that one account opens all homeBuddy products and SHALL name the product the user came from, chosen from a fixed list. Fields SHALL have persistent labels and work with password managers. Submitting SHALL be possible once per request. After success the browser SHALL continue to the product, or to the overview without one. Both pages SHALL link to each other without losing the product. Within an authorization, following such a link SHALL replace the history entry, so that the browser's Back button after success does not reach the other page and open the product's callback a second time.

#### Scenario: Come from a product
- **WHEN** a user who came from calendarBuddy signs in
- **THEN** the page named calendarBuddy, and calendarBuddy opens at the requested page

#### Scenario: Unknown product in the address
- **WHEN** the address names an unknown client or contains other text
- **THEN** the page shows its general wording and none of that text

#### Scenario: Already signed in
- **WHEN** a signed-in user returns to the sign-in page with the browser's back button
- **THEN** the browser continues to the product or the overview without a form

#### Scenario: Back after creating an account for a product
- **WHEN** a user who came from a product follows the link to create an account, and creates it
- **THEN** no history entry of the sign-in page is left behind the product's callback

#### Scenario: Back at the auth host opened directly
- **WHEN** a visitor who opened the auth host directly follows the link to create an account and goes back
- **THEN** the sign-in page shows again

### Requirement: Failures are explained and keep the email
The pages SHALL show errors as notices that are announced to assistive technology, and SHALL keep the email address. They SHALL distinguish wrong credentials, an existing account, an invalid password length (8 to 72 bytes), passwords that do not match, disabled registration, too many attempts with the time to wait, and authBuddy being unavailable. An authorization that is not valid SHALL lead to a page that says so and offers the overview.

#### Scenario: Wrong password
- **WHEN** a user enters a wrong password
- **THEN** the page says that email or password is wrong, without saying which, and keeps the email

#### Scenario: Too many attempts
- **WHEN** authBuddy or the edge answers 429
- **THEN** the page says when to try again, or "in a minute" if the answer gives no time

#### Scenario: Account exists
- **WHEN** a visitor registers an existing email
- **THEN** the page says so and links to signing in with the email filled in

#### Scenario: Link with a foreign callback
- **WHEN** a user opens an authorization with a callback address that is not registered
- **THEN** a page explains that the link is not valid, and no other site is opened

### Requirement: The auth host shows an overview when opened directly
For a signed-in user, `/` SHALL show the email, links to finanzBuddy, calendarBuddy, and voiceBuddy on hosts of the same base, and a button to sign out of all products in this browser. It SHALL say that products already open follow within 15 minutes and that other devices stay signed in. Without a session it SHALL lead to the sign-in page. When signing out fails, it SHALL say that the user is still signed in.

#### Scenario: Open from localhost
- **WHEN** a signed-in user opens `https://auth.localhost`
- **THEN** the links lead to `finanz.localhost`, `calendar.localhost`, and `voice.localhost`

#### Scenario: Sign out
- **WHEN** the user signs out here
- **THEN** the sign-in page opens with a message that signing out succeeded

### Requirement: The pages are accessible and have their own design-system reference
The pages SHALL work by keyboard, at 360 px and 1440 px, and with reduced motion. authBuddy SHALL keep a design-system reference that links to calendarBuddy's, records the slate palette with its contrasts, and lists every deviation. Links in text SHALL be recognizable without their color.

#### Scenario: Keyboard only
- **WHEN** a user signs in without a pointer
- **THEN** every field, link, and button can be reached in a logical order with a visible focus, and focus moves to an error when one appears
