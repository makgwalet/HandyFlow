// "UIF claim facts": one person's leave requests, payslips, ID number and the company's UIF reference, as a file, to help complete a UIF claim.
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { CLAIM_NOTE, canDownloadClaimFacts, claimFactsUrl, monthsProblem } from "./parentalClaimFacts.logic"

const unwrap = <T,>(r: any): T => r.data?.data ?? r.data
const field = { padding: "7px 9px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn = { padding: "6px 14px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", cursor: "pointer", fontSize: 13 }

export default function ParentalClaimFactsPanel({ permissions }: { permissions: string[] }) {
  const may = canDownloadClaimFacts(permissions)
  const employees = useQuery<any>({ queryKey: ["hr-employees"], enabled: may, queryFn: async () => unwrap<any>(await apiClient.get("/api/v1/hr/employees?size=200&status=ACTIVE")) ?? [] })
  const [emp, setEmp] = useState(""), [months, setMonths] = useState("12"), [error, setError] = useState("")
  if (!may) return null
  const list = Array.isArray(employees.data) ? employees.data : employees.data?.content ?? []
  const problem = monthsProblem(months)
  const download = async () => {
    setError("")
    try {
      const res = await apiClient.get(claimFactsUrl(emp, months), { responseType: "blob" })
      const url = URL.createObjectURL(new Blob([res.data], { type: "text/csv" }))
      const a = document.createElement("a"); a.href = url; a.download = "UIF-claim-facts.csv"; a.click(); URL.revokeObjectURL(url)
    } catch { setError("The file could not be downloaded.") }
  }
  return (
    <section aria-label="UIF claim facts" style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 16, marginBottom: 18, background: "var(--hf-surface)" }}>
      <div style={{ fontWeight: 700, fontSize: 14 }}>UIF claim facts</div>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "3px 0 8px" }}>{CLAIM_NOTE}</div>
      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "flex-end" }}>
        <div><label htmlFor="cf-emp" style={{ display: "block", fontSize: 12 }}>Employee</label>
          <select id="cf-emp" value={emp} style={field} onChange={e => setEmp(e.target.value)}><option value="">Choose…</option>
            {list.map((e: any) => <option key={e.id} value={e.id}>{e.fullName ?? `${e.firstName ?? ""} ${e.lastName ?? ""}`.trim()}</option>)}</select></div>
        <div><label htmlFor="cf-months" style={{ display: "block", fontSize: 12 }}>Months of payslips</label><input id="cf-months" inputMode="numeric" value={months} style={{ ...field, width: 70 }} onChange={e => setMonths(e.target.value)} /></div>
        <button type="button" style={btn} disabled={!emp || !!problem} onClick={download}>Download facts (with ID number)</button>
      </div>
      {problem && <div style={{ fontSize: 12, color: "var(--hf-danger-text)", marginTop: 6 }}>{problem}</div>}
      {error && <div role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)", marginTop: 6 }}>{error}</div>}
    </section>)
}
