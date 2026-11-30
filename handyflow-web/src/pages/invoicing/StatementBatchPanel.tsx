// Month-end statements: choose the date, see who gets one and who is skipped, then send. Sending needs a second click.
import { useState } from "react"
import { apiClient } from "../../api/client"
import { fmtR } from "./billing.logic"
import { DECISION_LABEL, lastMonthEnd, readPreview, readResult, resultText, willSend, type BatchPreview } from "./statementBatch.logic"

const input: React.CSSProperties = { padding: "8px 11px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 14, color: "var(--hf-text)", background: "var(--hf-surface)" }
const btn: React.CSSProperties = { padding: "7px 14px", borderRadius: 8, fontSize: 13, fontWeight: 600, cursor: "pointer", border: "none", background: "var(--hf-primary)", color: "var(--hf-text-on-solid)" }
const ghost: React.CSSProperties = { ...btn, background: "var(--hf-surface-muted)", color: "var(--hf-text)", border: "1px solid var(--hf-border)" }
const apiMsg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? fallback

export default function StatementBatchPanel() {
  const [open, setOpen] = useState(false)
  const [periodTo, setPeriodTo] = useState(lastMonthEnd(new Date()))
  const [preview, setPreview] = useState<BatchPreview | null>(null)
  const [confirm, setConfirm] = useState(false)
  const [busy, setBusy] = useState(false)
  const [msg, setMsg] = useState<{ text: string; bad: boolean } | null>(null)

  async function load(keepMsg = false) {
    setBusy(true); if (!keepMsg) setMsg(null); setConfirm(false)
    try {
      const r = await apiClient.get("/api/v1/invoicing/statements/preview", { params: { periodTo } })
      const p = readPreview(r?.data?.data ?? r?.data)
      setPreview(p)
      if (!p) setMsg({ text: "The list could not be read. Please try again.", bad: true })
    } catch (e) { setPreview(null); setMsg({ text: apiMsg(e, "The list could not be loaded."), bad: true }) }
    finally { setBusy(false) }
  }

  async function send() {
    setBusy(true); setMsg(null)
    try {
      const r = await apiClient.post("/api/v1/invoicing/statements/send", { periodTo })
      const res = readResult(r?.data?.data ?? r?.data)
      setConfirm(false)
      await load(true)
      setMsg({ text: res ? resultText(res) : "Sent.", bad: false })
    } catch (e) { setMsg({ text: apiMsg(e, "The statements could not be sent."), bad: true }) }
    finally { setBusy(false) }
  }

  if (!open) return <div style={{ marginBottom: 14 }}><button style={ghost} onClick={() => setOpen(true)}>Email month-end statements</button></div>

  const n = willSend(preview)
  return (
    <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, padding: 16, marginBottom: 16, display: "flex", flexDirection: "column", gap: 10 }}>
      <div style={{ display: "flex", gap: 10, alignItems: "end", flexWrap: "wrap" }}>
        <label style={{ display: "flex", flexDirection: "column", gap: 4, fontSize: 13, color: "var(--hf-text-muted)" }}>Statement as at
          <input style={input} type="date" aria-label="Statement date" value={periodTo} onChange={e => { setPeriodTo(e.target.value); setPreview(null); setConfirm(false) }} />
        </label>
        <button style={btn} onClick={() => load()} disabled={busy || !periodTo}>{busy ? "Working..." : "See who gets one"}</button>
        <button style={ghost} onClick={() => setOpen(false)}>Close</button>
      </div>
      <p style={{ margin: 0, fontSize: 12, color: "var(--hf-text-faint)" }}>
        Each customer who owes something gets their statement as a PDF, once for this date. Customers with no email address, or who asked not to be chased, are skipped.
      </p>
      {msg && <div role={msg.bad ? "alert" : "status"} style={{ fontSize: 13, color: msg.bad ? "var(--hf-danger-text)" : "var(--hf-text)" }}>{msg.text}</div>}
      {preview && (
        <>
          {preview.lines.length === 0 ? <div style={{ fontSize: 13 }}>No customer owes anything as at this date.</div> : (
            <table style={{ width: "100%", fontSize: 13, borderCollapse: "collapse" }}>
              <thead><tr><th align="left">Customer</th><th align="left">Email</th><th align="right">Owing</th><th align="left">Result</th></tr></thead>
              <tbody>
                {preview.lines.map(l => (
                  <tr key={l.customerId}>
                    <td>{l.name}</td><td>{l.email ?? "—"}</td><td align="right">{fmtR(l.balance)}</td>
                    <td style={{ color: l.decision === "SEND" ? "var(--hf-text)" : "var(--hf-text-faint)" }}>{DECISION_LABEL[l.decision] ?? l.decision}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
          {n > 0 && !confirm && <div><button style={btn} onClick={() => setConfirm(true)} disabled={busy}>Send {n} statement{n === 1 ? "" : "s"}</button></div>}
          {n > 0 && confirm && (
            <div style={{ display: "flex", gap: 10, alignItems: "center" }}>
              <span style={{ fontSize: 13 }}>Email {n} customer{n === 1 ? "" : "s"} now? This cannot be undone.</span>
              <button style={btn} onClick={send} disabled={busy}>Yes, send</button>
              <button style={ghost} onClick={() => setConfirm(false)} disabled={busy}>Cancel</button>
            </div>
          )}
          {preview.cut && <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>Only the first 500 are sent in one go. Run it again for the rest.</div>}
        </>
      )}
    </div>
  )
}
