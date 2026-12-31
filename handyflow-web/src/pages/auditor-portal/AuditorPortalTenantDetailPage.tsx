// src/pages/auditor-portal/AuditorPortalTenantDetailPage.tsx
import { useEffect, useMemo, useState } from "react"
import { useParams } from "react-router-dom"
import { auditorPortalApi, type EvidenceItem, type ControlExceptionItem, type SharedFindingItem } from "../../api/auditorPortal.api"
import { EvidenceRequests } from "../../components/evidenceRequests/EvidenceRequests"
import { auditorEvidenceRequestApi } from "../../api/evidenceRequests.api"
import { AuditQueries } from "../../components/auditQueries/AuditQueries"
import { auditorAuditQueryApi } from "../../api/auditQueries.api"
import { PortalCard } from "./PortalShell"
import { PortalFrame } from "../portal/PortalFrame"
import { useBack } from "../portal/session"
import { Stat } from "../internal-audit/auditUi"
import { grid } from "../internal-audit/auditUi.styles"

const BORDER = "var(--hf-border)"
const CANVAS = "var(--hf-surface-muted)"
const INK = "var(--hf-text)"
const MUTED = "var(--hf-text-muted)"
const FAINT = "var(--hf-text-faint)"

const fmtD = (d: string) => new Date(d).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" })
const fmtSize = (bytes: number) => bytes < 1024 * 1024 ? `${(bytes / 1024).toFixed(0)} KB` : `${(bytes / (1024 * 1024)).toFixed(1)} MB`

type Tab = "exceptions" | "evidence" | "findings" | "requests" | "queries"

const TABS: [Tab, string][] = [["exceptions", "Control exceptions"], ["evidence", "Evidence"], ["findings", "Internal audit findings"], ["requests", "Requests"], ["queries", "Queries"]]

