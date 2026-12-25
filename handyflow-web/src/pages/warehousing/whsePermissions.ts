// src/pages/warehousing/whsePermissions.ts
//
// Which rights open which warehouse screens and buttons. The server decides in the end (a button that is shown to someone
// the server refuses simply answers 403); these lists keep the screens in step with the server's rights from 0940 and 0941.
// The old rights (MANAGE, ADMIN) stay in every list, so nobody who could do something before loses the button.

/** Run the warehouse floor: what MANAGE and ADMIN could always do. */
export const WHSE_WORK = ["WAREHOUSING_MANAGE", "WAREHOUSING_ADMIN"]

/** Claim, hand back and do a pick or put-away task. */
export const WHSE_TASK_DO = ["WAREHOUSING_PICK_PACK", ...WHSE_WORK]

/** Draft storage tariffs and billing terms. Approval is a separate right and a separate screen. */
export const WHSE_TARIFF_EDIT = ["WAREHOUSING_ADMIN", "WAREHOUSING_TARIFF_MANAGE"]

/** Open the Setup section (settings, warehouses, billable days, tariffs). */
export const WHSE_SETUP_SECTION = ["WAREHOUSING_ADMIN", "WAREHOUSING_CONFIG", "WAREHOUSING_TARIFF_MANAGE"]

/** Prepare invoices and make up missed storage accrual days (the server allows ADMIN and BILLING_PREPARE). */
export const WHSE_BILLING_PREPARE = ["WAREHOUSING_ADMIN", "WAREHOUSING_BILLING_PREPARE"]

/** Adjust stock, change stock status, raise an adjustment request. Approving a request is a separate right (WAREHOUSING_ADJUST_APPROVE). */
export const WHSE_ADJUST = ["WAREHOUSING_ADJUST", ...WHSE_WORK]

/** Webhook setup and delivery. */
export const WHSE_INTEGRATIONS = ["WAREHOUSING_ADMIN", "WAREHOUSING_INTEGRATIONS"]

/** Create, change, deactivate and reactivate storage locations (slice 4). Deleting a location stays ADMIN only. */
export const WHSE_LOCATIONS = ["WAREHOUSING_LOCATIONS", ...WHSE_WORK]

/** Generate and edit the floor map layout (slice 4). */
export const WHSE_FLOOR_MAP = ["WAREHOUSING_FLOOR_MAP", ...WHSE_WORK]

/** Change or delete replenishment rules and run the replenishment sync (slice 4). */
export const WHSE_REPLENISHMENT = ["WAREHOUSING_REPLENISHMENT", ...WHSE_WORK]

/** Acknowledge and resolve stock alerts and set alert levels (slice 4). */
export const WHSE_ALERTS = ["WAREHOUSING_ALERTS", ...WHSE_WORK]

/** Draft, dispatch and cancel a transfer between warehouses (0972). The server accepts DISPATCH, MANAGE and ADMIN. */
export const WHSE_TRANSFER_SEND = ["WAREHOUSING_DISPATCH", ...WHSE_WORK]

/** Receive a transfer or send the remainder back (0972). The server accepts RECEIVE, MANAGE and ADMIN. */
export const WHSE_TRANSFER_ARRIVE = ["WAREHOUSING_RECEIVE", ...WHSE_WORK]

/** Make or change kit recipes (0974). The server accepts MANAGE and ADMIN. */
export const WHSE_KIT_RECIPE = [...WHSE_WORK]

/** Build kits from components (0974). The server accepts PICK_PACK, MANAGE and ADMIN. */
export const WHSE_KIT_BUILD = ["WAREHOUSING_PICK_PACK", ...WHSE_WORK]

/** Take a finished kit build apart again (0976). The server accepts MANAGE and ADMIN only. */
export const WHSE_KIT_UNBUILD = [...WHSE_WORK]

/** Issue new pallet licence plate numbers (0978). The server accepts RECEIVE, MANAGE and ADMIN. */
export const WHSE_PLATE_ISSUE = ["WAREHOUSING_RECEIVE", ...WHSE_WORK]

/** Void a pallet licence plate that was printed by mistake (0978). The server accepts MANAGE and ADMIN only. */
export const WHSE_PLATE_VOID = [...WHSE_WORK]

/** Make, change, release and cancel pick waves (0981). The server accepts MANAGE and ADMIN, the same as starting picking by hand. */
export const WHSE_WAVE_WORK = [...WHSE_WORK]

/** Type in a temperature reading (0984). The server accepts RECEIVE, DISPATCH, PICK_PACK, MANAGE and ADMIN. */
export const WHSE_COLD_RECORD = ["WAREHOUSING_RECEIVE", "WAREHOUSING_DISPATCH", "WAREHOUSING_PICK_PACK", ...WHSE_WORK]

/** Set or remove location temperature limits and acknowledge excursions (0984). MANAGE and ADMIN only. */
export const WHSE_COLD_MANAGE = [...WHSE_WORK]

/** Record or take off the stock on a pallet licence plate (server rule, patch 0986). */
export const WHSE_PLATE_STOCK = ["WAREHOUSING_RECEIVE", "WAREHOUSING_PICK_PACK", ...WHSE_WORK]

/** Move a plate and all its stock to another location (server rule, patch 1012). PICK_PACK, MANAGE and ADMIN; receiving alone is not enough. */
export const WHSE_PLATE_MOVE = ["WAREHOUSING_PICK_PACK", ...WHSE_WORK]

/** Start and stop my own labour timer and see my own hours (server rule, patch 0992). RECEIVE, PICK_PACK, MANAGE and ADMIN. */
export const WHSE_LABOUR_WORK = ["WAREHOUSING_RECEIVE", "WAREHOUSING_PICK_PACK", ...WHSE_WORK]

/** See everyone's hours, stop anyone's timer and add corrections (server rule, patch 0992). MANAGE and ADMIN only. */
export const WHSE_LABOUR_MANAGE = [...WHSE_WORK]
