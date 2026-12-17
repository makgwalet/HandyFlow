// Gift cards: sell one, look one up, see what is owed. The code is shown once, at the sale, and kept nowhere (not in storage, not in a cache).
import { useRef, useState } from "react"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { newKey } from "../fleet/idempotency"
import { getStoredTill, withTill } from "./posTill"
import { money } from "./posSalesReport"
import { referenceWarning } from "./posCardGuard"
import {
  SALE_METHODS, changeFor, liabilityTrouble, methodLabel, parseAmount, sellProblem, statusText,
  type CardView, type Liability, type SlipView, type Sold,
} from "./posGiftCard"

function message(e: unknown, fallback: string): string {
  return (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || fallback
}
const box = { border: "1px solid var(--hf-border)", borderRadius: 8, padding: 12, marginBottom: 16 } as const
const label = { display: "block", fontSize: 12, marginBottom: 2 } as const

function Sell() {
  const [method, setMethod] = useState<string>("CASH")
  const [amount, setAmount] = useState(""); const [tendered, setTendered] = useState(""); const [reference, setReference] = useState("")
  const [busy, setBusy] = useState(false); const [error, setError] = useState<string | null>(null)
  const [sold, setSold] = useState<Sold | null>(null)
  const [slip, setSlip] = useState<SlipView | null>(null)
  const key = useRef(newKey())
  const frame = useRef<HTMLIFrameElement>(null)

  async function submit(e: React.FormEvent) {
    e.preventDefault()
    const why = sellProblem(method, amount, tendered, reference)
    if (why) { setError(why); return }
    setBusy(true); setError(null)
    try {
      const body = { amount: parseAmount(amount), paymentMethod: method, amountTendered: method === "CASH" ? parseAmount(tendered) : null,
        reference: method === "CASH" ? null : reference.trim(), clientKey: key.current }
      const r = await apiClient.post("/api/v1/pos/cards/sell", body, withTill(getStoredTill()))
      setSold((r.data?.data ?? r.data) as Sold)
      key.current = newKey(); setAmount(""); setTendered(""); setReference("")
    } catch (err) { setError(message(err, "The card could not be sold. Nothing was taken if you see this; check before trying again.")) } finally { setBusy(false) }
  }

  async function showSlip() {
    if (!sold) return
    setError(null)
    try { const r = await apiClient.get(`/api/v1/pos/cards/${sold.card.id}/slip`); setSlip((r.data?.data ?? r.data) as SlipView) }
    catch (err) { setError(message(err, "The slip could not be loaded.")) }
  }

  function done() { setSold(null); setSlip(null) }   // the code leaves the screen, and the page, for good

  if (sold) {
    return (
      <div style={box}>
        <h3 style={{ margin: "0 0 8px", fontSize: 15 }}>Card sold: {sold.card.maskedCode}</h3>
        {sold.repeat || !sold.code ? (
          <p role="alert" style={{ color: "#b91c1c", fontSize: 13 }}>
            This sale had already been made, so the code cannot be shown again. If the customer does not have it, cancel that card and sell another.
          </p>
        ) : (
          <>
            <p style={{ fontSize: 12, margin: "0 0 4px" }}>Give the customer this code now. <strong>It is shown only once</strong> and is not kept anywhere you can look it up.</p>
            <div data-testid="card-code" style={{ fontFamily: "monospace", fontSize: 28, letterSpacing: 2, padding: "8px 0", userSelect: "all" }}>{sold.code}</div>
          </>
        )}
        <p style={{ fontSize: 13 }}>Value {money(Number(sold.card.faceValue))}{Number(sold.change) > 0 && <> · change to give <strong>{money(Number(sold.change))}</strong></>}{sold.slipNumber && <> · slip {sold.slipNumber}</>}</p>
        {error && <p role="alert" style={{ color: "#b91c1c", fontSize: 12 }}>{error}</p>}
        {sold.slipNumber && !slip && <button type="button" onClick={showSlip}>Show slip</button>}
        {slip && (
          <div>
            <iframe ref={frame} title="Till slip" srcDoc={slip.html} style={{ width: 320, height: 360, border: "1px solid var(--hf-border)", background: "#fff" }} />
            <div><button type="button" onClick={() => frame.current?.contentWindow?.print()}>Print slip</button></div>
          </div>
        )}
        <div style={{ marginTop: 12 }}><button type="button" onClick={done}>Done</button></div>
      </div>
    )
  }

  const warn = method !== "CASH" ? referenceWarning(reference) : null
  const change = changeFor(method, amount, tendered)
  return (
    <form onSubmit={submit} style={box}>
      <h3 style={{ margin: "0 0 8px", fontSize: 15 }}>Sell a gift card</h3>
      <div style={{ display: "flex", gap: 12, flexWrap: "wrap" }}>
        <div><label style={label} htmlFor="gc-amount">Card value (R)</label><input id="gc-amount" inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} /></div>
        <div>
          <label style={label} htmlFor="gc-method">Paid by</label>
          <select id="gc-method" value={method} onChange={(e) => setMethod(e.target.value)}>{SALE_METHODS.map((m) => <option key={m} value={m}>{methodLabel(m)}</option>)}</select>
        </div>
        {method === "CASH"
          ? <div><label style={label} htmlFor="gc-tendered">Cash handed over (R)</label><input id="gc-tendered" inputMode="decimal" value={tendered} onChange={(e) => setTendered(e.target.value)} />
              {change > 0 && <div style={{ fontSize: 12 }}>Change: {money(change)}</div>}</div>
          : <div><label style={label} htmlFor="gc-ref">Approval or reference</label><input id="gc-ref" value={reference} onChange={(e) => setReference(e.target.value)} autoComplete="off" />
              {warn && <div role="alert" style={{ fontSize: 12, color: "#b91c1c", maxWidth: 260 }}>{warn}</div>}</div>}
      </div>
      {error && <p role="alert" style={{ color: "#b91c1c", fontSize: 12 }}>{error}</p>}
      <p style={{ fontSize: 11, opacity: 0.7 }}>A gift card is not goods: it is not on the sale screen, carries no VAT, and is not revenue. Cash goes into the open drawer, so a drawer must be open.</p>
      <button type="submit" disabled={busy}>{busy ? "Selling…" : "Sell card"}</button>
    </form>
  )
}

