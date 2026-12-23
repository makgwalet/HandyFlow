// src/pages/warehousing/WhseActivityBillingTab.tsx
//
// A client's activity billing: the on/off switch, the price list for work done (receipts, orders, lines, units, cartons), manual charges
// and the charge list. Off for every client until someone switches it on. Prices are never edited: a new price replaces the old from its
// start day, and days already charged keep the price they were charged. The server enforces the rights and audits every change.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { WHSE_BILLING_PREPARE, WHSE_TARIFF_EDIT } from "./whsePermissions"
import { btnGhost, btnPrimary, card, ErrorLine, fmtQty, inputStyle, labelStyle, Modal, ReasonModal, today } from "./whseUi"
import {
  chargePreview, chargeProblem, chargeTotals, eventLabel, MAX_DESCRIPTION, MAX_NOTE, parsePrice, parseQuantity, RATED_EVENTS, ratedEventsWithoutPrice, rateProblem, splitPrices,
  type PriceRow,
} from "./activityBillingLogic"

interface Overview { enabled: boolean; rates: PriceRow[] }
export interface ChargeRow {
  id: string; eventType: string; eventDate: string; sourceType: string | null; sourceId: string | null; quantity: number; unitPrice: number
  amount: number; description: string | null; invoiceId: string | null
}
const money = (n: number) => new Intl.NumberFormat("en-ZA", { style: "currency", currency: "ZAR" }).format(n ?? 0)
const price = (n: number) => new Intl.NumberFormat("en-ZA", { style: "currency", currency: "ZAR", minimumFractionDigits: 2, maximumFractionDigits: 4 }).format(n ?? 0)
const h: React.CSSProperties = { fontSize: 13, fontWeight: 700, color: "var(--hf-text)", margin: "0 0 8px" }

