# Spec Delta

## MODIFIED Requirements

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
