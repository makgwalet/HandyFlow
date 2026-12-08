# Fuel Stage 5: retail forecourt (2026-11-11)

Patches 0759 (backend, V655) and 0760 (web). Apply with `git am -3` on top of Stage 3C (0757, 0758).

## Scope decision
Stage 5 is **retail forecourt only** (vision Engine 9). **Truck stop (Engine 10) is not built**: the vision says to reuse Bookings, POS and Fleet for it, and that needs its own design with you.

## What it adds
- **Pumps** (Forecourt > Pumps): name, the tank it draws from, pump price per litre. Price or tank cannot change, and a pump cannot be removed, while it is on an open shift.
- **Shifts** (Forecourt > Shifts): an attendant opens a shift with the opening meter of each pump (prefilled from the last closing meter). A pump can be on only one open shift (enforced by a database index).
- **Close shift**: closing meters, test litres (fuel pumped back for calibration), and takings by Cash / Card / Account / Other. Litres sold = meter movement - test litres; expected value = litres x the price copied at open. Variance = takings - expected, shown live.
- **Variance is recorded, never written off.** Beyond R5 either way a reason (5+ characters) is required.
- **Stock**: closing posts one ledger line per tank (type DISPATCH, source FORECOURT_SHIFT) and takes the litres off the tank. It refuses to take fuel reserved for customer orders.
- **Reverse** (FUEL_MANAGE, reason required): litres go back, ledger REVERSAL line, shift stops counting.
- **Summary** (last 7 days): litres, sales, net variance, shifts outside tolerance.
- Permission **FUEL_FORECOURT** (new, granted to ADMIN by V655) lets someone run shifts. Pumps, price and reversal need FUEL_MANAGE.

## Status and limits (please read)
- Java is parse-checked only; your Maven build is the real compile. `FuelForecourtServiceTest` (11 tests) not run by me.
- V655 ran on a scratch Postgres with a stub tank table: duplicate pump name, zero price, duplicate shift number, second open shift on a pump, closing below opening, bad status all refused; permission idempotent.
- Web: 122 fuel vitest tests pass (13 new), tsc clean.
- Takings by "Account" are an amount only: no customer, no invoice. Fleet/credit-card sales are not reconciled against customers yet.
- No card-terminal, POS or shop sales; fuel only.
- No pump-price history screen (each shift keeps the price it used). Price changes take effect from the next shift.
- Reversing a shift does not roll the pump meters back; the next shift shows an "opening gap" against the last close, which is intended as a warning.
- If the meters say more was sold than the book stock, closing is refused with a message to record the delivery or a dip adjustment first (it does not guess).
- No margin on the forecourt screen (cost is stored on the reading but not shown).
- A forecourt-only attendant (FUEL_FORECOURT without FUEL_READ) lands on the Dashboard section, which needs FUEL_READ; give attendants FUEL_READ as well, or tell me and I will make Forecourt their default section.
- Shift-level reports (PDF) not built.

## Manual check
1. V655 applies; permission FUEL_FORECOURT exists and ADMIN has it.
2. Forecourt > Pumps: add two pumps on the same diesel tank with a price.
3. Open a shift (meters prefilled, then edit one). Try opening the same pump on a second shift: refused.
4. Close: type closing meters + a test litre figure; check litres, expected value, variance. Short by more than R5 with no reason: refused. Add a reason: closes.
5. Stock & Ledger: one DISPATCH line "Forecourt sales SH-..." for the tank; tank level dropped by the litres sold; "Matches" still shown.
6. Reverse the shift: REVERSAL line, level restored.
7. Make the book stock lower than the sale (adjust the tank down): closing gives the dip-adjustment message and changes nothing.
8. Second tenant sees none of the pumps or shifts.