function Lookup() {
  const [code, setCode] = useState(""); const [card, setCard] = useState<CardView | null>(null)
  const [error, setError] = useState<string | null>(null); const [busy, setBusy] = useState(false)
  async function submit(e: React.FormEvent) {
    e.preventDefault()
    if (!code.trim()) { setError("Enter the card's code"); return }
    setBusy(true); setError(null); setCard(null)
    try { const r = await apiClient.post("/api/v1/pos/cards/lookup", { code: code.trim() }); setCard((r.data?.data ?? r.data) as CardView) }
    catch (err) { setError(message(err, "That card could not be looked up.")) } finally { setBusy(false); setCode("") }   // the typed code is cleared either way
  }
  return (
    <form onSubmit={submit} style={box}>
      <h3 style={{ margin: "0 0 8px", fontSize: 15 }}>Check a card's balance</h3>
      <label style={label} htmlFor="gc-code">Card code</label>
      <input id="gc-code" value={code} onChange={(e) => setCode(e.target.value)} autoComplete="off" placeholder="GC-XXXX-XXXX-XXXX" />{" "}
      <button type="submit" disabled={busy}>{busy ? "Looking…" : "Look up"}</button>
      {error && <p role="alert" style={{ color: "#b91c1c", fontSize: 12 }}>{error}</p>}
      {card && (
        <div style={{ marginTop: 8, fontSize: 13 }}>
          <div><strong>{card.maskedCode}</strong> · {card.kind === "STORE_CREDIT" ? "Store credit" : "Gift card"}</div>
          <div>Balance <strong>{money(Number(card.balance))}</strong> of {money(Number(card.faceValue))}</div>
          <div>{statusText(card)}{card.expiresAt && <> · expires {new Date(card.expiresAt).toLocaleDateString("en-ZA")}</>}</div>
        </div>
      )}
    </form>
  )
}

