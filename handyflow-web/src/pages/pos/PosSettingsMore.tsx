// The POS settings the page's settings dialog did not show: selling rules, stock source and tills.
// (The earlier PosSettingsPanel scaffold was never mounted anywhere, so none of these were reachable.)
import PosStockSourcePanel from "./PosStockSourcePanel"
import PosTillsPanel from "./PosTillsPanel"
import PosSetupPanel from "./PosSetupPanel"
import PosDailySummaryCard from "./PosDailySummaryCard"
import PosLedgerCodesCard from "./PosLedgerCodesCard"

export interface MoreSettings {
  enforcePriceControl?: boolean
  maxDiscountPctWithoutOverride?: number
  accurateCashUp?: boolean
  enforceRefundLimit?: boolean
  maxRefundWithoutManager?: number
  netRefundsInLedger?: boolean
  storeReceipts?: boolean
  allowNegativeStock?: boolean
  recordPayments?: boolean
  cashMovements?: boolean
  exchanges?: boolean
  restrictVoucherTender?: boolean
  autoRetryPosting?: boolean
  journalOnShiftDate?: boolean
  useCompanyVat?: boolean
  pricesIncludeVat?: boolean
  requireCustomerForAccount?: boolean
  invoiceAccountSales?: boolean
  autoRetryMaxAttempts?: number | null
  autoRetryGapMinutes?: number | null
  stockSource?: "POS" | "SUPPLYCHAIN"
  multiTill?: boolean
}

type Props<T extends MoreSettings> = { form: T; setForm: (f: T) => void; onChanged: () => void }

export default function PosSettingsMore<T extends MoreSettings>({ form, setForm, onChanged }: Props<T>) {
  const flag = (key: keyof MoreSettings, label: string, hint?: string) => (
    <label style={{ display: "block", fontSize: 13, margin: "6px 0" }}>
      <input type="checkbox" checked={!!form[key]} onChange={(e) => setForm({ ...form, [key]: e.target.checked })} /> {label}
      {hint && <span style={{ display: "block", fontSize: 11, opacity: 0.65, marginLeft: 22 }}>{hint}</span>}
    </label>
  )
  const num = (key: "maxDiscountPctWithoutOverride" | "maxRefundWithoutManager", label: string) => (
    <label style={{ display: "block", fontSize: 12, margin: "2px 0 6px 22px" }}>
      {label}{" "}
      <input type="number" min="0" step="0.01" style={{ width: 90 }} value={form[key] ?? 0}
        onChange={(e) => setForm({ ...form, [key]: Number(e.target.value) })} />
    </label>
  )

  const retryNum = (key: "autoRetryMaxAttempts" | "autoRetryGapMinutes", label: string) => (
    <label style={{ display: "block", fontSize: 12, margin: "2px 0 6px 22px" }}>
      {label}{" "}
      <input type="number" min="1" step="1" style={{ width: 90 }} value={form[key] ?? ""}
        onChange={(e) => setForm({ ...form, [key]: e.target.value === "" ? null : Math.max(1, Math.floor(Number(e.target.value))) })} />
    </label>
  )

  return (
    <div style={{ marginTop: 16 }}>
      <PosSetupPanel onChanged={onChanged} />
      <PosDailySummaryCard />
      <PosLedgerCodesCard />
      <div style={{ fontSize: 11, fontWeight: 700, margin: "16px 0 4px" }}>Selling rules</div>
      {flag("enforcePriceControl", "Only managers may change a price or give a big discount")}
      {form.enforcePriceControl && num("maxDiscountPctWithoutOverride", "Largest discount without a manager (%)")}
      {flag("accurateCashUp", "Count card, EFT and split sales in the cash-up", "Changes cash-up variances. Turn on at a quiet time.")}
      {flag("enforceRefundLimit", "Refunds above a limit need a manager")}
      {form.enforceRefundLimit && num("maxRefundWithoutManager", "Refund limit without a manager (R)")}
      {flag("netRefundsInLedger", "Post sales to the ledger net of refunds")}
      {flag("storeReceipts", "Keep the first receipt and log reprints", "Reprints are marked REPRINT on the slip.")}
      {flag("recordPayments", "Keep a payment record for each cash, card and EFT payment", "Starts with the next sale; earlier sales are not changed. A refund then goes back the way the sale was paid unless a manager chooses otherwise.")}
      {flag("cashMovements", "Let cashiers record cash drops, paid-outs and paid-ins", "Drops and paid-outs come off the cash expected at cash-up. Recorded here only; nothing is posted to the ledger.")}
      {flag("exchanges", "Let cashiers exchange items in one step", "Items come back and new ones go out as one linked pair; the customer pays any difference. A cheaper exchange is not supported yet. Check with your accountant how it should post before turning this on.")}
      {flag("restrictVoucherTender", "Do not accept voucher payments", "A voucher cannot be checked against anything yet, so a sale could be recorded as paid by voucher when it was not. Exchanges are not affected.")}
      {flag("requireCustomerForAccount", "A sale on account needs a customer who is not blocked", "Today a sale on account is stored with no invoice and reaches no ledger entry; see Ledger check. This stops one being rung up for nobody, or for a blocked customer. It does not raise an invoice.")}
      {flag("invoiceAccountSales", "Raise a draft invoice for a sale on account", "After the sale is stored, a DRAFT invoice is made in Invoicing for the customer. Nothing is issued: a person reviews and issues it there. A failed invoice never undoes the sale; it stays on a list to retry. Needs a customer on the sale.")}
      {flag("pricesIncludeVat", "Prices at the till include VAT", "The price on the shelf (and each item's price from the Catalogue) is taken as the full price the customer pays, and the VAT is worked out as part of it. Turn this on only if your prices are VAT-inclusive, and only for sales from now on: earlier sales and their refunds are not changed. Changing it part-way through a shift mixes both kinds in that shift's totals, so change it between shifts. Check the VAT treatment with your tax practitioner first.")}
      {flag("useCompanyVat", "Follow the company VAT setting at the till", "A business that is not VAT-registered then charges no VAT, and the standard rate follows the date set in Invoicing. The till's on-screen total is not yet updated to match, so it may differ from what the sale is charged; the receipt shows the charged amount. Check the VAT treatment with your tax practitioner first.")}
      {flag("journalOnShiftDate", "Date the ledger entry on the day the shift closed", "Otherwise it is dated the day it is posted, so a repost a week later lands in that week. Turning this on changes the dates of future entries only; check with your accountant first, especially near a period end.")}
      {flag("autoRetryPosting", "Try failed ledger posts again automatically", "Needs both numbers below, which you choose; with either empty nothing is retried. A shift that uses all its attempts stays on the attention list for a person.")}
      {form.autoRetryPosting && retryNum("autoRetryMaxAttempts", "Most attempts per shift (the first counts)")}
      {form.autoRetryPosting && retryNum("autoRetryGapMinutes", "Minutes before the next try (grows with each attempt)")}
      {flag("allowNegativeStock", "Allow selling below zero stock", "Applies once stock is kept in Supply Chain.")}

      <PosStockSourcePanel stockSource={form.stockSource ?? "POS"} onChanged={onChanged} />
      <PosTillsPanel multiTill={!!form.multiTill} onChanged={onChanged} />
    </div>
  )
}
