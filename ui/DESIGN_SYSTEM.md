# authBuddy UI design system

The shared reference is part 1 of [calendarBuddy's design system](../../calendarBuddy/ui/DESIGN_SYSTEM.md). This document records only what authBuddy decides itself: its palette, its own patterns, and every deviation. The contract is the root capability [`homebuddy-ui-family`](../../openspec/specs/homebuddy-ui-family/spec.md).

These pages belong to no product. They always have the homeBuddy brand and the slate palette, whichever product the user came from, and are the only user of the shared authentication layout.

## Palette

All other tokens have the shared names and values. Contrasts use the WCAG 2.2 formula, and `src/palette.test.ts` checks them against `src/index.css`.

| Token | Value | Use and contrast |
|---|---|---|
| `--color-primary`, `--color-focus` | `#475569` | Primary action, eyebrow, links, focus: 7.58:1 on white, 7.07:1 on the page, 6.63:1 on the soft surface |
| `--color-primary-dark` | `#334155` | Hover of the primary action, symbols of the product links: 10.35:1 on white, 9.06:1 on the soft surface |
| `--color-page` | `#f6f7f9` | Page background and `theme-color`; muted text on it 5.37:1 |
| `--color-primary-soft-surface` | `#edf0f4` | Hover, story side; muted text on it 5.04:1, control border 3.51:1 |
| `--color-primary-soft-border` | `#cbd3dd` | Decorative |

The circle of the story side is `#dce2ea`.

Slate is close to the muted text `#59677a`, so color alone does not mark a link or an action: links in text are underlined, and the primary action is a filled button.

## Brand

The mark is a white house, the shared `HomeIcon`, on the primary color. The name is "homeBuddy" with "Buddy" in the primary color.

## Own patterns

- **Product link** (`.product-link`): a row of the overview, at least 61 px high, with a control border and the radius of a control. It holds the product's name, one muted line, and a "next" symbol. Hover: soft surface.
- **Sign-out:** a secondary button of full width below the products. Its text says that it applies to all products, and the sentence below says what happens to open products and other devices.
- **Checking the session:** the layout with a status text, before it is clear whether a form is needed.
- **Focus after a change of page:** a link inside the application moves the focus to the `h1` of the new page. A failure moves it to its notice.

## Deviations

| Place | Shared rule | authBuddy | Reason |
|---|---|---|---|
| Brand | A link to the start page | Plain text | The link would lose the product the user came from |
| Links in the authentication layout | Primary color, weight 600 | Underlined as well | Slate does not differ enough from the text |
| Landmarks of the authentication layout | `main` holds the whole card | `main` holds the form side, and the story side stands beside it | A complementary landmark belongs at the top level |
| Notice in a form | 16 px below it | The form's gap of 22 px | Both together would be 38 px |
| Shell, dialogs, selects, badges, tables | Described there | Not used | The three pages do not need them |
