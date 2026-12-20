// Gift cards: sell one, look one up, see what is owed. The code is shown once, at the sale, and kept nowhere (not in storage, not in a cache).
import { useEffect, useRef, useState } from "react"
import { apiClient } from "../../api/client"
import { usePermission, usePermissions } from "../../hooks/usePermission"
import { newKey } from "../fleet/idempotency"
import { getStoredTill, withTill } from "./posTill"
import { money } from "./posSalesReport.logic"
import { referenceWarning } from "./posCardGuard"
import { PosCardActions } from "./PosCardActions"
import { PosCreditsWaiting } from "./PosCreditsWaiting"
import {
  SALE_METHODS, adjustmentProblem, adjustmentStatusText, changeFor, liabilityTrouble, methodLabel, parseAmount, parseChange, sellProblem, settingsFromForm, statusText,
  type AdjustmentView, type CardSettings, type CardView, type Liability, type SlipView, type Sold,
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
  const canAdjust = usePermission("POS_CARD_ADJUST")
  const [askOpen, setAskOpen] = useState(false); const [change, setChange] = useState(""); const [why, setWhy] = useState("")
  const [askNote, setAskNote] = useState<string | null>(null); const [askError, setAskError] = useState<string | null>(null)
  const [code, setCode] = useState(""); const [card, setCard] = useState<CardView | null>(null)
  const [error, setError] = useState<string | null>(null); const [busy, setBusy] = useState(false)
  async function submit(e: React.FormEvent) {
    e.preventDefault()
    if (!code.trim()) { setError("Enter the card's code"); return }
    setBusy(true); setError(null); setCard(null); setAskOpen(false); setAskNote(null); setAskError(null)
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
          {canAdjust && card.status === "ACTIVE" && !askOpen && <div style={{ marginTop: 6 }}><button type="button" onClick={() => setAskOpen(true)}>Ask to change this balance…</button></div>}
          {askOpen && (
            <div style={{ marginTop: 6 }}>
              <label style={label} htmlFor="gc-adj-change">Change (R, minus to take off)</label><input id="gc-adj-change" inputMode="decimal" value={change} onChange={(e) => setChange(e.target.value)} />
              <label style={label} htmlFor="gc-adj-reason">Why</label><input id="gc-adj-reason" value={why} maxLength={200} onChange={(e) => setWhy(e.target.value)} />{" "}
              <button type="button" onClick={async () => {
                const problem = adjustmentProblem(change, why)
                if (problem) { setAskError(problem); return }
                setAskError(null)
                try {
                  await apiClient.post(`/api/v1/pos/cards/${card.id}/adjustments`, { change: parseChange(change), reason: why.trim() })
                  setAskNote("Asked. Nothing has changed: someone else must approve it under Balance changes."); setAskOpen(false); setChange(""); setWhy("")
                } catch (err) { setAskError(message(err, "The request could not be made.")) }
              }}>Send for approval</button>{" "}
              <button type="button" onClick={() => setAskOpen(false)}>Cancel</button>
              {askError && <p role="alert" style={{ color: "#b91c1c", fontSize: 12 }}>{askError}</p>}
            </div>
          )}
          {askNote && <p role="status" style={{ fontSize: 12 }}>{askNote}</p>}
          <PosCardActions card={card} onChanged={setCard} />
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

function Adjustments() {
  const [rows, setRows] = useState<AdjustmentView[] | null>(null); const [error, setError] = useState<string | null>(null)
  const [notes, setNotes] = useState<Record<string, string>>({}); const [busy, setBusy] = useState<string | null>(null); const [done, setDone] = useState<string | null>(null)
  async function load(keepMessage = false) {
    try { const r = await apiClient.get("/api/v1/pos/cards/adjustments"); setRows((r.data?.data ?? r.data) as AdjustmentView[]); if (!keepMessage) setError(null) }
    catch (err) { setError(message(err, "Could not load the requests.")); setRows(null) }
  }
  useEffect(() => { void load() }, [])
  async function decide(row: AdjustmentView, verb: "approve" | "reject") {
    const note = (notes[row.id] ?? "").trim()
    if (verb === "reject" && !note) { setError("Say why it is refused"); return }
    setBusy(row.id); setError(null); setDone(null)
    try {
      await apiClient.post(`/api/v1/pos/cards/adjustments/${row.id}/${verb}`, { note: note || null })
      setDone(verb === "approve" ? "Approved. The balance has changed. Tell your accountant: nothing is posted to the accounts yet." : "Refused. Nothing changed.")
    } catch (err) { setError(message(err, "That could not be done.")) } finally { setBusy(null); await load(true) }
  }
  return (
    <div style={box}>
      <h3 style={{ margin: "0 0 8px", fontSize: 15 }}>Balance changes waiting for approval</h3>
      <p style={{ fontSize: 12, opacity: 0.7, margin: "0 0 8px" }}>A balance is only changed when a different person from the one who asked approves it.</p>
      {error && <p role="alert" style={{ color: "#b91c1c", fontSize: 12 }}>{error}</p>}
      {done && <p role="status" style={{ fontSize: 12 }}>{done}</p>}
      {rows && rows.length === 0 && <p style={{ fontSize: 13 }}>Nothing is waiting.</p>}
      {rows && rows.map((r) => (
        <div key={r.id} style={{ borderTop: "1px solid var(--hf-border)", padding: "8px 0", fontSize: 13 }}>
          <div><strong>{r.maskedCode ?? "Card"}</strong> · {Number(r.change) > 0 ? "add" : "take off"} <strong>{money(Math.abs(Number(r.change)))}</strong> · {adjustmentStatusText(r.status)}</div>
          <div style={{ fontSize: 12 }}>"{r.reason}" · asked by {r.requestedBy ?? "someone"} on {new Date(r.requestedAt).toLocaleDateString("en-ZA")}</div>
          <input aria-label={`Note for ${r.id}`} placeholder="Note (needed to refuse)" maxLength={200} value={notes[r.id] ?? ""} onChange={(e) => setNotes({ ...notes, [r.id]: e.target.value })} />{" "}
          <button type="button" disabled={busy !== null} onClick={() => decide(r, "approve")}>Approve</button>{" "}
          <button type="button" disabled={busy !== null} onClick={() => decide(r, "reject")}>Refuse</button>
        </div>
      ))}
    </div>
  )
}

function Settings() {
  const [f, setF] = useState({ enabled: false, lockFailures: "", lockMinutes: "", maxSingle: "", maxDaily: "", expiryMonths: "" })
  const [loaded, setLoaded] = useState(false); const [error, setError] = useState<string | null>(null); const [saved, setSaved] = useState(false)
  useEffect(() => {
    apiClient.get("/api/v1/pos/cards/settings").then((r) => {
      const s = (r.data?.data ?? r.data) as CardSettings
      setF({ enabled: s.enabled, lockFailures: s.lockFailures?.toString() ?? "", lockMinutes: s.lockMinutes?.toString() ?? "", maxSingle: s.maxSingle?.toString() ?? "",
        maxDaily: s.maxDaily?.toString() ?? "", expiryMonths: s.expiryMonths?.toString() ?? "" }); setLoaded(true)
    }).catch((err) => setError(message(err, "Could not load the settings.")))
  }, [])
  async function save(e: React.FormEvent) {
    e.preventDefault(); setSaved(false)
    const r = settingsFromForm(f)
    if (!r.ok) { setError(r.problem); return }
    setError(null)
    try { await apiClient.put("/api/v1/pos/cards/settings", r.value); setSaved(true) } catch (err) { setError(message(err, "The settings could not be saved.")) }
  }
  const set = (k: keyof typeof f) => (e: React.ChangeEvent<HTMLInputElement>) => setF({ ...f, [k]: e.target.value })
  return (
    <form onSubmit={save} style={box}>
      <h3 style={{ margin: "0 0 8px", fontSize: 15 }}>Gift card settings</h3>
      <p style={{ fontSize: 12, opacity: 0.7, margin: "0 0 8px" }}>
        There are no built-in numbers: you choose them. Leave a limit blank for none. An expiry must be at least 36 months (the Consumer Protection Act keeps a gift card valid for three years); blank means it never expires. Cards also need the code secret set on the server before they can be turned on.
        Keep them off in a real business until their money reaches the accounts.
      </p>
      <label style={{ fontSize: 13 }}><input type="checkbox" checked={f.enabled} onChange={(e) => setF({ ...f, enabled: e.target.checked })} /> Gift cards are on</label>
      <div style={{ display: "flex", gap: 12, flexWrap: "wrap", marginTop: 8 }}>
        <div><label style={label} htmlFor="gs-lf">Wrong codes before a lock</label><input id="gs-lf" inputMode="numeric" value={f.lockFailures} onChange={set("lockFailures")} /></div>
        <div><label style={label} htmlFor="gs-lm">Lock lasts (minutes)</label><input id="gs-lm" inputMode="numeric" value={f.lockMinutes} onChange={set("lockMinutes")} /></div>
        <div><label style={label} htmlFor="gs-ms">Most one card may hold (R)</label><input id="gs-ms" inputMode="decimal" value={f.maxSingle} onChange={set("maxSingle")} /></div>
        <div><label style={label} htmlFor="gs-md">Most sold in a day (R)</label><input id="gs-md" inputMode="decimal" value={f.maxDaily} onChange={set("maxDaily")} /></div>
        <div><label style={label} htmlFor="gs-em">Cards expire after (months)</label><input id="gs-em" inputMode="numeric" value={f.expiryMonths} onChange={set("expiryMonths")} /></div>
      </div>
      {error && <p role="alert" style={{ color: "#b91c1c", fontSize: 12 }}>{error}</p>}
      {saved && <p role="status" style={{ fontSize: 12 }}>Saved.</p>}
      <button type="submit" disabled={!loaded}>Save settings</button>
    </form>
  )
}

export default function PosGiftCards() {
  const canSell = usePermission("POS_CARD_ISSUE")
  const canLook = usePermission("POS_SELL")
  const canAdjust = usePermission("POS_CARD_ADJUST")
  const canSettings = usePermission("POS_ADMIN")
  const canOwed = usePermissions(["POS_CARD_ISSUE", "POS_CARD_ADJUST", "POS_MANAGE", "POS_ADMIN"])
  return (
    <div style={{ maxWidth: 760 }}>
      <h2 style={{ margin: "0 0 4px", fontSize: 18 }}>Gift cards</h2>
      <p style={{ fontSize: 12, opacity: 0.7, margin: "0 0 12px" }}>
        Gift cards and store credit are off until the owner turns them on in settings. Their money is not in the accounts yet, so keep them off in a real business until that is finished.
      </p>
      {canSell && <Sell />}
      {(canLook || canSell) && <Lookup />}
      {canOwed && <Owed />}
      {canSell && <PosCreditsWaiting />}
      {canAdjust && <Adjustments />}
      {canSettings && <Settings />}
      {!canSell && !canLook && !canOwed && !canAdjust && !canSettings && <p style={{ fontSize: 13 }}>You do not have access to gift cards.</p>}
    </div>
  )
}
