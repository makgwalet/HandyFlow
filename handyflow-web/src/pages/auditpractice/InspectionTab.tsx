// A read-only summary of what the firm has recorded, engagement by engagement and for quality management. Counts only: nothing is scored or concluded.
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import FirmTrends from "./FirmTrends"
import { OpenIrregularities } from "./EngagementIrregularities"
import { TimeReportPanel } from "./TimeReportPanel"
import { AccessLogPanel } from "./AccessLogPanel"
import { logDownload } from "./accessLogClient"
import { usePermission } from "../../hooks/usePermission"
import { ASSEMBLY_STATUS, inspectionCsv, type InspectionRowLike } from "./auditPractice.logic"

const unwrap = (r: any) => r.data?.data ?? r.data
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const th: React.CSSProperties = { textAlign: "left", padding: "6px 8px", fontSize: 12, borderBottom: "1px solid var(--hf-border)", whiteSpace: "nowrap" }
const td: React.CSSProperties = { padding: "6px 8px", fontSize: 13, borderBottom: "1px solid var(--hf-border-subtle)" }
const REP: Record<string, string> = { DRAFT: "draft", REQUESTED: "sent", RECEIVED: "signed", DECLINED: "declined" }

interface Row extends InspectionRowLike { id: string }
interface Overview { firm: { activeRisks: number; activeRisksWithoutResponse: number; activeResponses: number; activeResponsesNeverChecked: number; latestCheck: string | null; deficienciesNotClosed: number; deficienciesClosed: number }; engagements: Row[] }

export default function InspectionTab() {
  const canManage = usePermission("AUDITPRACTICE_MANAGE") || usePermission("AUDITPRACTICE_ADMIN")
  const q = useQuery<Overview>({ queryKey: ["ap-inspection"], queryFn: async () => unwrap(await apiClient.get("/api/v1/audit-practice/inspection")) })
  const o = q.data
  const download = () => {
    if (!o) return
    const url = URL.createObjectURL(new Blob([inspectionCsv(o.engagements)], { type: "text/csv" }))
    const a = document.createElement("a"); a.href = url; a.download = "engagement-summary.csv"; a.click(); URL.revokeObjectURL(url)
    logDownload("INSPECTION_REPORT")
  }
  return (
    <div style={{ maxWidth: 1100 }}>
      <h2 style={{ fontSize: 16, fontWeight: 700, margin: "0 0 4px" }}>Inspection summary</h2>
      <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 14px" }}>What the firm has recorded, read-only. These are counts for a person to read: nothing is scored, and nothing here says the firm or an engagement meets any standard.</p>
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the summary. Please try again.</p>}
      {o && (
        <>
          <h3 style={{ fontSize: 14, margin: "0 0 6px" }}>Quality management</h3>
          <div style={{ fontSize: 13, marginBottom: 16 }}>
            {o.firm.activeRisks} active risks, {o.firm.activeRisksWithoutResponse} without an active response · {o.firm.activeResponses} active responses, {o.firm.activeResponsesNeverChecked} never checked · latest check {o.firm.latestCheck ?? "none recorded"} · {o.firm.deficienciesNotClosed} deficiencies not closed, {o.firm.deficienciesClosed} closed.
          </div>
          <OpenIrregularities />
          <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", margin: "0 0 6px" }}>
            <h3 style={{ fontSize: 14, margin: 0 }}>Engagements</h3>
            {o.engagements.length > 0 && <button style={btn} onClick={download}>Download as CSV</button>}
          </div>
          {o.engagements.length === 0 ? <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No engagements yet.</p> : (
            <div style={{ overflowX: "auto" }}>
              <table style={{ borderCollapse: "collapse", width: "100%" }}>
                <thead><tr>{["Engagement", "Status", "Workpapers locked", "Notes not cleared", "Misstatements not resolved", "Left uncorrected", "Checklist open", "Quality review", "Representation", "Report issued", "File assembled", "Keep until", "Assembly due", "Changed after assembly"].map(h => <th key={h} style={th}>{h}</th>)}</tr></thead>
                <tbody>{o.engagements.map(r => (
                  <tr key={r.id}>
                    <td style={td}><strong>{r.reference}</strong> {r.name}</td><td style={td}>{r.status}</td>
                    <td style={td}>{r.workpapersLocked} of {r.workpapers}</td><td style={td}>{r.reviewNotesNotCleared}</td>
                    <td style={td}>{r.misstatementsUnresolved}</td><td style={td}>{r.misstatementsUncorrected}</td><td style={td}>{r.checklistItemsOpen}</td>
                    <td style={td}>{r.qualityReviewSignedOff ? "signed off" : "not signed off"}</td>
                    <td style={td}>{r.representationStatus ? REP[r.representationStatus] : "none"}</td>
                    <td style={td}>{r.reportIssued ?? "-"}</td><td style={td}>{r.fileAssembled ?? "-"}</td><td style={td}>{r.retainUntil ?? "-"}</td>
                    <td style={{ ...td, fontWeight: r.assemblyStatus === "OVERDUE" ? 700 : 400 }}>{r.assemblyDue ? `${r.assemblyDue} · ${ASSEMBLY_STATUS[r.assemblyStatus ?? ""] ?? ""}` : "-"}</td>
                    <td style={td}>{r.fileAssembled ? (r.changesAfterAssembly ?? 0) : "-"}</td>
                  </tr>))}</tbody>
              </table>
            </div>
          )}
        </>
      )}
      {canManage && <TimeReportPanel />}
      {canManage && <AccessLogPanel />}
      <FirmTrends />
    </div>
  )
}
