// Prescription watch: debts that may be time-barred, with the settings counsel should confirm.
import { useEffect, useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { BAND_LABEL, DEFAULT_SETTINGS, daysLeftLabel, eventProblem, settingsProblem, type PrescriptionSettings, type Watch, type WatchRow } from "./prescription.logic"

const BASE = "/api/v1/collections-agency"
const inputStyle: React.CSSProperties = { width: "100%", padding: "8px 11px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, boxSizing: "border-box", fontFamily: "inherit" }
const labelStyle: React.CSSProperties = { fontSize: 12, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 5, display: "block" }
const fmtMoney = (n: number) => new Intl.NumberFormat("en-ZA", { style: "currency", currency: "ZAR" }).format(n ?? 0)
const unwrap = (r: any) => r.data?.data ?? r.data
const today = () => new Date().toISOString().slice(0, 10)

function InterruptionForm({ row, onDone }: { row: WatchRow; onDone: () => void }) {
  const [date, setDate] = useState(today())
  const [note, setNote] = useState("")
  const [error, setError] = useState<string | null>(null)
  const problem = eventProblem(date, note, today())
  const save = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/debtor-accounts/${row.accountId}/prescription-events`, { eventDate: date, note: note.trim() }),
    onSuccess: onDone, onError: (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again."),
  })
  return (
    <div style={{ marginTop: 8 }}>
      <label style={labelStyle} htmlFor={`pe-date-${row.accountId}`}>Date</label>
      <input id={`pe-date-${row.accountId}`} type="date" style={{ ...inputStyle, marginBottom: 6 }} value={date} onChange={e => setDate(e.target.value)} />
      <label style={labelStyle} htmlFor={`pe-note-${row.accountId}`}>What happened</label>
      <textarea id={`pe-note-${row.accountId}`} rows={2} style={{ ...inputStyle, marginBottom: 6 }} value={note} onChange={e => setNote(e.target.value)} />
      {problem && <p style={{ fontSize: 12, color: "var(--hf-text-faint)", margin: "0 0 6px" }}>{problem}</p>}
      {error && <p style={{ fontSize: 12, color: "var(--hf-danger-text)", margin: "0 0 6px" }}>{error}</p>}
      <button disabled={!!problem || save.isPending} onClick={() => save.mutate()} style={{ padding: "6px 12px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 12.5, fontWeight: 600, cursor: problem ? "not-allowed" : "pointer" }}>{save.isPending ? "Saving…" : "Save"}</button>
    </div>
  )
}

export default function CollAgencyPrescriptionTab() {
  const qc = useQueryClient()
  const canAdmin = usePermission("COLLECTIONSAGENCY_ADMIN")
  const [form, setForm] = useState<PrescriptionSettings>({ ...DEFAULT_SETTINGS })
  const [error, setError] = useState<string | null>(null)
  const [openRow, setOpenRow] = useState<string | null>(null)

  const settings = useQuery<PrescriptionSettings>({ queryKey: ["ca-prescription-settings"], queryFn: async () => unwrap(await apiClient.get(`${BASE}/prescription/settings`)) ?? DEFAULT_SETTINGS })
  const watch = useQuery<Watch>({ queryKey: ["ca-prescription-watch"], queryFn: async () => unwrap(await apiClient.get(`${BASE}/prescription/watch`)) ?? { enabled: false, rows: [], unknownCount: 0 } })
  useEffect(() => { if (settings.data) setForm({ ...DEFAULT_SETTINGS, ...settings.data }) }, [settings.data])

  const problem = settingsProblem(form)
  const save = useMutation({
    mutationFn: () => apiClient.put(`${BASE}/prescription/settings`, { ...form, sourceNote: form.sourceNote?.trim() || null }),
    onSuccess: () => { setError(null); qc.invalidateQueries({ queryKey: ["ca-prescription-settings"] }); qc.invalidateQueries({ queryKey: ["ca-prescription-watch"] }) },
    onError: (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again."),
  })
  const num = (k: "years" | "warnDays") => (e: any) => setForm(f => ({ ...f, [k]: e.target.value === "" ? NaN : Number(e.target.value) }))
  const w = watch.data

  return (
    <div style={{ maxWidth: 820 }}>
      <h2 style={{ fontSize: 16, fontWeight: 700, margin: "0 0 4px" }}>Prescription watch</h2>
      <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 16px" }}>Shows open accounts whose debt may be time-barred. This is a prompt to take advice, not a legal opinion.</p>

      <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, padding: 18, marginBottom: 24 }}>
        <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13, marginBottom: 14 }}>
          <input type="checkbox" disabled={!canAdmin} checked={form.enabled} onChange={e => setForm(f => ({ ...f, enabled: e.target.checked }))} />
          Watch for debts that may be time-barred
        </label>
        <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12, marginBottom: 12 }}>
          <div><label style={labelStyle} htmlFor="pw-years">Years before a debt may be time-barred</label><input id="pw-years" type="number" style={inputStyle} disabled={!canAdmin} value={Number.isNaN(form.years) ? "" : form.years} onChange={num("years")} /></div>
          <div><label style={labelStyle} htmlFor="pw-warn">Warn this many days before</label><input id="pw-warn" type="number" style={inputStyle} disabled={!canAdmin} value={Number.isNaN(form.warnDays) ? "" : form.warnDays} onChange={num("warnDays")} /></div>
        </div>
        <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13, marginBottom: 12 }}>
          <input type="checkbox" disabled={!canAdmin} checked={form.paymentsInterrupt} onChange={e => setForm(f => ({ ...f, paymentsInterrupt: e.target.checked }))} />
          Count a payment from the debtor as restarting the clock
        </label>
        <label style={labelStyle} htmlFor="pw-source">Where the period comes from</label>
        <textarea id="pw-source" rows={2} style={{ ...inputStyle, marginBottom: 12 }} disabled={!canAdmin} value={form.sourceNote ?? ""} onChange={e => setForm(f => ({ ...f, sourceNote: e.target.value }))} />
        <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13, marginBottom: 12 }}>
          <input type="checkbox" disabled={!canAdmin} checked={form.verifiedByCounsel} onChange={e => setForm(f => ({ ...f, verifiedByCounsel: e.target.checked }))} />
          Confirmed by our lawyer
        </label>
        {!form.verifiedByCounsel && <p style={{ fontSize: 12, color: "var(--hf-warning-text-deep)", margin: "0 0 12px" }}>These values have not been confirmed by a lawyer. Check them before relying on them.</p>}
        {problem && canAdmin && <p style={{ fontSize: 12, color: "var(--hf-danger-text)", margin: "0 0 10px" }}>{problem}</p>}
        {error && <p style={{ fontSize: 12, color: "var(--hf-danger-text)", margin: "0 0 10px" }}>{error}</p>}
        {canAdmin
          ? <button disabled={!!problem || save.isPending} onClick={() => save.mutate()} style={{ padding: "9px 18px", borderRadius: 8, border: "none", background: "var(--hf-accent, #2563eb)", color: "#fff", fontWeight: 600, fontSize: 13, opacity: problem ? 0.5 : 1, cursor: problem ? "not-allowed" : "pointer" }}>{save.isPending ? "Saving…" : "Save"}</button>
          : <p style={{ fontSize: 12, color: "var(--hf-text-faint)", margin: 0 }}>Only an administrator can change these settings.</p>}
      </div>

      <h3 style={{ fontSize: 14, fontWeight: 700, margin: "0 0 8px" }}>Accounts to look at</h3>
      {w && !w.enabled && <p style={{ fontSize: 12.5, color: "var(--hf-text-faint)" }}>Switch the watch on to see accounts.</p>}
      {w?.enabled && w.rows.length === 0 && <p style={{ fontSize: 12.5, color: "var(--hf-text-faint)" }}>No open account is past or close to the limit.</p>}
      {w?.enabled && w.unknownCount > 0 && <p style={{ fontSize: 12.5, color: "var(--hf-warning-text-deep)" }}>{w.unknownCount} open account{w.unknownCount === 1 ? " has" : "s have"} no debt date, so they cannot be checked.</p>}
      {w?.enabled && w.rows.length > 0 && (
        <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, overflow: "hidden" }}>
          {w.rows.map((r, i) => (
            <div key={r.accountId} style={{ padding: "11px 16px", borderTop: i === 0 ? "none" : "1px solid var(--hf-border-subtle)", fontSize: 12.5 }}>
              <div style={{ display: "flex", justifyContent: "space-between", gap: 12 }}>
                <span><strong>{r.debtorName}</strong>{r.accountReference ? ` (${r.accountReference})` : ""} · {fmtMoney(r.currentBalance)}</span>
                <span style={{ fontWeight: 600, color: r.assessment.band === "EXPIRED" ? "var(--hf-danger-text)" : "var(--hf-warning-text-deep)" }}>{BAND_LABEL[r.assessment.band]} · {daysLeftLabel(r.assessment.daysLeft)}</span>
              </div>
              <div style={{ color: "var(--hf-text-muted)", marginTop: 2 }}>Counting from {r.assessment.countingFrom}, limit reached {r.assessment.expiryDate}.
                {" "}<button onClick={() => setOpenRow(openRow === r.accountId ? null : r.accountId)} style={{ background: "none", border: "none", color: "var(--hf-primary-text, #2563eb)", cursor: "pointer", fontSize: 12.5, padding: 0 }}>Record something that restarts the clock</button>
              </div>
              {openRow === r.accountId && <InterruptionForm row={r} onDone={() => { setOpenRow(null); qc.invalidateQueries({ queryKey: ["ca-prescription-watch"] }) }} />}
            </div>
          ))}
        </div>
      )}
    </div>
  )
}