export default function WhseActivityBillingTab({ clientId }: { clientId: string }) {
  const qc = useQueryClient()
  const canPrices = usePermissions(WHSE_TARIFF_EDIT)
  const canCharge = usePermissions(WHSE_BILLING_PREPARE)
  const base = `/api/v1/warehousing/clients/${clientId}`
  const [switching, setSwitching] = useState(false)
  const [addingPrice, setAddingPrice] = useState(false)
  const [addingCharge, setAddingCharge] = useState(false)
  const [filter, setFilter] = useState<"all" | "unbilled" | "billed">("all")

  const ov = useQuery<Overview>({ queryKey: ["whse-activity", clientId], queryFn: async () => (await apiClient.get(`${base}/activity-billing`)).data })
  const charges = useQuery<ChargeRow[]>({ queryKey: ["whse-activity-charges", clientId], queryFn: async () => (await apiClient.get(`${base}/activity-charges`)).data })
  const refresh = () => { qc.invalidateQueries({ queryKey: ["whse-activity", clientId] }); qc.invalidateQueries({ queryKey: ["whse-activity-charges", clientId] }) }
  const toggle = useMutation({
    mutationFn: async (reason: string) => apiClient.put(`${base}/activity-billing`, { enabled: !ov.data?.enabled, reason }),
    onSuccess: () => { refresh(); setSwitching(false) },
  })

  if (ov.isLoading) return <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Loading…</p>
  if (ov.isError || !ov.data) return <ErrorLine error={ov.error} fallback="Couldn't load activity billing." />
  const on = ov.data.enabled
  const t = today()
  const prices = splitPrices(ov.data.rates, t)
  const missing = ratedEventsWithoutPrice(prices.inForce.map(r => r.eventType))
  const rows = (charges.data ?? []).filter(c => filter === "all" || (filter === "billed") === !!c.invoiceId)
  const totals = chargeTotals(charges.data ?? [])

  return (
    <div>
      <div style={{ ...card, padding: 16, marginBottom: 16, display: "flex", justifyContent: "space-between", alignItems: "center", gap: 12 }}>
        <div>
          <p style={{ ...h, margin: 0 }}>Activity billing is {on ? "on" : "off"} for this client</p>
          <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "3px 0 0" }}>
            {on
              ? "Each night, work done is charged at the prices below. Preparing an invoice takes every unbilled charge up to its period end as the handling fee, instead of the old estimate."
              : "Nothing is charged for work done. Switch it on to charge for receipts, orders, lines, units and cartons at the prices below."}
          </p>
        </div>
        {canPrices && <button type="button" onClick={() => setSwitching(true)} style={on ? btnGhost : btnPrimary}>{on ? "Switch off" : "Switch on"}</button>}
      </div>

      <p style={h}>Prices in force</p>
      <div style={{ ...card, overflow: "hidden", marginBottom: 6 }}>
        {prices.inForce.length === 0 && <p style={{ padding: 12, margin: 0, fontSize: 13, color: "var(--hf-text-faint)" }}>No price has been set. Work with no price is never charged.</p>}
        {prices.inForce.map((r, i) => (
          <div key={r.id} style={{ display: "flex", justifyContent: "space-between", padding: "9px 14px", fontSize: 12.5, borderTop: i === 0 ? "none" : "1px solid var(--hf-border-subtle)" }}>
            <span>{eventLabel(r.eventType)}<span style={{ color: "var(--hf-text-faint)" }}> · since {r.effectiveFrom}{r.note ? ` · ${r.note}` : ""}</span></span>
            <strong>{price(r.unitPrice)}</strong>
          </div>
        ))}
      </div>
      {missing.length > 0 && prices.inForce.length > 0 && <p style={{ fontSize: 11.5, color: "var(--hf-text-faint)", margin: "0 0 6px" }}>No price yet, so never charged: {missing.map(eventLabel).join("; ")}.</p>}
      {prices.coming.length > 0 && (
        <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "6px 0" }}>Coming: {prices.coming.map(r => `${eventLabel(r.eventType)} ${price(r.unitPrice)} from ${r.effectiveFrom}`).join("; ")}.</p>
      )}
      {prices.history.length > 0 && (
        <details style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "6px 0" }}>
          <summary style={{ cursor: "pointer" }}>Earlier prices ({prices.history.length})</summary>
          {prices.history.map(r => <div key={r.id}>{eventLabel(r.eventType)} · {price(r.unitPrice)} · from {r.effectiveFrom}</div>)}
        </details>
      )}
      {canPrices && <button type="button" onClick={() => setAddingPrice(true)} style={{ ...btnGhost, marginTop: 6 }}>Add a price</button>}

      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", margin: "22px 0 8px" }}>
        <p style={{ ...h, margin: 0 }}>Charges</p>
        <div style={{ display: "flex", gap: 8, alignItems: "center" }}>
          <select aria-label="Show charges" value={filter} onChange={e => setFilter(e.target.value as typeof filter)} style={{ ...inputStyle, width: "auto" }}>
            <option value="all">All</option><option value="unbilled">Not yet on an invoice</option><option value="billed">On an invoice</option>
          </select>
          {canCharge && on && <button type="button" onClick={() => setAddingCharge(true)} style={btnPrimary}>Add manual charge</button>}
        </div>
      </div>
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "0 0 8px" }}>
        Not yet on an invoice: <strong>{money(totals.unbilled)}</strong> · On invoices: <strong>{money(totals.billed)}</strong>. The list shows the newest 500.
      </p>
      <div style={{ ...card, overflow: "hidden" }}>
        {charges.isLoading && <p style={{ padding: 12, margin: 0, fontSize: 13 }}>Loading…</p>}
        {!charges.isLoading && rows.length === 0 && <p style={{ padding: 12, margin: 0, fontSize: 13, color: "var(--hf-text-faint)" }}>No charges.</p>}
        {rows.map((c, i) => <ChargeLine key={c.id} c={c} first={i === 0} />)}
      </div>

      {switching && <ReasonModal title={on ? "Switch activity billing off" : "Switch activity billing on"} confirmLabel={on ? "Switch off" : "Switch on"} pending={toggle.isPending}
        error={toggle.error} onConfirm={r => toggle.mutate(r)} onClose={() => setSwitching(false)}
        intro={on ? "Charges already written stay and still go on the next invoice." : "From tonight, work done is charged at the prices in force. Days before a price started are never charged."} />}
      {addingPrice && <AddPrice base={base} onClose={() => setAddingPrice(false)} onDone={refresh} />}
      {addingCharge && <AddCharge base={base} onClose={() => setAddingCharge(false)} onDone={refresh} />}
    </div>
  )
}

export function ChargeLine({ c, first }: { c: ChargeRow; first: boolean }) {
  return (
    <div style={{ display: "flex", justifyContent: "space-between", gap: 10, padding: "9px 14px", fontSize: 12.5, borderTop: first ? "none" : "1px solid var(--hf-border-subtle)" }}>
      <span>
        {c.eventDate} · {c.description ?? eventLabel(c.eventType)}
        <span style={{ color: "var(--hf-text-faint)" }}> · {fmtQty(c.quantity)} × {price(c.unitPrice)}{c.invoiceId ? " · on an invoice" : ""}</span>
      </span>
      <strong>{money(c.amount)}</strong>
    </div>
  )
}

