// Company set-up for posting finalised pay runs to Accounting: the switch and the account for each line. Off until chosen.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { FIELDS, canSetJournal, codesOf, journalBody, journalSettingsProblem, sameCodes, type JournalCodes, type JournalSettings } from "./payrollJournal.logic"

const unwrap = <T,>(r: any): T => r.data?.data ?? r.data
const field = { padding: "7px 9px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const errText = (e: any, fallback: string) => (typeof e?.response?.data?.message === "string" && e.response.data.message) || fallback

export default function PayrollJournalPanel({ permissions }: { permissions: string[] }) {
  const qc = useQueryClient()
  const mayEdit = canSetJournal(permissions)
  const q = useQuery<JournalSettings | undefined>({ queryKey: ["hr-gl-settings"], retry: false, queryFn: async () => unwrap<JournalSettings>(await apiClient.get("/api/v1/hr/accounting/settings")) })
  const [codes, setCodes] = useState<Record<keyof JournalCodes, string> | null>(null)
  const [enabled, setEnabled] = useState<boolean | null>(null)
  const [why, setWhy] = useState("")
  const [error, setError] = useState("")
  const [saved, setSaved] = useState("")
  const save = useMutation({
    mutationFn: async (v: { c: Record<keyof JournalCodes, string>; on: boolean }) => apiClient.put("/api/v1/hr/accounting/settings", journalBody(v.c, v.on, why)),
    onSuccess: () => { setWhy(""); setCodes(null); setEnabled(null); setError(""); setSaved("Saved."); qc.invalidateQueries({ queryKey: ["hr-gl-settings"] }) },
    onError: e => { setSaved(""); setError(errText(e, "The settings could not be saved.")) },
  })

  const s = q.data
  if (q.isError || !s) return null // no right to see it, or not loaded: show nothing rather than an error
  const cur = codesOf(s.codes)
  const c = codes ?? cur
  const on = enabled ?? s.enabled
  const problem = journalSettingsProblem(c, on, why)
  const same = sameCodes(c, cur) && on === s.enabled

  return (
    <section aria-label="Payroll journal to Accounting" style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 16, marginBottom: 18, background: "var(--hf-surface)" }}>
      <div style={{ fontWeight: 700, fontSize: 14 }}>Payroll journal to Accounting</div>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "3px 0 10px" }}>
        {s.enabled ? "On: a finalised pay run can be posted from its payments panel." : "Off: nothing is posted to Accounting."} {s.note}
      </div>
      {mayEdit ? (
        <>
          <label style={{ display: "flex", gap: 10, alignItems: "center", cursor: "pointer", marginBottom: 10 }}>
            <input type="checkbox" aria-label="Allow posting pay runs to Accounting" checked={on} onChange={e => { setSaved(""); setEnabled(e.target.checked) }} />
            <span style={{ fontSize: 13, fontWeight: 600 }}>Allow posting finalised pay runs to Accounting</span>
          </label>
          <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fill, minmax(230px, 1fr))", gap: 10 }}>
            {FIELDS.map(f => (
              <div key={f.key}>
                <label htmlFor={`gl-${f.key}`} style={{ display: "block", fontSize: 12, marginBottom: 3 }}>{f.label}</label>
                <input id={`gl-${f.key}`} placeholder="account code" value={c[f.key]} style={{ ...field, width: "100%", boxSizing: "border-box" }} onChange={e => { setSaved(""); setCodes({ ...c, [f.key]: e.target.value }) }} />
                <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginTop: 2 }}>{f.hint}</div>
              </div>
            ))}
          </div>
          <div style={{ display: "flex", gap: 10, alignItems: "flex-end", marginTop: 10, flexWrap: "wrap" }}>
            <div style={{ flex: "1 1 220px" }}>
              <label htmlFor="gl-why" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Reason for the change</label>
              <input id="gl-why" value={why} style={{ ...field, width: "100%", boxSizing: "border-box" }} onChange={e => { setSaved(""); setWhy(e.target.value) }} />
            </div>
            <button type="button" aria-label="Save payroll journal settings" disabled={!!problem || same || save.isPending} onClick={() => save.mutate({ c, on })}
              style={{ padding: "8px 14px", border: "none", borderRadius: 8, fontSize: 13, fontWeight: 600, color: "var(--hf-text-on-solid)", cursor: "pointer", background: problem || same ? "var(--hf-text-faint)" : "var(--hf-primary)" }}>Save</button>
          </div>
          {!same && problem && why.trim() !== "" && <div style={{ marginTop: 6, fontSize: 12, color: "var(--hf-danger-text)" }}>{problem}</div>}
        </>
      ) : <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Only a payroll configuration administrator can change these.</div>}
      {error && <div role="alert" style={{ marginTop: 6, fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</div>}
      {saved && <div style={{ marginTop: 6, fontSize: 12, color: "var(--hf-success-text-strong)" }}>{saved}</div>}
    </section>
  )
}
