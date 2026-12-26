# Billing centre and marketplace

What was built on 26 December 2026 from tabs 5 and 7 of the audit. The engine behind it is in `BILLING_ENGINE.md`.

## Where a module's name comes from

`module_catalogue` is the only place (V1526). `GET /api/v1/billing/modules` gives it to the menu, the dashboard, the sign-up page and Billing.
The web keeps only what the web decides: the route (`navigation/modules.ts`) and which picture belongs to an icon name (`navigation/moduleCatalogue.ts`).
`npm run check:navigation` fails when a module has a page but no name, a name but no page, an icon without a picture, or when one of the old copies comes back.

| Column | Meaning |
|---|---|
| `kind` | `SOLD` can be added and removed. `CORE` is free. `SERVICE` is there for every company. Only `SOLD` is enforceable |
| `short_name`, `summary` | Name in menus, one line of use |
| `icon`, `colour` | A lucide icon name, a colour family of the theme |
| `audience` | `BUSINESS` or `CLIENTS`, for the "Who it is for" filter |
| `at_signup` | Offered on the sign-up page. The same 12 modules as before |
| `min_platform_tier` | Lowest HandyFlow plan that may add it. Empty for all, so nothing is refused |

`module_links` says which modules need or work with which. A row with a `reason` can become a suggestion. Nothing is ever switched on by a suggestion.

## Counting a module's records

`shared/ModuleRecords` is implemented once by each of the 42 modules, in its own package (`<Module>ModuleRecords`). Billing knows none of their tables.
A count that fails, or a module without one, is **not known**: `affectedRecords` is null and the text says so. It is never zero.
A new module that is sold needs its own; `ModuleRecordsCoverageTest` fails without it.

## Addresses

| Screen | Address | Reads |
|---|---|---|
| Overview | `/billing` | `GET /billing/overview`, `/marketplace`, `/usage/meters` |
| Applications | `/billing/applications` | `GET /billing/marketplace` |
| Remove, three screens | `/billing/applications/:key/remove` | `GET /billing/modules/:key/cancel-preview`, `POST /billing/changes/preview`, `/changes`, `/changes/:id/reason` |
| Usage | `/billing/usage` | `GET /usage/meters?period=` |
| Plan | `/billing/plan` | `GET /billing/catalogue` (public) |
| Invoices | `/billing/invoices` | `GET /billing/documents`, `/invoices/:id/pdf`, `/credit-notes/:id/pdf` |
| Payment method | `/billing/payment-method` | `GET /billing/card`, `GET` and `PUT /billing/details` |
| History | `/billing/history` | `GET /billing/history` |
| Marketplace, detail | `/billing/marketplace`, `/:key` | `GET /billing/catalogue`, `/marketplace` |
| Price before any other change | `/billing/change?kind=…` | `POST /billing/changes/preview`, `/changes` |

Looking needs `BILLING_READ`, changing needs `BILLING_MANAGE`. The company comes from the token.

## States in the marketplace

Subscribed, On trial, Available, Needs a higher plan, Waiting for set-up, Cancelled, and Included for what is free.
Waiting for set-up means that the company has the module and entered nothing in it yet. When that cannot be counted the module shows as Subscribed.

## Not there yet

- Screenshots on the detail page: there are none.
- File storage and messages on the Usage page: nobody measures them, and the page says that.
- A screen for staff to edit the new catalogue columns. Until then they are changed with SQL.

## Browser tests

`npm run test:e2e` in `handyflow-web` builds the web and opens every screen at 390, 768 and 1366 px in the light and the dark theme, checks that nothing sticks out, runs axe (WCAG 2.2 AA), and removes a module with the keyboard alone.
It uses the Chrome on the machine. The server's answers are samples (`src/pages/billing/billing.fixtures.ts`), so it does not test the server.
