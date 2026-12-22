// "Payslips" on a finalised pay run: download the pack, and e-mail the payslips when the company has switched that on.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { DELIVERY_NOTE, STATUS_LABEL, canDeliverPayslips, payslipDeliverySendUrl, payslipDeliveryStatusUrl, payslipPackFile, payslipPackUrl, type DeliveryResult, type DeliveryStatus } from "./payslipDelivery.logic"

const unwrap = <T,>(r: any): T => r.data?.data ?? r.data
const btn = { padding: "6px 14px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", cursor: "pointer", fontSize: 13 }
const errText = (e: any, fallback: string) => (typeof e?.response?.data?.message === "string" && e.response.data.message) || fallback

export default function PayslipDeliveryPanel({ runId, permissions }: { runId: string; permissions: string[] }) {
  const qc = useQueryClient()
  const may = canDeliverPayslips(permissions)
  const [open, setOpen] = useState(false), [error, setError] = useState(""), [result, setResult] = useState<DeliveryResult | null>(null)
  const q = useQuery<DeliveryStatus | undefined>({ queryKey: ["hr-payslip-delivery", runId], enabled: may && open, retry: false, queryFn: async () => unwrap<DeliveryStatus>(await apiClient.get(payslipDeliveryStatusUrl(runId))) })
  const send = useMutation({
    mutationFn: async (resend: boolean) => unwrap<DeliveryResult>(await apiClient.post(payslipDeliverySendUrl(runId, resend))),
    onSuccess: r => { setError(""); setResult(r); qc.invalidateQueries({ queryKey: ["hr-payslip-delivery", runId] }) },
    onError: e => { setResult(null); setError(errText(e, "The payslips could not be sent.")) },
  })
  if (!may) return null
  const s = q.data
  const pack = async () => {
    try {
      setError("")
      const res = await apiClient.get(payslipPackUrl(runId), { responseType: "blob" })
      const url = URL.createObjectURL(new Blob([res.data], { type: "application/zip" }))
      const a = document.createElement("a"); a.href = url; a.download = payslipPackFile(s?.payRunNumber ?? "run"); a.click(); URL.revokeObjectURL(url)
    } catch (e) { setError(errText(e, "The pack could not be made.")) }
  }
  return (
    <section aria-label="Payslip delivery" style={{ border: "1px solid var(--hf-border)", borderRadius: 9, padding: 12, marginBottom: 12, background: "var(--hf-surface)" }}>
      <div style={{ display: "flex", justifyContent: "space-between", gap: 8, flexWrap: "wrap", alignItems: "center" }}>
        <div style={{ fontWeight: 700, fontSize: 13 }}>Send or download the payslips</div>
        <button type="button" style={btn} aria-expanded={open} onClick={() => setOpen(o => !o)}>{open ? "Hide" : "Show"}</button>
      </div>
      {open && <div style={{ marginTop: 8 }}>
        <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginBottom: 8 }}>{DELIVERY_NOTE}</div>
        <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
          <button type="button" style={btn} onClick={pack}>Download all payslips (ZIP)</button>
          {s?.emailEnabled && <>
            <button type="button" style={btn} disabled={send.isPending} onClick={() => send.mutate(false)}>E-mail payslips</button>
            {s.sent > 0 && <button type="button" style={btn} disabled={send.isPending} onClick={() => send.mutate(true)}>E-mail everyone again</button>}</>}
        </div>
        {s && !s.emailEnabled && <div style={{ fontSize: 12, marginTop: 8 }}>E-mailing payslips is switched off. Someone who configures payroll can turn it on under Payroll checks.</div>}
        {s && s.emailEnabled && <div style={{ fontSize: 12, marginTop: 8 }}>{s.sent} sent · {s.failed} could not be sent · {s.notSent} not sent yet</div>}
        {result && <div role="status" style={{ fontSize: 12, marginTop: 6 }}>{result.sent} sent, {result.failed} failed, {result.skipped} skipped.{result.notes.map(n => <div key={n}>{n}</div>)}</div>}
        {error && <div role="alert" style={{ fontSize: 12, marginTop: 6, color: "var(--hf-danger-text)" }}>{error}</div>}
        {s && s.lines.length > 0 && <table aria-label="Delivery log" style={{ width: "100%", fontSize: 12, borderCollapse: "collapse", marginTop: 8 }}>
          <thead><tr style={{ textAlign: "left", color: "var(--hf-text-muted)" }}><th>Employee</th><th>Address</th><th>Status</th></tr></thead>
          <tbody>{s.lines.map(l => <tr key={l.payslipId} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
            <td style={{ padding: "4px 0" }}>{l.employeeName}</td><td>{l.maskedEmail || "No valid address"}</td><td>{STATUS_LABEL[l.status] ?? l.status}{l.detail ? ` · ${l.detail}` : ""}</td></tr>)}</tbody>
        </table>}
      </div>}
    </section>
  )
}
