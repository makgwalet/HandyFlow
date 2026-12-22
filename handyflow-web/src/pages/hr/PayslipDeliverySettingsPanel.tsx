// "E-mailing payslips": on or off for the company, with a reason kept for each change. Off by default.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { DELIVERY_NOTE, canSetDelivery, deliveryReasonProblem } from "./payslipDelivery.logic"

const unwrap = <T,>(r: any): T => r.data?.data ?? r.data
const field = { padding: "7px 9px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }

export default function PayslipDeliverySettingsPanel({ permissions }: { permissions: string[] }) {
  const qc = useQueryClient()
  const mayEdit = canSetDelivery(permissions)
  const q = useQuery<{ emailEnabled: boolean } | undefined>({ queryKey: ["hr-payslip-delivery-settings"], retry: false, queryFn: async () => unwrap<any>(await apiClient.get("/api/v1/hr/payslip-delivery/settings")) })
  const [why, setWhy] = useState(""), [error, setError] = useState(""), [saved, setSaved] = useState("")
  const save = useMutation({
    mutationFn: async (on: boolean) => apiClient.put("/api/v1/hr/payslip-delivery/settings", { emailEnabled: on, reason: why.trim() }),
    onSuccess: () => { setWhy(""); setError(""); setSaved("Saved."); qc.invalidateQueries({ queryKey: ["hr-payslip-delivery-settings"] }) },
    onError: (e: any) => { setSaved(""); setError(e?.response?.data?.message ?? "The setting could not be saved.") },
  })
  if (q.isError || !q.data) return null
  const on = q.data.emailEnabled
  const problem = deliveryReasonProblem(why)
  return (
    <section aria-label="E-mailing payslips" style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 16, marginBottom: 18, background: "var(--hf-surface)" }}>
      <div style={{ fontWeight: 700, fontSize: 14 }}>E-mailing payslips: {on ? "on" : "off"}</div>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "3px 0 10px" }}>{DELIVERY_NOTE}</div>
      {mayEdit ? (
        <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
          <div style={{ flex: "1 1 220px" }}><label htmlFor="pd-why" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Reason</label>
            <input id="pd-why" value={why} style={{ ...field, width: "100%", boxSizing: "border-box" }} onChange={e => { setSaved(""); setWhy(e.target.value) }} /></div>
          <button type="button" aria-label={on ? "Turn e-mailing payslips off" : "Turn e-mailing payslips on"} disabled={!!problem || save.isPending} onClick={() => save.mutate(!on)}
            style={{ padding: "8px 14px", border: "none", borderRadius: 8, fontSize: 13, fontWeight: 600, color: "var(--hf-text-on-solid)", cursor: "pointer", background: problem ? "var(--hf-text-faint)" : "var(--hf-primary)" }}>
            {on ? "Turn off" : "Turn on"}</button>
        </div>
      ) : <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Only someone who configures payroll can change this.</div>}
      {error && <div role="alert" style={{ marginTop: 6, fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</div>}
      {saved && <div style={{ marginTop: 6, fontSize: 12, color: "var(--hf-success-text-strong)" }}>{saved}</div>}
    </section>
  )
}
