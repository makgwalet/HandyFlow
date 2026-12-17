# HandyFlow POS (desktop)

A till for shops and kiosks. Tauri (Windows first) + React + TypeScript. It talks to the same HandyFlow server and the same POS API as the web till; it owns no stock, accounting, invoicing, catalogue, CRM, tax or payment logic.

## What it does

| Area | v0.1 |
|---|---|
| Sign in | Email, password and business code. The access token is kept in memory only. |
| Shift | Open with a float, close with the cash counted. Close is blocked while the till still holds unsent offline sales. |
| Sell | Touch tiles, search, **USB barcode scanner** (types like a keyboard), quantity buttons. Cash, card and EFT. The server prices the cart. |
| Card and EFT | Taken outside the app (card machine, bank). Only a **reference** is recorded; a reference that looks like a card number is refused. |
| Slips | System print (any printer with a driver) or direct **ESC/POS** to a receipt printer (COM, LPT or shared printer), 80 mm or 58 mm. |
| Cash drawer | Pulse sent with the slip of a **cash** sale, direct printing only, off until switched on. There is no "no sale" button on purpose (it would be an unaudited way into the cash). |
| Sales | Recent sales, reprint (marked REPRINT), refund (needs POS_MANAGE or POS_REFUND, online only). |
| Offline | **Cash only**, last downloaded prices, queued on the till and sent when back online. Off until the owner sets every limit (below). |

**Sale types (0769, online only):** link a CRM customer; sell **on account** (needs a customer, goes through Invoicing); **split** a sale over two to four parts that add up exactly (change only on a cash part); pay with a **gift card** (code is checked for balance, never stored or logged; card must cover the sale; shown only when the business has cards on); **line discounts**, capped at the owner's price-control limit unless the cashier can override; **hold and recall** up to 20 sales on the till; **cash drop, paid-out and paid-in** during a shift (shown only when the business has cash movements on). Offline still refuses a customer, a discount, a split and anything but cash.

**Manage tab (0770, read only, online only, needs POS_READ):** today and this month's sales, Z-report for any recent shift (sales, VAT, discounts, refunds, cash expected, counted and difference, by payment method, top items), stock list with find and low-stock-only, and sales by till or cashier for a date range. Nothing on it changes a record; counts, adjustments and receiving stay in the web back office. The Z-report is shown on screen only; it is not printed from the till yet.

**Unattended use (0771):**
- **Lock:** a Lock button in the bar, and an automatic lock after idle minutes (default 10, 0 = never, at most 240). The screen is covered and input stopped (scanner included), but the sale on screen is kept. Unlocking asks for the password again and the **same account** must answer. After five wrong tries the till waits 30 seconds. The password is not kept.
- **Someone else takes over:** on the lock screen, with a warning first. The sale on screen is cleared; unsent offline sales and held sales stay on the till. The shift stays open, so sales after the switch carry the new cashier's name.
- **Kiosk:** full screen and no right-click menu. This is not a Windows kiosk lock-down: Alt+F4, Alt+Tab and the Windows key still work. For a locked-down till use Windows assigned access (or a kiosk account) on top of this.
- Lock and kiosk settings can be changed only by POS_ADMIN.
- **Where the till keeps its data (0772):** unsent offline sales, the slip counter, held sales, prices and the till id are kept in **one data file in the app's data folder**, replaced safely (written aside, flushed, then renamed, with the last good copy kept as a backup) instead of the browser's storage. An offline sale's slip is handed over only once it is on disk; if the save fails the cashier is told in words. If the main file cannot be read the till opens from the backup and sets the unreadable file aside, never deleting it; if neither works the till refuses to start rather than sell into a store that cannot save. First start after the update moves the old browser data across, checks it reads back, then removes the old copy. Settings (server, till, limits) still live in the browser's storage. Each till has its own id, shown in Settings. **Several tills:** each till is its own install with its own file, till code and slip numbers; an administrator registers each till with the server (Settings → Register this till), which then accepts that till's offline sales (0777).

**Updates are not switched on.** The Tauri updater needs a signing key and a download address that only the owner has, so none is configured. Until then, install a new version over the old one.