function AddPrice({ base, onClose, onDone }: { base: string; onClose: () => void; onDone: () => void }) {
  const [eventType, setEventType] = useState<string>(RATED_EVENTS[0])
  const [p, setP] = useState(""); const [from, setFrom] = useState(today()); const [note, setNote] = useState("")
  const save = useMutation({
    mutationFn: async () => apiClient.post(`${base}/activity-rates`, { eventType, unitPrice: parsePrice(p), effectiveFrom: from, note: note.trim() || null }),
    onSuccess: () => { onDone(); onClose() },
  })
  const problem = rateProblem(eventType, p, from, today(), note)
  return (
    <Modal title="Add a price" onClose={onClose}>
      <p style={{ fontSize: 12.5, color: "var(--hf-text-muted)", margin: "0 0 10px" }}>Starts today or later and replaces the current price from its start day. Prices are never edited afterwards.</p>
      <label style={labelStyle} htmlFor="ab-event">Price for</label>
      <select id="ab-event" value={eventType} onChange={e => setEventType(e.target.value)} style={{ ...inputStyle, width: "100%" }}>
        {RATED_EVENTS.map(e => <option key={e} value={e}>{eventLabel(e)}</option>)}
      </select>
      <label style={{ ...labelStyle, marginTop: 10 }} htmlFor="ab-price">Price each (rand, up to 4 decimals)</label>
      <input id="ab-price" inputMode="decimal" value={p} onChange={e => setP(e.target.value)} style={{ ...inputStyle, width: "100%" }} />
      <label style={{ ...labelStyle, marginTop: 10 }} htmlFor="ab-from">Starts</label>
      <input id="ab-from" type="date" min={today()} value={from} onChange={e => setFrom(e.target.value)} style={{ ...inputStyle, width: "100%" }} />
      <label style={{ ...labelStyle, marginTop: 10 }} htmlFor="ab-note">Note (optional)</label>
      <input id="ab-note" maxLength={MAX_NOTE} value={note} onChange={e => setNote(e.target.value)} style={{ ...inputStyle, width: "100%" }} />
      {problem && p !== "" && <p style={{ fontSize: 12, color: "var(--hf-danger-text)", margin: "8px 0 0" }}>{problem}</p>}
      <ErrorLine error={save.error} fallback="Couldn't add the price." />
      <div style={{ display: "flex", gap: 8, marginTop: 14 }}>
        <button type="button" onClick={onClose} style={{ ...btnGhost, flex: 1, justifyContent: "center" }}>Back</button>
        <button type="button" disabled={!!problem || save.isPending} onClick={() => save.mutate()} style={{ ...btnPrimary, flex: 1, justifyContent: "center", opacity: problem ? 0.5 : 1 }}>
          {save.isPending ? "Saving…" : "Add price"}</button>
      </div>
    </Modal>
  )
}

function AddCharge({ base, onClose, onDone }: { base: string; onClose: () => void; onDone: () => void }) {
  const [description, setDescription] = useState(""); const [q, setQ] = useState(""); const [p, setP] = useState(""); const [day, setDay] = useState(today())
  const save = useMutation({
    mutationFn: async () => apiClient.post(`${base}/activity-charges`, { description: description.trim(), quantity: parseQuantity(q), unitPrice: parsePrice(p), eventDate: day }),
    onSuccess: () => { onDone(); onClose() },
  })
  const problem = chargeProblem(description, q, p, day, today())
  const preview = chargePreview(q, p)
  return (
    <Modal title="Add a manual charge" onClose={onClose}>
      <p style={{ fontSize: 12.5, color: "var(--hf-text-muted)", margin: "0 0 10px" }}>For a named service such as labelling or special handling. It goes on the next invoice and is audited. It cannot be edited or deleted.</p>
      <label style={labelStyle} htmlFor="ac-desc">What was done</label>
      <input id="ac-desc" maxLength={MAX_DESCRIPTION} value={description} onChange={e => setDescription(e.target.value)} style={{ ...inputStyle, width: "100%" }} />
      <div style={{ display: "flex", gap: 10, marginTop: 10 }}>
        <div style={{ flex: 1 }}><label style={labelStyle} htmlFor="ac-qty">Quantity</label><input id="ac-qty" inputMode="decimal" value={q} onChange={e => setQ(e.target.value)} style={{ ...inputStyle, width: "100%" }} /></div>
        <div style={{ flex: 1 }}><label style={labelStyle} htmlFor="ac-price">Price each (rand)</label><input id="ac-price" inputMode="decimal" value={p} onChange={e => setP(e.target.value)} style={{ ...inputStyle, width: "100%" }} /></div>
      </div>
      <label style={{ ...labelStyle, marginTop: 10 }} htmlFor="ac-day">Day done</label>
      <input id="ac-day" type="date" max={today()} value={day} onChange={e => setDay(e.target.value)} style={{ ...inputStyle, width: "100%" }} />
      {preview != null && <p style={{ fontSize: 12.5, margin: "8px 0 0" }}>Comes to <strong>{money(preview)}</strong></p>}
      {problem && description !== "" && <p style={{ fontSize: 12, color: "var(--hf-danger-text)", margin: "8px 0 0" }}>{problem}</p>}
      <ErrorLine error={save.error} fallback="Couldn't add the charge." />
      <div style={{ display: "flex", gap: 8, marginTop: 14 }}>
        <button type="button" onClick={onClose} style={{ ...btnGhost, flex: 1, justifyContent: "center" }}>Back</button>
        <button type="button" disabled={!!problem || save.isPending} onClick={() => save.mutate()} style={{ ...btnPrimary, flex: 1, justifyContent: "center", opacity: problem ? 0.5 : 1 }}>
          {save.isPending ? "Saving…" : "Add charge"}</button>
      </div>
    </Modal>
  )
}
