// Whether anyone may approve work they wrote or sent. Off by default, so a sole practitioner can still approve with a written reason.
import { useEffect, useRef, useState } from "react"
import { useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"

const U = "/api/v1/compliance-services/approval-settings"
const unwrap = <T,>(r: { data: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T
const errText = (e: unknown): string => {
  const x = e as { response?: { data?: { message?: string } }; message?: string }
  return x?.response?.data?.message ?? x?.message ?? "Something went wrong"
}

export default function ApprovalSettingsPanel() {
  const qc = useQueryClient()
  const admin = usePermissions(["COMPLIANCE_SERVICES_ADMIN"])
  const [strict, setStrict] = useState(false)
  const [error, setError] = useState("")
  const [saved, setSaved] = useState(false)
  const loaded = useRef(false)
  const { data } = useQuery<{ strictSelfApproval: boolean }>({ queryKey: ["cs-approval-settings"], queryFn: async () => unwrap(await apiClient.get(U)) })
  useEffect(() => { if (data && !loaded.current && typeof data.strictSelfApproval === "boolean") { loaded.current = true; setStrict(data.strictSelfApproval) } }, [data])

  const save = async () => {
    setError(""); setSaved(false)
    try { await apiClient.put(U, { strictSelfApproval: strict }); setSaved(true); qc.invalidateQueries({ queryKey: ["cs-approval-settings"] }) }
    catch (e) { setError(errText(e)) }
  }

  return (
    <div style={{ display: "grid", gap: 6, background: "var(--hf-surface-muted)", borderRadius: 10, padding: 10, fontSize: 13 }}>
      <label style={{ display: "flex", gap: 6, alignItems: "center" }}>
        <input type="checkbox" aria-label="Nobody may approve their own work" disabled={!admin} checked={strict} onChange={e => { setStrict(e.target.checked); setSaved(false) }} />
        Nobody may approve their own work (quotes, service catalogue, price book and obligations). Off: they may, with a written reason.
      </label>
      {error && <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 12 }}>{error}</div>}
      {saved && <div role="status" style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Saved.</div>}
      {admin && <div><button style={{ padding: "7px 12px", border: "none", borderRadius: 8, background: "var(--hf-success-solid-strong)", color: "#fff", fontSize: 13, fontWeight: 600, cursor: "pointer" }} onClick={save}>Save</button></div>}
    </div>
  )
}