Not in this version: exchanges, loyalty screens, several-till control from the server. Use the web till for those.

## Offline selling

Decision OD-15, first release. A sale taken while the server cannot be reached is kept on the till with its own id, a till slip number (`OFF-<till code>-000001`) and the prices from the last download. When the connection returns the sales are sent oldest first.

* **Off by default.** Settings → Offline selling needs a till code and **all four limits** (most per sale, most unsent value, most unsent sales, how old the prices may be). No number is chosen for you.
* **Allowed offline:** cash, no customer, no discount, no changed price, within the limits, with prices not older than the limit.
* **Never loses or doubles a sale.** Each sale carries `clientTransactionId` (server patch 0766, migration V1357). Sent twice, the server returns the first sale. A dropped connection mid-sale keeps the sale under the same id, so "try again" is always safe.
* **A refused sale** (for example stock short) is marked refused with the server's reason and can be tried again, or set aside with a reason that is logged. It is never dropped silently.
* The offline slip says "OFFLINE SALE: amounts are confirmed when it is sent".

### Limits you must know about (first release)

1. **Offline sync (0777).** When the server has offline selling on and ready, the till works to the **server's limits** (the server's wins over this till's own figures), downloads the server's **price snapshot** (asking only for changes), and sends held sales through the server's **offline sync**: one answer per sale. *Accepted* or *duplicate* = sent (a repeat never makes a second sale); *held* = the server has it and a manager must decide (it is **not saved as a sale**); *refused* = stays on the till with the reason, to try again or set aside with a reason. A sale for stock that has run out is **saved**, and stock goes below zero with a note for the manager (0776). A till that is not registered, or when the server has offline off, gets its sales refused with the reason. Saved sales still carry the **arrival time**; the till's own sale time is kept in the server's log only. The till remembers the shift it last knew to be open and sends that shift id with each offline sale (0780). If that shift has since been closed, the server **holds the sale for a manager** instead of putting it in whatever shift is open. A till that never knew its shift sends none, and the sale lands in the open shift as before. With offline selling off on this till, sales are sent the ordinary way as before.
2. **The limits are kept on this till**, not enforced by the server. A person with access to the computer could change them. Treat the till computer as you would a cash drawer key.
3. The totals on an offline slip are the till's own sums from the last prices. The server recalculates on arrival, so a few cents can differ.
4. Slip numbers are per till code. Two tills with the same code would clash; give each a different code.
5. Queued sales live in the app's browser storage. Clearing app data deletes them.

## Printing

* **System print:** works anywhere, shows the print dialog.
* **Direct (ESC/POS):** set the port or share name in Settings: `COM3`, `LPT1`, or `\\localhost\ReceiptPrinter` (share a USB printer under that name). Nothing else is accepted. A drawer wired to the printer opens with the slip. Pin 2 is the usual; choose pin 5 if yours is wired that way.
* A printing fault never loses a sale: the sale is already saved, and the screen says the slip did not print. Reprint from Sales.

## Run and build

```
npm install
npm run dev          # the till in a browser at http://localhost:1430 (system print only)
npm test             # unit and screen tests
npm run build        # type check and bundle
npx tauri icon path/to/logo.png   # once: makes the icons the installer needs
npm run tauri-dev    # the desktop app, needs Rust and the Windows WebView2 runtime
npm run tauri-build  # the installer (NSIS and MSI), build it on Windows
```

The server must allow this app's origin. A Tauri window uses `tauri://localhost` (or `https://tauri.localhost` on Windows), so add it to the server's CORS list.

## Verified and not

Verified here: the logic and screens (88 tests), the type check, the web bundle, and the printer-path rules in Rust (2 tests, run standalone).
**Not verified:** the full-screen window call and its permission in `tauri.conf.json` (the shell has **not been compiled**) (the workspace has no GTK or Windows tooling); installing it, the printer commands against a real printer and drawer, a real barcode scanner, a touch screen, sign-in and CORS against your server, and every screen's look. Please test in a test business before using it for real takings.
