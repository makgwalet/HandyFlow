// The page behind a confirmation link. No login: the secret in the link is the credential. Opening it changes nothing; only the
// button answers, once. The page says who is asking and about what, and nothing else about the firm's work.
import { useEffect, useState } from "react"
import { useParams } from "react-router-dom"
import { apiClient } from "../../api/client"
import { color, radius, space } from "../accountant-portal/portal-theme"

interface View { firmName: string | null; clientName: string; type: string; partyName: string; accountRef: string | null; currency: string | null; amount: number | null; amountShown: boolean }
const unwrap = (r: any) => r?.data?.data ?? r?.data
const TYPE: Record<string, string> = { BANK: "bank balance", DEBTOR: "amount owed to them", CREDITOR: "amount they owe", LEGAL: "legal matters", OTHER: "balance or information" }
const field: React.CSSProperties = { width: "100%", boxSizing: "border-box", padding: "8px 10px", border: `1px solid ${color.border}`, borderRadius: radius.md, fontSize: 14 }
const label: React.CSSProperties = { display: "block", fontSize: 13, fontWeight: 600, color: color.ink, margin: `${space(4)} 0 ${space(1)}` }

export default function ConfirmationAnswerPage() {
  const { token } = useParams<{ token: string }>()
  const [v, setV] = useState<View | null>(null)
  const [invalid, setInvalid] = useState(false)
  const [done, setDone] = useState(false)
  const [error, setError] = useState("")
  const [busy, setBusy] = useState(false)
  const [agrees, setAgrees] = useState<boolean | null>(null)
  const [amount, setAmount] = useState("")
  const [name, setName] = useState("")
  const [role, setRole] = useState("")
  const [comment, setComment] = useState("")

  useEffect(() => {
    if (!token) { setInvalid(true); return }
    apiClient.get(`/api/v1/audit-practice/public/confirmations/${encodeURIComponent(token)}`).then(r => setV(unwrap(r))).catch(() => setInvalid(true))
  }, [token])

  const needAmount = !!v && (!v.amountShown || agrees === false)
  const problem =
    agrees === null ? "Say whether the balance is correct" :
    !name.trim() ? "Give your name" :
    needAmount && amount.trim() === "" ? "Enter the amount you confirm" :
    agrees === false && !comment.trim() ? "Say briefly why it differs" : null

  const submit = async () => {
    if (!token || problem) return
    setBusy(true); setError("")
    try {
      await apiClient.post(`/api/v1/audit-practice/public/confirmations/${encodeURIComponent(token)}`, {
        agrees, amount: amount.trim() === "" ? null : Number(amount), name: name.trim(), role: role.trim() || null, comment: comment.trim() || null,
      })
      setDone(true)
    } catch (e: any) {
      setError(e?.response?.data?.message ?? "We could not save your answer. Please try again, or contact the firm that asked.")
    } finally { setBusy(false) }
  }

  return (
    <div style={{ minHeight: "100vh", background: color.borderLight, display: "flex", justifyContent: "center", padding: `${space(10)} ${space(4)}` }}>
      <div style={{ width: "100%", maxWidth: 520, background: color.surface, border: `1px solid ${color.border}`, borderRadius: radius.lg, padding: space(7), alignSelf: "flex-start" }}>
        {invalid && (<>
          <h1 style={{ fontSize: 20, fontWeight: 800, color: color.ink, marginTop: 0 }}>This link is no longer open</h1>
          <p style={{ fontSize: 14, color: color.muted }}>It may have been used already, withdrawn or expired. Please contact the firm that sent it.</p>
        </>)}
        {v && done && (<>
          <h1 style={{ fontSize: 20, fontWeight: 800, color: color.ink, marginTop: 0 }}>Thank you</h1>
          <p style={{ fontSize: 14, color: color.muted }}>Your answer has been sent to {v.firmName ?? "the firm"}. You can close this page.</p>
        </>)}
        {v && !done && (<>
          <h1 style={{ fontSize: 20, fontWeight: 800, color: color.ink, marginTop: 0 }}>Audit confirmation request</h1>
          <p style={{ fontSize: 14, color: color.ink }}>
            {v.firmName ?? "An audit firm"} is auditing <strong>{v.clientName}</strong> and asks <strong>{v.partyName}</strong> to confirm the {TYPE[v.type] ?? "balance"}
            {v.accountRef ? <> for account <strong>{v.accountRef}</strong></> : null}.
          </p>
          {v.amountShown && v.amount !== null && <p style={{ fontSize: 14, color: color.ink }}>According to {v.clientName}'s records: <strong>{v.currency ?? ""} {v.amount.toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })}</strong></p>}
          <p style={{ fontSize: 12, color: color.muted }}>Only answer if you are able to speak for {v.partyName}. Your answer goes to the firm; it is reviewed before it is recorded.</p>

          {v.amountShown && (<>
            <span style={label}>Is this amount correct?</span>
            <label style={{ marginRight: space(5), fontSize: 14 }}><input type="radio" name="agree" checked={agrees === true} onChange={() => setAgrees(true)} /> Yes, it is correct</label>
            <label style={{ fontSize: 14 }}><input type="radio" name="agree" checked={agrees === false} onChange={() => setAgrees(false)} /> No, it differs</label>
          </>)}
          {!v.amountShown && (<>
            <span style={label}>The records of {v.partyName} agree with the details above</span>
            <label style={{ marginRight: space(5), fontSize: 14 }}><input type="radio" name="agree" checked={agrees === true} onChange={() => setAgrees(true)} /> Yes</label>
            <label style={{ fontSize: 14 }}><input type="radio" name="agree" checked={agrees === false} onChange={() => setAgrees(false)} /> No</label>
          </>)}

          {needAmount && (<>
            <label style={label} htmlFor="conf-amount">Amount according to your records{v.currency ? ` (${v.currency})` : ""}</label>
            <input id="conf-amount" style={field} inputMode="decimal" value={amount} onChange={e => setAmount(e.target.value)} />
          </>)}
          <label style={label} htmlFor="conf-comment">Comment{agrees === false ? " (required)" : " (optional)"}</label>
          <textarea id="conf-comment" style={{ ...field, minHeight: 70 }} value={comment} onChange={e => setComment(e.target.value)} />
          <label style={label} htmlFor="conf-name">Your name</label>
          <input id="conf-name" style={field} value={name} onChange={e => setName(e.target.value)} />
          <label style={label} htmlFor="conf-role">Your position (optional)</label>
          <input id="conf-role" style={field} value={role} onChange={e => setRole(e.target.value)} />

          {error && <p role="alert" style={{ fontSize: 13, color: color.redText }}>{error}</p>}
          <div style={{ marginTop: space(5), display: "flex", gap: space(3), alignItems: "center" }}>
            <button disabled={!!problem || busy} onClick={submit}
              style={{ padding: `${space(3)} ${space(5)}`, borderRadius: radius.md, fontWeight: 700, fontSize: 14, cursor: "pointer", background: color.navy, color: "#fff", border: "none", opacity: problem || busy ? 0.6 : 1 }}>
              Send my answer
            </button>
            {problem && <span style={{ fontSize: 12, color: color.muted }}>{problem}</span>}
          </div>
          <p style={{ fontSize: 12, color: color.muted }}>You can answer once. To correct something afterwards, contact the firm.</p>
        </>)}
      </div>
    </div>
  )
}
