// "Employment equity profile": people by occupational level, gender and race, and where HR sets each person's level.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { PROFILE_NOTE, canSeeProfile, canSetLevels, columnLabel, profileCsv, profileFileName, type EquityPerson, type EquityProfile } from "./equity.logic"

const unwrap = <T,>(r: any): T => r.data?.data ?? r.data
const cell = { padding: "5px 6px", textAlign: "right" as const, fontSize: 12, borderTop: "1px solid var(--hf-border-subtle)" }

export default function EquityProfilePanel({ permissions }: { permissions: string[] }) {
  const qc = useQueryClient()
  const see = canSeeProfile(permissions)
  const set = canSetLevels(permissions)
  const [open, setOpen] = useState(false)
  const [error, setError] = useState("")
  const profile = useQuery<EquityProfile | undefined>({ queryKey: ["hr-equity-profile"], enabled: see, retry: false, queryFn: async () => unwrap<EquityProfile>(await apiClient.get("/api/v1/hr/equity/profile")) })
  const people = useQuery<{ people: EquityPerson[]; levels: Record<string, string> } | undefined>({
    queryKey: ["hr-equity-people"], enabled: set && open, retry: false, queryFn: async () => unwrap<any>(await apiClient.get("/api/v1/hr/equity/people")),
  })
  const save = useMutation({
    mutationFn: async (v: { id: string; level: string }) => apiClient.put(`/api/v1/hr/equity/people/${v.id}/level`, { level: v.level || null }),
    onSuccess: () => { setError(""); qc.invalidateQueries({ queryKey: ["hr-equity-profile"] }); qc.invalidateQueries({ queryKey: ["hr-equity-people"] }) },
    onError: (e: any) => setError(e?.response?.data?.message ?? "The level could not be saved."),
  })
  if (!see || profile.isError || !profile.data || !Array.isArray(profile.data.rows)) return null
  const p = profile.data
  const download = () => {
    const url = URL.createObjectURL(new Blob([profileCsv(p)], { type: "text/csv" }))
    const a = document.createElement("a"); a.href = url; a.download = profileFileName(p.asOf); a.click(); URL.revokeObjectURL(url)
  }
  const levels = people.data?.levels ?? {}
  const list = Array.isArray(people.data?.people) ? people.data!.people : []

  return (
    <section aria-label="Employment equity profile" style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 16, marginTop: 18, background: "var(--hf-surface)" }}>
      <div style={{ display: "flex", justifyContent: "space-between", gap: 12, flexWrap: "wrap" }}>
        <div style={{ fontWeight: 700, fontSize: 14 }}>Employment equity profile</div>
        <button type="button" onClick={download} style={{ padding: "6px 14px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", cursor: "pointer", fontSize: 13 }}>Download as spreadsheet</button>
      </div>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "3px 0 10px" }}>{PROFILE_NOTE} Counted on {p.asOf}.</div>
      <div style={{ overflowX: "auto" }}>
        <table style={{ width: "100%", borderCollapse: "collapse" }}>
          <thead><tr>
            <th style={{ ...cell, textAlign: "left", borderTop: "none" }}>Occupational level</th>
            {p.columns.map(c => <th key={c} style={{ ...cell, borderTop: "none", fontWeight: 600 }}>{columnLabel(c)}</th>)}
            <th style={{ ...cell, borderTop: "none" }}>Total</th><th style={{ ...cell, borderTop: "none" }}>With a disability</th>
          </tr></thead>
          <tbody>{p.rows.map(r => (
            <tr key={r.level} style={{ fontWeight: r.level === "TOTAL" ? 700 : 400 }}>
              <td style={{ ...cell, textAlign: "left" }}>{r.label}</td>
              {p.columns.map(c => <td key={c} style={cell}>{r.counts?.[c] ?? 0}</td>)}
              <td style={cell}>{r.total}</td><td style={cell}>{r.disabled}</td>
            </tr>))}</tbody>
        </table>
      </div>
      {(p.notes ?? []).slice(1).map(n => <div key={n} style={{ fontSize: 12, color: "var(--hf-text-muted)", marginTop: 6 }}>{n}</div>)}
      {set && (
        <div style={{ marginTop: 12 }}>
          <button type="button" onClick={() => setOpen(o => !o)} aria-expanded={open} style={{ padding: "6px 14px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", cursor: "pointer", fontSize: 13 }}>
            {open ? "Hide occupational levels" : "Set occupational levels"}
          </button>
          {open && (
            <div style={{ marginTop: 8 }}>
              {people.isLoading && <div style={{ fontSize: 13 }}>Loading…</div>}
              {list.map(x => (
                <div key={x.employeeId} style={{ display: "flex", gap: 10, alignItems: "center", padding: "5px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
                  <div style={{ flex: 1 }}>{x.employeeName}<span style={{ color: "var(--hf-text-muted)" }}>{x.jobTitle ? ` · ${x.jobTitle}` : ""}</span></div>
                  <select aria-label={`Occupational level for ${x.employeeName}`} value={x.level ?? ""} disabled={save.isPending}
                    onChange={e => save.mutate({ id: x.employeeId, level: e.target.value })}
                    style={{ padding: "6px 8px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 12, background: "var(--hf-surface)", color: "var(--hf-text)", maxWidth: 320 }}>
                    <option value="">No level set</option>
                    {Object.entries(levels).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
                  </select>
                </div>))}
              {error && <div role="alert" style={{ marginTop: 6, fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</div>}
            </div>
          )}
        </div>
      )}
    </section>
  )
}
