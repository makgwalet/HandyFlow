// Each client's look for payslips and tax certificate copies: accent colour, paper, print size, footer message, optional sections.
// The logo is the client's own logo, set where the client is edited. A preview shows a sample before anything is saved.
import { useEffect, useState } from "react"
import { payrollBureauApi } from "../../api/payrollBureau.api"
import type { DesignResponse, DesignSettings } from "../../types/payDesign.types"
import type { PayClient } from "../../types/payrollBureau.types"
import { Empty, ErrorBox } from "./ui"
import { INK, MUTED, inputStyle, btnPrimary, btnSecondary, pageTitle, fmtD } from "./uiStyles"
import { designProblem, sameDesign } from "./designHelpers"

const message = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback

export function BureauDesignPage() {
  const [clients, setClients] = useState<PayClient[] | null>(null)
  const [clientId, setClientId] = useState("")
  useEffect(() => { payrollBureauApi.getClients(0, 200).then(r => setClients(r.content)).catch(() => setClients([])) }, [])
  return (
    <div>
      <h1 style={pageTitle}>Payslip design</h1>
      <p style={{ margin: "4px 0 16px", fontSize: 13, color: MUTED }}>
        Set how each client's payslips and tax certificate copies look. A design changes the look and the optional sections only; the amounts never change.
        A saved design applies to every payslip and certificate copy made from then on, including a payslip downloaded again later.
      </p>
      <label style={{ fontSize: 12, color: MUTED, display: "block", marginBottom: 12 }}>Client{" "}
        <select aria-label="Client" style={{ ...inputStyle, width: "auto" }} value={clientId} onChange={e => setClientId(e.target.value)}>
          <option value="">{clients === null ? "Loading…" : "Choose a client…"}</option>
          {(clients ?? []).map(c => <option key={c.id} value={c.id}>{c.tradingName}</option>)}
        </select>
      </label>
      {clientId && <DesignEditor key={clientId} clientId={clientId} />}
    </div>
  )
}

function DesignEditor({ clientId }: { clientId: string }) {
  const [loaded, setLoaded] = useState<{ data?: DesignResponse; error?: string } | null>(null)
  const [draft, setDraft] = useState<DesignSettings | null>(null)
  const [busy, setBusy] = useState(false)
  const [note, setNote] = useState("")
  const [error, setError] = useState("")
  useEffect(() => {
    payrollBureauApi.getDesign(clientId)
      .then(data => { setLoaded({ data }); setDraft(data) })
      .catch(e => setLoaded({ error: message(e, "Could not load the design") }))
  }, [clientId])

  if (!loaded) return <Empty text="Loading…" />
  if (loaded.error || !loaded.data || !draft) return <ErrorBox text={loaded.error ?? "Could not load the design"} />
  const saved = loaded.data
  const problem = designProblem(draft)
  const unchanged = sameDesign(draft, saved)
  const set = <K extends keyof DesignSettings>(k: K, v: DesignSettings[K]) => setDraft({ ...draft, [k]: v })

  const preview = async (document: "PAYSLIP" | "CERTIFICATE") => {
    setError(""); setNote("")
    try {
      const blob = await payrollBureauApi.previewDesign(clientId, document, draft)
      window.open(window.URL.createObjectURL(blob), "_blank")
    } catch (e) { setError(message(e, "Could not make the preview")) }
  }
  const save = async () => {
    setBusy(true); setError(""); setNote("")
    try {
      const data = await payrollBureauApi.saveDesign(clientId, draft)
      setLoaded({ data }); setDraft(data); setNote("Saved. It applies to payslips and certificate copies made from now on.")
    } catch (e) { setError(message(e, "Could not save the design")) }
    finally { setBusy(false) }
  }
  const check = (label: string, key: "employerContributions" | "leaveBalances" | "taxReferences" | "bankDetails", help: string) => (
    <label style={{ display: "flex", gap: 8, alignItems: "flex-start" }}>
      <input aria-label={label} type="checkbox" checked={draft[key]} onChange={e => set(key, e.target.checked)} />
      <span>{label}<span style={{ display: "block", color: MUTED, fontSize: 12 }}>{help}</span></span>
    </label>
  )

  return (
    <div style={{ display: "grid", gap: 12, fontSize: 13, color: INK, maxWidth: 520 }}>
      {!saved.saved && <div style={{ color: MUTED }}>No design saved for this client yet. These are the standard settings.</div>}
      {saved.saved && saved.updatedAt && <div style={{ color: MUTED, fontSize: 12 }}>Last saved {fmtD(saved.updatedAt)}{saved.updatedByName ? ` by ${saved.updatedByName}` : ""}.</div>}
      <div style={{ color: MUTED, fontSize: 12 }}>{saved.hasLogo ? "The client's logo prints at the top." : "No logo is set for this client, so the client's name prints at the top."}</div>
      <label>Accent colour (headings)
        <div style={{ display: "flex", gap: 8, alignItems: "center" }}>
          <input aria-label="Accent colour picker" type="color" value={/^#[0-9A-Fa-f]{6}$/.test(draft.accent) ? draft.accent : "#1F3A5F"} onChange={e => set("accent", e.target.value.toUpperCase())} />
          <input aria-label="Accent colour" style={{ ...inputStyle, width: 110 }} value={draft.accent} onChange={e => set("accent", e.target.value)} />
        </div>
      </label>
      <label>Paper
        <select aria-label="Paper" style={inputStyle} value={draft.paper} onChange={e => set("paper", e.target.value as DesignSettings["paper"])}>
          <option value="A4">A4</option><option value="A5">A5</option>
        </select>
      </label>
      <label>Print size
        <select aria-label="Print size" style={inputStyle} value={draft.fontSize} onChange={e => set("fontSize", e.target.value as DesignSettings["fontSize"])}>
          <option value="NORMAL">Normal</option><option value="LARGE">Large</option>
        </select>
      </label>
      <label>Footer message (optional, one line)
        <input aria-label="Footer message" style={inputStyle} maxLength={200} value={draft.footer ?? ""} onChange={e => set("footer", e.target.value)} />
      </label>
      <div style={{ display: "grid", gap: 8 }}>
        <div style={{ fontWeight: 700 }}>Sections</div>
        {check("Employer contributions", "employerContributions", "UIF and SDL the employer pays, shown for information on the payslip.")}
        {check("Leave balances", "leaveBalances", "What the employee has left of each kind of leave, as at the day the payslip is made.")}
        {check("Tax references", "taxReferences", "The employer's PAYE and UIF reference numbers.")}
        {check("Bank details", "bankDetails", "The bank and the last four digits of the account the pay goes into.")}
      </div>
      <div style={{ color: MUTED, fontSize: 12 }}>Earnings, deductions and net pay always print.</div>
      {problem && <div role="alert" style={{ color: "var(--hf-danger-text)" }}>{problem}</div>}
      {error && <div role="alert" style={{ color: "var(--hf-danger-text)" }}>{error}</div>}
      {note && <div role="status" style={{ color: MUTED }}>{note}</div>}
      <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
        <button style={btnSecondary} disabled={!!problem} onClick={() => preview("PAYSLIP")}>Preview payslip</button>
        <button style={btnSecondary} disabled={!!problem} onClick={() => preview("CERTIFICATE")}>Preview tax certificate copy</button>
        <button style={btnPrimary} disabled={busy || !!problem || unchanged} onClick={save}>Save design</button>
      </div>
      <div style={{ color: MUTED, fontSize: 12 }}>Previews use invented figures and show your unsaved choices.</div>
    </div>
  )
}
