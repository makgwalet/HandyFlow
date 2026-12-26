# Shared components, loading and the session (web)

Closes audit findings H14 (one 15 MB file) and M6 (one broken component blanks the page), and M7 for staff sign-in (tokens in local storage).

## 1. Loading

- Every page is fetched when it is opened: `lazyPage(() => import('./pages/x/XPage'), 'XPage')` in `App.tsx`. Use the same for a heavy section inside a module.
- `<Part name="Tanks">` around a section gives it a skeleton while it is fetched and an error boundary of its own. A failure stays inside it; the menu and the other sections keep working. The shell and `SectionedModulePage` already do this for pages and sections.
- After a release the old files are gone. A tab that was open loads the new release once by itself (`lib/fetchPart.ts`); a second failure shows a message with Try again.
- Field pages that must open without a signal (fuel deliveries, earthmoving) are fetched ahead for people who hold their rights: `lib/offlineParts.ts`. Add a page there if it has to work offline.

### Budget
`npm run build && npm run size`. CI stops above it. It measures the compressed (gzip -9) JavaScript and CSS of a first visit: the start file, the shell, the page, and the largest single part that the page fetches later.

| | Budget | Where |
|---|---|---|
| Sign-in | 200 KB | `scripts/bundle-size.mjs` |
| Each module | 400 KB | `scripts/bundle-size.mjs` |

`node scripts/bundle-size.mjs --all` lists every page.

## 2. The session

- The access token is in memory only (`store/auth.store.ts`). Storage keeps who is signed in, never a token. A token that an older version had stored is removed at the first load.
- A page that loads gets a token with the refresh cookie (`api/session.ts`). Nothing else may call `/auth/refresh`.
- One tab renews at a time (Web Locks; a timed note in storage where the browser has no locks) and tells the others the result. Signing out in one tab signs out all.
- Only a refusal (401, 403) ends the session. Without a connection the person stays signed in.
- Server: a renewal that is repeated within 30 seconds, by the same browser, whose replacement was never used, is taken for a lost answer and gets a new token. Everything else that shows an old token still ends every session of that person (`RefreshTokenService`).
- The web app and the API must be on the same site (for example `app.` and `api.` of one domain), or browsers may hold back the cookie and every reload asks for a sign-in.
- The customer portals still keep their own tokens in local storage. They have no refresh cookie yet.

## 3. Query keys
The module list has one key, `moduleKeys.mine`, and the plan one, `subscriptionKey` (`api/queryKeys.ts`). Clear or refetch through those; do not write the key again. The whole cache is cleared when another person signs in.

## 4. Components (`src/components/ui`)

| Need | Use | Notes |
|---|---|---|
| Ask for data | `useForm`, `Form`, `Fields`, `TextField`, `SelectField`, `TickField`… `FormActions` | At most seven fields a group. Checks when a field is left, clears while typing, sums up on Save, asks before unsaved work is lost |
| Choose from many | `Lookup` | Five recent, five common, then the server: 250 ms after two characters, twenty at a time. Someone inactive is shown but cannot be chosen |
| A list | `useGrid` + `DataGrid` | Paging, order, search and filters by the server and in the address; columns, saved views, export; cards on a phone. `localPage` for a short list that is already here |
| A few lines to read | `FactTable` | |
| A question over the page | `Dialog`, `ConfirmDialog`, `await ask({...})` | Focus stays inside, Escape closes, focus returns. Name the danger on the button: "Remove Fleet" |
| A result | `toast` | For what worked. An error that needs an action belongs on the page |
| Loading | `Skeleton` | Appears after 300 ms |
| Nothing yet | `EmptyState` | One action |
| Failed | `ErrorState error={e} onRetry={…}` | Shows the server's reference |
| One figure | `StatTile` | At most six on a dashboard, each opening its records. `undefined` is "no data", which is not 0 |
| A chart | `ChartCard` | The title is the question; unit and period are required; the table view is always there; at most five parts of a whole |

`hr/HrDashboard.tsx` is the example of a module dashboard, `hr/EmployeesTab.tsx` of a list by the server, `settings/SettingsPage.tsx` of a form.

**Reference.** Every answer has an `X-Reference` header, and every log line of that request starts with the same value (`RequestReferenceFilter`). Search the log for what the person reads out.

## 5. The rule against new hand-made ones
`npm run lint:shared` (CI) stops a new `<table>`, `role="dialog"`, `<dialog>`, a fixed backdrop, or `alert`/`confirm`/`prompt`. What was there on 26 December 2026 is counted per file in `eslint-shared-baseline.json`. After taking some away run `npm run lint:shared:update`; the count can only go down. A comment in the code cannot switch the rule off.

Moved so far: Register, Sign in and its steps, Accept invitation, Trial ended, Home, Billing, Settings (Company details, billing contact, Team), a module without a subscription, the HR dashboard and employees. The rest follows module by module.