export function AuditorPortalTenantDetailPage() {
  const { tenantId } = useParams<{ tenantId: string }>()
  const [tab, setTab] = useState<Tab>("exceptions")
  const [exceptions, setExceptions] = useState<ControlExceptionItem[]>([])
  const [evidence, setEvidence] = useState<EvidenceItem[]>([])
  const [findings, setFindings] = useState<SharedFindingItem[]>([])
  const [businessName, setBusinessName] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState("")
  const queryApi = useMemo(() => (tenantId ? auditorAuditQueryApi(tenantId) : null), [tenantId])
  const requestApi = useMemo(() => (tenantId ? auditorEvidenceRequestApi(tenantId) : null), [tenantId])

  useEffect(() => {
    if (!tenantId) return
    Promise.resolve().then(() => auditorPortalApi.getMyTenants()).then(list => { if (Array.isArray(list)) setBusinessName(list.find(t => t.tenantId === tenantId)?.businessName ?? null) }).catch(() => {})
    Promise.all([
      auditorPortalApi.getControlExceptions(tenantId),
      auditorPortalApi.getEvidence(tenantId),
      // A business that has shared no findings, or a mock that returns nothing for this call, must not hide the rest.
      Promise.resolve().then(() => auditorPortalApi.getSharedFindings(tenantId)).catch(() => [] as SharedFindingItem[]),
    ]).then(([exc, ev, fnd]) => { setExceptions(exc); setEvidence(ev); setFindings(Array.isArray(fnd) ? fnd : []) })
      .catch(e => setError(e?.response?.data?.message ?? "Could not load this business's records. Try again shortly."))
      .finally(() => setLoading(false))
  }, [tenantId])

  const openCount = exceptions.filter(e => e.status === "OPEN").length
  const resolvedCount = exceptions.filter(e => e.status === "RESOLVED").length
  return (
    <PortalFrame back={useBack("/auditor/portal", "All businesses")} tabs={TABS.map(([id, label]) => ({ id, label, on: tab === id, onClick: () => setTab(id) }))}>
        <div className="hf-portal-head"><h1>{businessName ?? `Business ${tenantId?.slice(0, 8)}`}</h1><p>What you were given access to review.</p></div>

        {!loading && !error && (
          <div style={{ ...grid(150), marginBottom: 18 }}>
            <Stat label="Open exceptions" value={openCount} tone={openCount ? "danger" : undefined} />
            <Stat label="Resolved" value={resolvedCount} />
            <Stat label="Evidence files" value={evidence.length} />
            <Stat label="Findings shared" value={findings.length} />
          </div>
        )}

        {tab === "queries" && queryApi ? (
          <AuditQueries side="auditor" api={queryApi} />
        ) : tab === "requests" && requestApi ? (
          <EvidenceRequests side="auditor" api={requestApi} />
        ) : loading ? (
          <div style={{ color: FAINT, fontSize: 13 }}>Loading…</div>
        ) : error ? (
          <div role="alert" style={{ padding: "8px 12px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 6, fontSize: 12.5, color: "var(--hf-danger-text)" }}>{error}</div>
        ) : tab === "exceptions" ? (
          exceptions.length === 0 ? (
            <Empty text="No control exceptions on record." />
          ) : (
            <div style={{ display: "flex", flexDirection: "column", gap: 10 }}>
              {exceptions.map(e => (
                <PortalCard key={e.id}>
                  <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-start" }}>
                    <div>
                      <div style={{ display: "flex", alignItems: "center", gap: 8, marginBottom: 4 }}>
                        <SeverityBadge severity={e.severity} />
                        <StatusBadge status={e.status} />
                        <span style={{ fontSize: 11, color: FAINT, textTransform: "uppercase" as const, letterSpacing: "0.03em" }}>
                          {e.sourceModule} · {e.controlType.replace(/_/g, " ")}
                        </span>
                      </div>
                      <div style={{ fontSize: 13.5, color: INK }}>{e.description}</div>
                      <div style={{ fontSize: 11, color: FAINT, marginTop: 6 }}>Flagged {fmtD(e.detectedAt)}</div>
                      {e.status === "RESOLVED" && (
                        <div style={{ marginTop: 8, padding: "8px 10px", background: CANVAS, borderRadius: 6, fontSize: 12 }}>
                          <span style={{ color: MUTED }}>Resolved by {e.resolvedByName} on {e.resolvedAt && fmtD(e.resolvedAt)}</span>
                          {e.resolutionNotes && <div style={{ color: INK, marginTop: 2 }}>{e.resolutionNotes}</div>}
                        </div>
                      )}
                    </div>
                  </div>
                </PortalCard>
              ))}
            </div>
          )
        ) : tab === "findings" ? (
          findings.length === 0 ? (
            <Empty text="No Internal Audit findings have been shared with you." />
          ) : (
            <div style={{ display: "flex", flexDirection: "column", gap: 10 }}>
              <div style={{ fontSize: 12, color: MUTED }}>Only closed findings that the business chose to share appear here.</div>
              {findings.map(f => (
                <PortalCard key={f.id}>
                  <div style={{ display: "flex", alignItems: "center", gap: 8, marginBottom: 4 }}>
                    <SeverityBadge severity={f.severity} />
                    <span style={{ fontSize: 11, color: FAINT }}>Closed {f.closedAt ? fmtD(f.closedAt) : ""}{f.sharedAt ? ` · shared ${fmtD(f.sharedAt)}` : ""}</span>
                  </div>
                  <div style={{ fontSize: 13.5, fontWeight: 600, color: INK }}>{f.title}</div>
                  {f.description && <div style={{ fontSize: 13, color: INK, marginTop: 4 }}>{f.description}</div>}
                  {f.rootCause && <div style={{ fontSize: 12.5, color: MUTED, marginTop: 4 }}>Root cause: {f.rootCause}</div>}
                  {f.recommendation && <div style={{ fontSize: 12.5, color: MUTED, marginTop: 2 }}>Recommendation: {f.recommendation}</div>}
                  {f.managementResponse && <div style={{ fontSize: 12.5, color: MUTED, marginTop: 2 }}>Management response: {f.managementResponse}</div>}
                  {f.reopenedAt && <div style={{ fontSize: 12, color: MUTED, marginTop: 4 }}>Reopened {fmtD(f.reopenedAt)}{f.reopenReason ? `: ${f.reopenReason}` : ""}</div>}
                  {f.sharingReason && <div style={{ fontSize: 11, color: FAINT, marginTop: 4 }}>Shared because: {f.sharingReason}</div>}
                </PortalCard>
              ))}
            </div>
          )
        ) : (
          evidence.length === 0 ? (
            <Empty text="No evidence on file." />
          ) : (
            <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
              {evidence.map(e => (
                <div key={e.id} style={{ display: "flex", justifyContent: "space-between", alignItems: "center", background: "var(--hf-surface)", border: `1px solid ${BORDER}`, borderRadius: 10, padding: "10px 14px" }}>
                  <div>
                    <div style={{ fontSize: 13, fontWeight: 600, color: INK }}>{e.fileName}</div>
                    <div style={{ fontSize: 11, color: FAINT, marginTop: 2 }}>
                      {e.evidenceType} · {fmtSize(e.fileSizeBytes)} · uploaded by {e.uploadedByName ?? "—"} · {fmtD(e.createdAt)}
                    </div>
                  </div>
                </div>
              ))}
            </div>
          )
        )}
    </PortalFrame>
  )
}

function SeverityBadge({ severity }: { severity: string }) {
  const tones: Record<string, { c: string; bg: string }> = {
    WARNING: { c: "var(--hf-warning-text)", bg: "var(--hf-warning-soft)" },
    CRITICAL: { c: "var(--hf-danger-text)", bg: "var(--hf-danger-soft)" },
  }
  const t = tones[severity] ?? tones.WARNING
  return <span style={{ background: t.bg, color: t.c, padding: "2px 8px", borderRadius: 20, fontSize: 10, fontWeight: 700 }}>{severity}</span>
}

function StatusBadge({ status }: { status: string }) {
  const tones: Record<string, { c: string; bg: string }> = {
    OPEN: { c: "var(--hf-danger-text)", bg: "var(--hf-danger-soft)" },
    RESOLVED: { c: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)" },
    DISMISSED: { c: "var(--hf-text-muted)", bg: "var(--hf-surface-sunken)" },
  }
  const t = tones[status] ?? tones.OPEN
  return <span style={{ background: t.bg, color: t.c, padding: "2px 8px", borderRadius: 20, fontSize: 10, fontWeight: 700 }}>{status}</span>
}

function Empty({ text }: { text: string }) {
  return <div style={{ padding: 40, textAlign: "center" as const, color: FAINT, fontSize: 14, background: "var(--hf-surface)", border: `1px solid ${BORDER}`, borderRadius: 8 }}>{text}</div>
}
