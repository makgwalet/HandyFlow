// Facts about a client and an engagement that other checks read: public-interest or listed, reporting framework, year-end, first year, previous auditor.
import { useEffect, useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"

const BASE = "/api/v1/audit-practice"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const label: React.CSSProperties = { fontSize: 12, display: "flex", flexDirection: "column", gap: 3 }
const muted: React.CSSProperties = { fontSize: 12, color: "var(--hf-text-muted)" }

export const FRAMEWORKS: { value: string; label: string }[] = [
  { value: "IFRS", label: "IFRS" }, { value: "IFRS_SME", label: "IFRS for SMEs" }, { value: "GRAP", label: "GRAP" }, { value: "OTHER", label: "Other" },
]
export const frameworkLabel = (v: string | null | undefined) => FRAMEWORKS.find(f => f.value === v)?.label ?? "Not recorded"
const MONTHS = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"]

/** The year-end problem the server would also refuse, so the button can wait. */
export function yearEndProblem(month: string, day: string): string | null {
  if (!month && !day) return null
  if (!month || !day) return "Give both the month and the day of the year-end, or neither"
  const m = Number(month), d = Number(day)
  if (!Number.isInteger(m) || m < 1 || m > 12) return "The year-end month must be 1 to 12"
  const max = new Date(2024, m, 0).getDate()
  if (!Number.isInteger(d) || d < 1 || d > max) return `That month has ${max} days at most`
  return null
}

interface ClientProfile { publicInterest: boolean; reportingFramework: string | null; yearEndMonth: number | null; yearEndDay: number | null
  firstAuditYear: number | null; previousAuditor: string | null; taxNo: string | null; vatNo: string | null; address: string | null; recorded: boolean }

export function ClientProfilePanel({ clientId, canManage }: { clientId: string; canManage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [saved, setSaved] = useState(false)
  const q = useQuery<ClientProfile>({ queryKey: ["ap-client-profile", clientId], queryFn: async () => unwrap(await apiClient.get(`${BASE}/clients/${clientId}/profile`)) })
  const [f, setF] = useState({ publicInterest: false, framework: "", month: "", day: "", firstYear: "", previous: "", tax: "", vat: "", address: "" })
  useEffect(() => {
    const p = q.data
    if (p) setF({ publicInterest: !!p.publicInterest, framework: p.reportingFramework ?? "", month: p.yearEndMonth ? String(p.yearEndMonth) : "", day: p.yearEndDay ? String(p.yearEndDay) : "",
      firstYear: p.firstAuditYear ? String(p.firstAuditYear) : "", previous: p.previousAuditor ?? "", tax: p.taxNo ?? "", vat: p.vatNo ?? "", address: p.address ?? "" })
  }, [q.data])
  const save = useMutation({
    mutationFn: () => apiClient.put(`${BASE}/clients/${clientId}/profile`, {
      publicInterest: f.publicInterest, reportingFramework: f.framework || null, yearEndMonth: f.month ? Number(f.month) : null, yearEndDay: f.day ? Number(f.day) : null,
      firstAuditYear: f.firstYear ? Number(f.firstYear) : null, previousAuditor: f.previous.trim() || null, taxNo: f.tax.trim() || null, vatNo: f.vat.trim() || null, address: f.address.trim() || null }),
    onSuccess: () => { setError(null); setSaved(true); qc.invalidateQueries({ queryKey: ["ap-client-profile", clientId] }) },
    onError: (e: any) => { setSaved(false); setError(e?.response?.data?.message ?? "Could not save. Please try again.") },
  })
  const problem = yearEndProblem(f.month, f.day)
  const set = (k: keyof typeof f, v: any) => { setSaved(false); setF({ ...f, [k]: v }) }
  const p = q.data
  return (
    <section>
      <h3 style={{ fontSize: 14, margin: "0 0 6px" }}>Client profile</h3>
      {q.isLoading && <p style={muted}>Loading...</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the profile. Please try again.</p>}
      {p && !canManage && (
        <p style={{ fontSize: 13 }}>{p.recorded ? [p.publicInterest ? "Public-interest or listed entity" : "Not a public-interest entity", frameworkLabel(p.reportingFramework),
          p.yearEndMonth && p.yearEndDay ? `Year-end ${p.yearEndDay} ${MONTHS[p.yearEndMonth - 1]}` : null, p.firstAuditYear ? `First audited ${p.firstAuditYear}` : null,
          p.previousAuditor ? `Previous auditor ${p.previousAuditor}` : null].filter(Boolean).join(" · ") : "No profile recorded yet."}</p>
      )}
      {p && canManage && (<>
        <p style={muted}>Used by checks on the engagement. Leave a field empty if it is not known; nothing here is required.</p>
        <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
          <label style={{ fontSize: 13 }}><input type="checkbox" checked={f.publicInterest} onChange={e => set("publicInterest", e.target.checked)} /> Public-interest or listed entity</label>
          <label style={label}>Reporting framework
            <select aria-label="Reporting framework" style={inp} value={f.framework} onChange={e => set("framework", e.target.value)}>
              <option value="">Not recorded</option>{FRAMEWORKS.map(x => <option key={x.value} value={x.value}>{x.label}</option>)}
            </select></label>
          <label style={label}>Year-end month
            <select aria-label="Year-end month" style={inp} value={f.month} onChange={e => set("month", e.target.value)}>
              <option value="">Not recorded</option>{MONTHS.map((m, i) => <option key={m} value={String(i + 1)}>{m}</option>)}
            </select></label>
          <label style={label}>Day<input aria-label="Year-end day" style={{ ...inp, width: 64 }} inputMode="numeric" value={f.day} onChange={e => set("day", e.target.value.replace(/\D/g, "").slice(0, 2))} /></label>
          <label style={label}>First audited by us (year)<input aria-label="First audit year" style={{ ...inp, width: 110 }} inputMode="numeric" value={f.firstYear} onChange={e => set("firstYear", e.target.value.replace(/\D/g, "").slice(0, 4))} /></label>
        </div>
        <div style={{ display: "flex", gap: 10, flexWrap: "wrap", marginTop: 8 }}>
          <label style={label}>Previous auditor<input aria-label="Previous auditor" style={{ ...inp, minWidth: 220 }} value={f.previous} onChange={e => set("previous", e.target.value)} /></label>
          <label style={label}>Tax number<input aria-label="Tax number" style={inp} value={f.tax} onChange={e => set("tax", e.target.value)} /></label>
          <label style={label}>VAT number<input aria-label="VAT number" style={inp} value={f.vat} onChange={e => set("vat", e.target.value)} /></label>
          <label style={label}>Address<input aria-label="Client address" style={{ ...inp, minWidth: 260 }} value={f.address} onChange={e => set("address", e.target.value)} /></label>
        </div>
        {problem && <p role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)", margin: "6px 0 0" }}>{problem}</p>}
        {error && <p role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)", margin: "6px 0 0" }}>{error}</p>}
        <div style={{ marginTop: 8, display: "flex", gap: 8, alignItems: "center" }}>
          <button style={btn} disabled={!!problem || save.isPending} onClick={() => save.mutate()}>Save profile</button>
          {saved && <span style={{ fontSize: 12 }}>Saved</span>}
        </div>
      </>)}
    </section>
  )
}

interface EngagementProfile { publicInterest: boolean | null; reportingFramework: string | null; firstYear: boolean; note: string | null
  effectivePublicInterest: boolean; effectiveFramework: string | null; recorded: boolean }

export function EngagementProfilePanel({ id, manage }: { id: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [saved, setSaved] = useState(false)
  const q = useQuery<EngagementProfile>({ queryKey: ["ap-engagement-profile", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/engagements/${id}/profile`)) })
  const [f, setF] = useState({ pi: "", framework: "", firstYear: false, note: "" })
  useEffect(() => {
    const p = q.data
    if (p) setF({ pi: p.publicInterest === null || p.publicInterest === undefined ? "" : p.publicInterest ? "yes" : "no", framework: p.reportingFramework ?? "", firstYear: !!p.firstYear, note: p.note ?? "" })
  }, [q.data])
  const save = useMutation({
    mutationFn: () => apiClient.put(`${BASE}/engagements/${id}/profile`, { publicInterest: f.pi === "" ? null : f.pi === "yes", reportingFramework: f.framework || null, firstYear: f.firstYear, note: f.note.trim() || null }),
    onSuccess: () => { setError(null); setSaved(true); qc.invalidateQueries({ queryKey: ["ap-engagement-profile", id] }) },
    onError: (e: any) => { setSaved(false); setError(e?.response?.data?.message ?? "Could not save. Please try again.") },
  })
  const p = q.data
  const set = (k: keyof typeof f, v: any) => { setSaved(false); setF({ ...f, [k]: v }) }
  return (
    <section>
      <h3 style={{ fontSize: 14, margin: "20px 0 6px" }}>Engagement profile</h3>
      {q.isLoading && <p style={muted}>Loading...</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the profile. Please try again.</p>}
      {p && (
        <p style={{ fontSize: 13, margin: "0 0 6px" }}>
          {p.effectivePublicInterest ? "Public-interest or listed entity" : "Not a public-interest entity"} · {frameworkLabel(p.effectiveFramework)}{p.firstYear ? " · First-year engagement" : ""}
          {p.publicInterest === null && p.reportingFramework === null ? " (taken from the client)" : ""}
        </p>
      )}
      {p && manage && (<>
        <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
          <label style={label}>Public-interest or listed
            <select aria-label="Engagement public-interest" style={inp} value={f.pi} onChange={e => set("pi", e.target.value)}>
              <option value="">As the client</option><option value="yes">Yes</option><option value="no">No</option>
            </select></label>
          <label style={label}>Reporting framework
            <select aria-label="Engagement reporting framework" style={inp} value={f.framework} onChange={e => set("framework", e.target.value)}>
              <option value="">As the client</option>{FRAMEWORKS.map(x => <option key={x.value} value={x.value}>{x.label}</option>)}
            </select></label>
          <label style={{ fontSize: 13 }}><input type="checkbox" checked={f.firstYear} onChange={e => set("firstYear", e.target.checked)} /> First-year engagement</label>
          <label style={label}>Note<input aria-label="Profile note" style={{ ...inp, minWidth: 240 }} value={f.note} onChange={e => set("note", e.target.value)} /></label>
          <button style={btn} disabled={save.isPending} onClick={() => save.mutate()}>Save engagement profile</button>
          {saved && <span style={{ fontSize: 12 }}>Saved</span>}
        </div>
        {error && <p role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)", margin: "6px 0 0" }}>{error}</p>}
      </>)}
    </section>
  )
}