function Owed() {
  const canRun = usePermission("POS_CARD_ISSUE")
  const [l, setL] = useState<Liability | null>(null); const [error, setError] = useState<string | null>(null)
  const [arm, setArm] = useState(false); const [note, setNote] = useState<string | null>(null)
  async function load() {
    setError(null)
    try { const r = await apiClient.get("/api/v1/pos/cards/liability"); setL((r.data?.data ?? r.data) as Liability) } catch (err) { setError(message(err, "Could not load what is owed.")); setL(null) }
  }
  async function expire() {
    setArm(false); setError(null); setNote(null)
    try {
      const r = await apiClient.post("/api/v1/pos/cards/expire-due"); const x = (r.data?.data ?? r.data) as { cardsExpired: number; amountExpired: number | string }
      setNote(`${x.cardsExpired} card(s) expired, ${money(Number(x.amountExpired))}. Tell your accountant: nothing is posted to the accounts yet.`); await load()
    } catch (err) { setError(message(err, "The expiry run failed.")) }
  }
  const trouble = l ? liabilityTrouble(l) : null
  return (
    <div style={box}>
      <h3 style={{ margin: "0 0 8px", fontSize: 15 }}>What is owed on cards</h3>
      <button type="button" onClick={load}>{l ? "Refresh" : "Show"}</button>
      {error && <p role="alert" style={{ color: "#b91c1c", fontSize: 12 }}>{error}</p>}
      {note && <p role="status" style={{ fontSize: 12 }}>{note}</p>}
      {trouble && <p role="alert" style={{ color: "#b91c1c", fontSize: 13, fontWeight: 600 }}>{trouble}</p>}
      {l && (
        <div style={{ fontSize: 13, marginTop: 8 }}>
          <div>Outstanding <strong>{money(Number(l.outstanding))}</strong> · expiring in 30 days {money(Number(l.expiringIn30Days))} · past expiry, not yet expired {money(Number(l.dueToExpire))}</div>
          <table style={{ borderCollapse: "collapse", marginTop: 6 }}>
            <thead><tr><th align="left">Kind</th><th align="left">Status</th><th align="right">Cards</th><th align="right">Balance</th></tr></thead>
            <tbody>{l.rows.map((r) => <tr key={r.kind + r.status}><td>{r.kind === "STORE_CREDIT" ? "Store credit" : "Gift card"}</td><td>{r.status}</td><td align="right">{r.cards}</td><td align="right">{money(Number(r.balance))}</td></tr>)}</tbody>
          </table>
          <p style={{ fontSize: 11, opacity: 0.7 }}>These are amounts the business owes customers. They are not posted to the accounts yet; your accountant needs them.</p>
          {canRun && (arm
            ? <span>Expire every card past its date? <button type="button" onClick={expire}>Yes, expire them</button> <button type="button" onClick={() => setArm(false)}>No</button></span>
            : <button type="button" onClick={() => setArm(true)}>Expire cards past their date…</button>)}
        </div>
      )}
    </div>
  )
}

export default function PosGiftCards() {
  const canSell = usePermission("POS_CARD_ISSUE")
  const canLook = usePermission("POS_SELL")
  const canOwed = usePermission("POS_CARD_ISSUE") || usePermission("POS_CARD_ADJUST") || usePermission("POS_MANAGE") || usePermission("POS_ADMIN")
  return (
    <div style={{ maxWidth: 760 }}>
      <h2 style={{ margin: "0 0 4px", fontSize: 18 }}>Gift cards</h2>
      <p style={{ fontSize: 12, opacity: 0.7, margin: "0 0 12px" }}>
        Gift cards and store credit are off until the owner turns them on in settings. Their money is not in the accounts yet, so keep them off in a real business until that is finished.
      </p>
      {canSell && <Sell />}
      {(canLook || canSell) && <Lookup />}
      {canOwed && <Owed />}
      {!canSell && !canLook && !canOwed && <p style={{ fontSize: 13 }}>You do not have access to gift cards.</p>}
    </div>
  )
}
