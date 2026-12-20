// Who owes what and how late. Click a tenant to open their account.
import { useState } from "react"
import { useQuery, useMutation } from "@tanstack/react-query"
import { propertyApi, pdfPath } from "../../api/propertyLedger.api"
import { downloadFile } from "../agriculture/agDownload"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { money, BUCKET_LABEL } from "./format"
import { Btn, Tile, Pill, Banner, Empty, Table, th, td, num, inp } from "./ui"

export default function ArrearsTab({ onOpenLease }: { onOpenLease: (leaseId: string) => void }) {
  const isAdmin = usePermission("PROPERTY_ADMIN")
  const [bucket, setBucket] = useState("")
  const q = useQuery({ queryKey: ["property-arrears"], queryFn: propertyApi.arrears })
  const rows = (q.data ?? []).filter(r => !bucket || r.bucket === bucket)
  const totalOverdue = (q.data ?? []).reduce((s, r) => s + r.overdue, 0)
  const remind = useMutation({
    mutationFn: propertyApi.runReminders,
    onSuccess: r => toast.success(r.sent ? `${r.sent} reminder(s) sent.` : "No reminders are due right now."),
    onError: e => toast.error(errorMessage(e, "Reminders could not be sent.")),
  })
  return (
    <div>
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", marginBottom: 12 }}>
        <Tile label="Overdue" value={money(totalOverdue)} tone={totalOverdue > 0 ? "bad" : "ok"} sub={`${(q.data ?? []).length} tenants`} />
      </div>
      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", marginBottom: 12, alignItems: "center" }}>
        <select aria-label="How late" value={bucket} onChange={e => setBucket(e.target.value)} style={{ ...inp, width: 200 }}>
          <option value="">All</option>{Object.entries(BUCKET_LABEL).filter(([k]) => k !== "CURRENT").map(([k, v]) => <option key={k} value={k}>{v}</option>)}
        </select>
        <Btn kind="ghost" onClick={() => downloadFile(pdfPath.arrears(), {}, "Arrears.pdf")}>Arrears PDF</Btn>
        <Btn kind="ghost" disabled={!isAdmin || remind.isPending} title={isAdmin ? "Sends the reminders that are due, if reminders are switched on in Settings" : "Needs admin permission"} onClick={() => remind.mutate()}>Send due reminders</Btn>
      </div>
      {q.isError && <Banner tone="bad">{errorMessage(q.error, "Could not load arrears.")}</Banner>}
      {rows.length === 0 ? <Empty>{q.isLoading ? "Loading…" : "Nobody is overdue."}</Empty> : (
        <Table>
          <thead><tr><th style={th}>Tenant</th><th style={th}>Unit</th><th style={th}>How late</th><th style={{ ...th, ...num }}>Days</th><th style={{ ...th, ...num }}>Overdue</th><th style={{ ...th, ...num }}>Not yet due</th></tr></thead>
          <tbody>{rows.map(r => (
            <tr key={r.leaseId} style={{ cursor: "pointer" }} onClick={() => onOpenLease(r.leaseId)}>
              <td style={td}><strong>{r.lessee}</strong>{!r.email && <div style={{ fontSize: 11, color: "var(--hf-warning-text)" }}>No email address</div>}</td>
              <td style={td}>{r.unit}</td><td style={td}><Pill tone={r.bucket === "D90_PLUS" || r.bucket === "D61_90" ? "bad" : "warn"}>{BUCKET_LABEL[r.bucket] ?? r.bucket}</Pill></td>
              <td style={{ ...td, ...num }}>{r.oldestDaysOverdue}</td><td style={{ ...td, ...num }}><strong>{money(r.overdue)}</strong></td><td style={{ ...td, ...num }}>{money(r.current)}</td>
            </tr>))}</tbody>
        </Table>
      )}
    </div>
  )
}
