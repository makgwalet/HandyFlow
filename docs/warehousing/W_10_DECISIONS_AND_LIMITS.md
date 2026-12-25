# Warehousing: decisions, limits and open questions

## Decisions on record
| Date | Decision |
| --- | --- |
| 11 Nov | One engine for internal, 3PL and hybrid; model and industry profile are separate settings |
| 11 Nov | Tier limits approved (see `W_06`); Enterprise unlimited; limits are webhooks, not integrations, in code |
| Standing | No prices are enforced or invented in this module; the platform still bills one flat catalogue price |
| Standing | Everything new is off by default; second-person controls are opt-in except count, inspection and invoice approval |
| Standing | No tax, legal, customs or standards claims; VAT is left at zero |
| Standing | AI is paused |
| 23 Dec | Cluster picking (0988): built on a released wave; one tote per order (numbered by order reference), a list per stop showing the quantity for each tote. A guide only: picks are still confirmed per order, as today. | Owner, 23 Dec 2026 |
| 25 Dec | Plate moves (1012): a separate "move plate" action moves a plate and all its stock to another location as TRANSFERs; the whole move is refused if any line is short or the location cannot take it; PICK_PACK, MANAGE or ADMIN. Recording stock on a plate still moves nothing. | Owner, 25 Dec 2026 |
| 23 Dec | Plate contents (0986): a plate may list stock lines from one location with a quantity each; staff set them by hand; a record only, so moves, putaway and picking are unchanged and a plate does not move stock. Quantities on plates may not exceed what is on hand when set, and a plate with stock on it cannot be voided. | Owner, 23 Dec 2026 |
| 23 Dec | Cold-chain (0984): optional limits per location; readings typed in by staff; an excursion is recorded and listed until acknowledged with a note. Nothing is blocked, moved or quarantined automatically. No device feed yet. | Owner |
| 23 Dec | Pick waves (0981): a wave is pending orders of one client; releasing runs the existing start-picking for each order (all or nothing); the combined pick list is a guide and picks are recorded per order as today. | Owner |
| 23 Dec | Labels (0978): ZPL text for location, item, pallet licence plate and shipping labels, downloaded and sent to the printer by the user; no printer connection and no stored printer profiles. Licence plate numbers (LP + 10 digits) are never reused and are voided, not deleted. Plates are not linked to stock yet. | Owner |
| 23 Dec | Kitting (0974): a recipe per client kit item; a build takes exactly the recipe's components from good unallocated stock in one warehouse; no serial items, no lot-tracked kit items; builds are never edited; un-kitting (0976) takes part or all of one build apart into its own components and lots, MANAGE or ADMIN only; not billed |
| 23 Dec | Transfer orders (0972): good unallocated stock only, lot kept, no serial items yet; a shortfall is sent back to a source location, never written off automatically; only a draft can be cancelled; not billed |

## Not built (against the 10 Dec plan)
Transfer orders are built on the server (0972) with screens (0973); serial-tracked items, a transfer charge and a receiving discrepancy report are not.
Activity rate cards (B5: parts 1 to 3 in 0950 to 0952 and the screens in 0963; the PDF charge list in 0964; pallets received in 0965), kitting (B10: recipes and builds on the server in 0974 and screens in 0975, un-kitting on the server in 0976 and screens in 0977, no kit billing), and direct printer connections (B2: the ZPL text and plate numbers are built in 0978, the screens in 0979), Shopify, WooCommerce and Takealot connectors (B7), courier rates and labels (B8), cluster picking that changes how picks are confirmed (B9: waves in 0981, screens in 0982 and 0983, the tote layout in 0988 and 0989), labour (B13: start/stop timers, corrections and an hours report on the server in 0992 and the screens in 0993; no pay or targets), bonded storage (B16), device feeds and acting on excursions (B17: limits, readings and excursions on the server in 0984, screens in 0985), the plan's finer rights (section 8), the KPI set, the client "why is this on my invoice" drill-down, a mobile scanning app (scan lookup exists on the web).

## Known limits in current code (from code comments)
- Handling fees are an approximation based on header update time.
- The snapshot storage fallback prorates by 30 days.
- VAT is zero.
- The platform bills a flat catalogue price per module regardless of tier.

## Open owner questions
1. Finer warehouse rights: slices 1 to 4 are in (0940: RECEIVE, DISPATCH, BILLING_PREPARE; 0941: PICK_PACK, COUNT, TARIFF_MANAGE, CONFIG; 0948: ADJUST, INTEGRATIONS, REPORTS; 0966: LOCATIONS, FLOOR_MAP, REPLENISHMENT, ALERTS). EXPORT is not built on purpose: there is no warehouse data export to guard. Still to do: cleaner web handling of the Setup page for someone holding only TARIFF_MANAGE (they see the whole page; the server refuses what they may not change). The shared lists are in `handyflow-web/src/pages/warehousing/whsePermissions.ts`.
2. Rate cards: which events bill, per client or per tariff version.
3. First marketplace and courier to connect.
4. Mobile hardware target.
5. Whether Supply Chain inventory moves onto this engine long term.
6. Tier prices and when they bill.
