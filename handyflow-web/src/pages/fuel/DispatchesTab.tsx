// src/pages/fuel/DispatchesTab.tsx
// KEY FIX: res.data?.data?.content — was res.data.content which skips ApiResponse wrapper
import { KpiGrid, KpiTile } from "./fuelUi"
import { usePermissions } from "../../hooks/usePermission"
import { useState, Fragment } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import ReverseModal from "./ReverseModal"
import { Plus, Fuel, Droplets, Users, X, AlertCircle, AlertTriangle, List, BarChart3, Download } from "lucide-react"
import { forecourtTankChoices } from "./forecourtSupplyOps"
import { RecipientPicker, useRecipientChoices } from "./RecipientPicker"
import { dispatchUnitCost, recipientFields, recipientKey, recipientReady, type RecipientKind } from "./recipientOps"
import { asDispatchSummary, currentSaMonth, saMonth, truncationNote } from "./listSummaryOps"

const unwrap     = (r: any) => { const p = r.data?.data ?? r.data; return p?.content ?? p ?? [] }
const unwrapList = (r: any): any[] => { const d = r.data?.data ?? r.data; return Array.isArray(d) ? d : (d?.content ?? []) }
const fmtDate    = (iso: string) => new Date(iso).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" })
const fmtTime    = (iso: string) => new Date(iso).toLocaleTimeString("en-ZA", { hour: "2-digit", minute: "2-digit" })
const fmtRTotal  = (n: any)     => `R ${Number(n ?? 0).toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`

const EMPTY_FORM = { recipientKind: "OTHER" as RecipientKind, recipientId: "", tankId: "", litresDispensed: "", pricePerLitre: "", recipientName: "", authorisedBy: "", odometerReading: "", hoursReading: "", notes: "", destinationDepotId: "", destinationTankId: "", projectId: "", projectBudgetLineId: "" }

export default function DispatchesTab() {
  // Writes need the operations permission on the server; hide the buttons from read-only users instead of letting them hit a 403.
  const canOps = usePermissions(["FUEL_MANAGE", "FUEL_OPERATIONS_MANAGE"])
  const qc = useQueryClient()
  const [showDispatch, setShowDispatch] = useState(false)
  const [filterMonth, setFilterMonth]   = useState(currentSaMonth())
  const [view, setView]                 = useState<"log" | "rollup">("log")
  const [reversing, setReversing]       = useState<any | null>(null)
  const [showReversed, setShowReversed] = useState(false)

  // FIX: "no monthly fuel-usage report PDF" gap — exports the currently
  // selected month (same scope as the rollup table on screen) as a PDF via
  // the same server-side grouping the rollup view uses, so the export
  // matches what's visible rather than being computed twice.
  const downloadUsageReport = async () => {
    const [y, m] = filterMonth.split("-").map(Number)
    const from = new Date(Date.UTC(y, m - 1, 1)).toISOString()
    const to = new Date(Date.UTC(y, m, 1)).toISOString()
    const r = await apiClient.get(`/api/v1/fuel/dispatches/usage-report?from=${from}&to=${to}`, { responseType: "blob" })
    const url = window.URL.createObjectURL(new Blob([r.data]))
    const link = document.createElement("a")
    link.href = url
    link.download = `fuel-usage-report-${filterMonth}.pdf`
    document.body.appendChild(link)
    link.click()
    link.remove()
    window.URL.revokeObjectURL(url)
  }
  const [error, setError]               = useState("")
  const [form, setForm]                 = useState(EMPTY_FORM)
  const recipient = useRecipientChoices(form.recipientKind)
  const recipientState = { kind: form.recipientKind, id: form.recipientId, text: form.recipientName }
  // FIX (P1 backlog): every dispatch is already submitted to the
  // Approvals engine for review (see FuelService.submitDispatchForReview's
  // own comment), but there was no way to see the result anywhere.
  // Lazy, one-at-a-time fetch on click rather than eagerly fetching for
  // up to 200 visible rows at once.
  const [expandedApprovalId, setExpandedApprovalId] = useState<string | null>(null)
  const approvalStatusQuery = useQuery<any>({
    queryKey: ["dispatch-approval-status", expandedApprovalId],
    queryFn: async () => (await apiClient.get(`/api/v1/fuel/dispatches/${expandedApprovalId}/approval-status`)).data,
    enabled: !!expandedApprovalId,
  })

  // The selected month only (South African time), so an older month is not cut off by the latest-200 limit.
  const { data: dispatches = [], isLoading } = useQuery<any[]>({
    queryKey: ["dispatches", "list", filterMonth],
    queryFn: async () => unwrap(await apiClient.get(`/api/v1/fuel/dispatches?size=200&sort=dispatchedAt,desc&month=${filterMonth}`)),
  })

  // Totals for the month from the server, which counts every dispatch (the list above loads only the latest 200).
  const summaryQ = useQuery({
    queryKey: ["dispatches", "summary", filterMonth],
    queryFn: async () => asDispatchSummary(unwrap(await apiClient.get(`/api/v1/fuel/dispatches/summary?month=${filterMonth}`))),
  })
  const summary = summaryQ.data ?? null

  // Optional: the forecourt (a depot) a supply run is delivered to, so its receipts can be matched to this dispatch later.
  const { data: depotList = [] } = useQuery<any[]>({
    queryKey: ["fuel-depots"], retry: false,
    queryFn: async () => { const d = (await apiClient.get("/api/v1/fuel/depots")).data; const l = d?.data ?? d; return Array.isArray(l) ? l : [] },
  })
  // The tanks by depot, so a supply run can go straight into a forecourt tank as one stock transfer.
  interface CostTarget { projectId: string; projectNumber: string; projectName: string; lines: { id: string; label: string }[] }
  const { data: costTargets = [] } = useQuery<CostTarget[]>({
    queryKey: ["pm-cost-targets"],
    retry: false,
    queryFn: async () => { const r = await apiClient.get("/api/v1/projects/cost-targets"); return r.data?.data ?? r.data ?? [] },
  })
  const { data: stockTanks = [] } = useQuery<any[]>({
    queryKey: ["fuel-availability-tanks"], retry: false, enabled: depotList.length > 1,
    queryFn: async () => { const d = (await apiClient.get("/api/v1/fuel/availability")).data; const l = (d?.data ?? d)?.tanks; return Array.isArray(l) ? l : [] },
  })
  const { data: tanks = [] } = useQuery<any[]>({
    queryKey: ["tanks"],
    queryFn: async () => unwrapList(await apiClient.get("/api/v1/fuel/tanks")),
  })

  const dispatchFuel = useMutation({
    mutationFn: ({ tankId, body }: { tankId: string; body: any }) =>
      apiClient.post(`/api/v1/fuel/tanks/${tankId}/dispatch`, body),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ["dispatches"] }); qc.invalidateQueries({ queryKey: ["tanks"] }); setShowDispatch(false); setForm(EMPTY_FORM); setError("") },
    onError: (e: any) => setError(e.response?.data?.message ?? "Failed to dispatch fuel"),
  })

  // Reversed dispatches never count towards totals or the rollup; they are
  // listed (muted) only when "Show reversed" is on, for audit.
  const inMonth = (dispatches as any[]).filter(d => saMonth(d.dispatchedAt) === filterMonth)
  const filtered = inMonth.filter(d => !d.reversedAt)
  const reversedCount = inMonth.length - filtered.length
  const logRows = showReversed ? inMonth : filtered
  const selectedTank = (tanks as any[]).find(t => t.id === form.tankId)
  const intoTanks = forecourtTankChoices(stockTanks as any[], form.destinationDepotId, selectedTank)

  const totalLitres = filtered.reduce((s, d) => s + Number(d.litresDispensed ?? 0), 0)

  // FIX: "no dispatch-to-cost-center rollup" gap — vehicleId/assetId/customerId/
  // recipientName are all already captured per dispatch, just never grouped into
  // an answer to "how much fuel did X consume this month". Groups by
  // recipientName since that's the one field guaranteed to be a readable label
  // on every dispatch (vehicleId/assetId are foreign keys into Fleet/Earthmoving,
  // which this module doesn't have names for) — same label already shown in the
  // Recipient column of the log view below, so this reads as a summary of it
  // rather than a second, differently-labeled view of the same data.
  const rollupMap = new Map<string, { label: string; litres: number; cost: number; count: number; lastDispatchedAt: string; hasUnpriced: boolean }>()
  filtered.forEach(d => {
    const key = recipientKey(d)
    const label = (d.recipientName || "").trim() || "Unassigned"
    const litres = Number(d.litresDispensed ?? 0)
    const unit = dispatchUnitCost(d)
    const priced = unit != null
    const cost = priced ? litres * unit : 0
    const existing = rollupMap.get(key) ?? { label, litres: 0, cost: 0, count: 0, lastDispatchedAt: d.dispatchedAt, hasUnpriced: false }
    existing.litres += litres
    existing.cost += cost
    existing.count += 1
    existing.hasUnpriced = existing.hasUnpriced || !priced
    if (d.dispatchedAt > existing.lastDispatchedAt) existing.lastDispatchedAt = d.dispatchedAt
    rollupMap.set(key, existing)
  })
  const rollup = Array.from(rollupMap.values()).sort((a, b) => b.litres - a.litres)

  const months: string[] = []
  for (let i = 0; i < 6; i++) {
    const d = new Date(); d.setMonth(d.getMonth() - i)
    months.push(d.toISOString().slice(0, 7))
  }

  const inp: React.CSSProperties = { width: "100%", padding: "9px 12px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 14, boxSizing: "border-box" as const, outline: "none" }
  const lbl: React.CSSProperties = { display: "block", fontSize: 13, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 5 }

  return (
    <div>
      {/* Stats */}
      <div style={{ marginBottom: 22 }}>
        <KpiGrid>
          <KpiTile label="Total dispatches" tone="blue" icon={Fuel} value={summary ? summary.count : filtered.length} />
          <KpiTile label="Total litres out" tone="violet" icon={Droplets} value={`${(summary ? summary.litres : totalLitres).toLocaleString()} L`} />
          <KpiTile label="Unique recipients" tone="green" icon={Users} value={summary ? summary.uniqueRecipients : new Set(filtered.map(d => recipientKey(d))).size} />
        </KpiGrid>
        {summary && truncationNote(inMonth.length, summary.count + summary.reversedCount, "dispatches this month") && (
          <p style={{ margin: "8px 0 0", fontSize: 12, color: "var(--hf-text-muted)" }}>{truncationNote(inMonth.length, summary.count + summary.reversedCount, "dispatches this month")} The list and the usage view below show only the loaded ones.</p>
        )}
      </div>

      {/* Toolbar */}
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 18, flexWrap: "wrap", gap: 10 }}>
        <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
          {months.map(m => (
            <button key={m} onClick={() => setFilterMonth(m)}
              style={{ padding: "5px 12px", borderRadius: 20, fontSize: 12, cursor: "pointer", border: "none", fontWeight: filterMonth === m ? 600 : 400,
                background: filterMonth === m ? "var(--hf-primary)" : "var(--hf-surface-sunken)",
                color: filterMonth === m ? "var(--hf-text-on-solid)" : "var(--hf-text-muted)" }}>
              {new Date(m + "-01").toLocaleDateString("en-ZA", { month: "short", year: "numeric" })}
            </button>
          ))}
        </div>
        {canOps && (
        <button onClick={() => { setShowDispatch(true); setError("") }}
          style={{ display: "flex", alignItems: "center", gap: 7, background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 8, padding: "9px 18px", fontSize: 14, fontWeight: 600, cursor: "pointer" }}>
          <Plus size={15} /> Dispatch Fuel
        </button>
        )}
      </div>

      {/* Log / Rollup toggle */}
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 16, flexWrap: "wrap", gap: 10 }}>
        <div style={{ display: "flex", gap: 2, background: "var(--hf-surface-sunken)", borderRadius: 8, padding: 3, width: "fit-content" }}>
          {([
            { key: "log", label: "Log", icon: List },
            { key: "rollup", label: "By Vehicle / Cost Center", icon: BarChart3 },
          ] as const).map(v => (
            <button key={v.key} onClick={() => setView(v.key)}
              style={{ display: "flex", alignItems: "center", gap: 6, padding: "6px 12px", borderRadius: 6, border: "none", cursor: "pointer", fontSize: 12, fontWeight: 700,
                background: view === v.key ? "var(--hf-surface)" : "transparent", color: view === v.key ? "var(--hf-primary-text)" : "var(--hf-text-muted)",
                boxShadow: view === v.key ? "0 1px 2px rgba(0,0,0,0.08)" : "none" }}>
              <v.icon size={13} /> {v.label}
            </button>
          ))}
        </div>
        <button onClick={downloadUsageReport}
          style={{ display: "flex", alignItems: "center", gap: 6, background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 8, padding: "8px 14px", fontSize: 12, fontWeight: 600, color: "var(--hf-accent-text)", cursor: "pointer" }}>
          <Download size={13} /> Download usage report (PDF)
        </button>
      </div>

      {isLoading ? (
        <div style={{ textAlign: "center", padding: 40, color: "var(--hf-text-faint)" }}>Loading...</div>
      ) : filtered.length === 0 ? (
        <div style={{ textAlign: "center", padding: "60px 20px", color: "var(--hf-text-faint)" }}>
          <Fuel size={40} style={{ margin: "0 auto 12px", opacity: 0.4 }} />
          <div style={{ fontWeight: 600, color: "var(--hf-text-tertiary)" }}>No dispatches for this period</div>
        </div>
      ) : view === "rollup" ? (
        <>
        <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, overflow: "hidden" }}>
          <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 14 }}>
            <thead>
              <tr style={{ background: "var(--hf-surface-muted)", borderBottom: "1px solid var(--hf-border)" }}>
                {["Vehicle / Recipient","Dispatches","Total Litres","Total Cost","Last Dispatch"].map(h => (
                  <th key={h} style={{ padding: "11px 14px", textAlign: "left", fontWeight: 700, fontSize: 11, color: "var(--hf-text-muted)", letterSpacing: "0.05em", whiteSpace: "nowrap" }}>{h}</th>
                ))}
              </tr>
            </thead>
            <tbody>
              {rollup.map((r, i) => (
                <tr key={r.label} style={{ borderBottom: i < rollup.length - 1 ? "1px solid var(--hf-border-subtle)" : "none", background: "var(--hf-surface)" }}>
                  <td style={{ padding: "12px 14px", fontWeight: 600, color: r.label === "Unassigned" ? "var(--hf-text-faint)" : "var(--hf-text)" }}>{r.label}</td>
                  <td style={{ padding: "12px 14px", color: "var(--hf-text-tertiary)" }}>{r.count}</td>
                  <td style={{ padding: "12px 14px", fontWeight: 700, color: "var(--hf-danger-text)" }}>{r.litres.toLocaleString()} L</td>
                  <td style={{ padding: "12px 14px", fontWeight: 700, color: "var(--hf-text)" }}>
                    {fmtRTotal(r.cost)}
                    {r.hasUnpriced && <span style={{ marginLeft: 6, fontSize: 11, fontWeight: 400, color: "var(--hf-text-faint)" }}>(partial — some dispatches have no cost or price)</span>}
                  </td>
                  <td style={{ padding: "12px 14px", color: "var(--hf-text-muted)", fontSize: 12, whiteSpace: "nowrap" }}>{fmtDate(r.lastDispatchedAt)}</td>
                </tr>
              ))}
            </tbody>
            <tfoot>
              <tr style={{ background: "var(--hf-surface-muted)", borderTop: "2px solid var(--hf-border)" }}>
                <td style={{ padding: "12px 14px", fontWeight: 700, color: "var(--hf-text)" }}>Total</td>
                <td style={{ padding: "12px 14px", fontWeight: 700, color: "var(--hf-text)" }}>{filtered.length}</td>
                <td style={{ padding: "12px 14px", fontWeight: 700, color: "var(--hf-danger-text)" }}>{totalLitres.toLocaleString()} L</td>
                <td style={{ padding: "12px 14px", fontWeight: 700, color: "var(--hf-text)" }}>{fmtRTotal(rollup.reduce((s, r) => s + r.cost, 0))}</td>
                <td />
              </tr>
            </tfoot>
          </table>
        </div>
        <div style={{ marginTop: 8, fontSize: 12, color: "var(--hf-text-faint)" }}>Cost is the tank's average cost when the fuel left (the selling price if none was recorded).</div>
        </>
      ) : (
        <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, overflow: "hidden" }}>
          <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 14 }}>
            <thead>
              <tr style={{ background: "var(--hf-surface-muted)", borderBottom: "1px solid var(--hf-border)" }}>
                {["Recipient","Litres","Level Change","Price/L","Authorised By","Odometer / Hours","Date & Time","Review",""].map(h => (
                  <th key={h} style={{ padding: "11px 14px", textAlign: "left", fontWeight: 700, fontSize: 11, color: "var(--hf-text-muted)", letterSpacing: "0.05em", whiteSpace: "nowrap" }}>{h}</th>
                ))}
              </tr>
            </thead>
            <tbody>
              {logRows.map((d, i) => (
                <Fragment key={d.id}>
                <tr style={{ borderBottom: expandedApprovalId === d.id || i < logRows.length - 1 ? "1px solid var(--hf-border-subtle)" : "none", background: "var(--hf-surface)", opacity: d.reversedAt ? 0.55 : 1 }}>
                  <td style={{ padding: "12px 14px" }}>
                    <div style={{ fontWeight: 600, color: "var(--hf-text)" }}>{d.recipientName || "—"}{d.transferId && <span style={{ fontWeight: 400, fontSize: 11, color: "var(--hf-text-muted)" }}> · delivered by transfer</span>}</div>
                  </td>
                  <td style={{ padding: "12px 14px", fontWeight: 700, color: "var(--hf-danger-text)", whiteSpace: "nowrap" }}>
                    −{Number(d.litresDispensed).toLocaleString()} L
                  </td>
                  <td style={{ padding: "12px 14px", fontSize: 12, color: "var(--hf-text-tertiary)", whiteSpace: "nowrap" }}>
                    {d.levelBefore != null ? `${Number(d.levelBefore).toLocaleString()} L` : "—"}
                    <span style={{ margin: "0 5px", color: "var(--hf-text-disabled)" }}>→</span>
                    {d.levelAfter != null ? <strong style={{ color: "var(--hf-accent-text)" }}>{Number(d.levelAfter).toLocaleString()} L</strong> : "—"}
                  </td>
                  <td style={{ padding: "12px 14px", color: "var(--hf-text-tertiary)" }}>{d.pricePerLitre ? `R ${Number(d.pricePerLitre).toFixed(4)}` : "—"}</td>
                  <td style={{ padding: "12px 14px", color: "var(--hf-text-tertiary)" }}>{d.authorisedBy || "—"}</td>
                  <td style={{ padding: "12px 14px", fontSize: 12, color: "var(--hf-text-muted)" }}>
                    {d.odometerReading ? `${Number(d.odometerReading).toLocaleString()} km` : ""}
                    {d.hoursReading ? ` ${Number(d.hoursReading).toFixed(1)} hrs` : ""}
                    {!d.odometerReading && !d.hoursReading ? "—" : ""}
                  </td>
                  <td style={{ padding: "12px 14px", color: "var(--hf-text-muted)", fontSize: 12, whiteSpace: "nowrap" }}>
                    {fmtDate(d.dispatchedAt)}<br />
                    <span style={{ color: "var(--hf-text-faint)" }}>{fmtTime(d.dispatchedAt)}</span>
                  </td>
                  <td style={{ padding: "12px 14px" }}>
                    <button onClick={() => setExpandedApprovalId(expandedApprovalId === d.id ? null : d.id)}
                      style={{ fontSize: 11, padding: "4px 10px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text-muted)", cursor: "pointer", whiteSpace: "nowrap" }}>
                      {expandedApprovalId === d.id ? "Hide" : "Status"}
                    </button>
                  </td>
                  <td style={{ padding: "12px 14px", whiteSpace: "nowrap" }}>
                    {d.reversedAt
                      ? <span title={d.reversalReason ?? ""} style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-danger-text)" }}>Reversed</span>
                      : canOps ? <button onClick={() => setReversing(d)} style={{ fontSize: 11, padding: "4px 10px", borderRadius: 6, border: "1px solid var(--hf-danger-border)", background: "var(--hf-danger-soft)", color: "var(--hf-danger-text)", cursor: "pointer" }}>Reverse</button> : null}
                  </td>
                </tr>
                {expandedApprovalId === d.id && (
                  <tr style={{ borderBottom: i < filtered.length - 1 ? "1px solid var(--hf-border-subtle)" : "none" }}>
                    <td colSpan={9} style={{ padding: "10px 14px", background: "var(--hf-surface-muted)" }}>
                      {approvalStatusQuery.isLoading ? (
                        <span style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>Loading…</span>
                      ) : !approvalStatusQuery.data ? (
                        <span style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>No review record — auto-approved (no review rule configured for this tenant).</span>
                      ) : (
                        <div>
                          <div style={{ display: "flex", alignItems: "center", gap: 10, marginBottom: approvalStatusQuery.data.steps?.length ? 8 : 0 }}>
                            <span style={{
                              fontSize: 11, fontWeight: 700, padding: "3px 10px", borderRadius: 20,
                              background: approvalStatusQuery.data.status === "APPROVED" ? "var(--hf-success-soft-strong)" : approvalStatusQuery.data.status === "REJECTED" ? "var(--hf-danger-soft)" : "var(--hf-warning-soft)",
                              color: approvalStatusQuery.data.status === "APPROVED" ? "var(--hf-success-text-strong)" : approvalStatusQuery.data.status === "REJECTED" ? "var(--hf-danger-text)" : "var(--hf-warning-text-strong)",
                            }}>{approvalStatusQuery.data.status}</span>
                            {approvalStatusQuery.data.approvalMode && <span style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>{approvalStatusQuery.data.approvalMode.replace(/_/g, " ")}</span>}
                          </div>
                          {(approvalStatusQuery.data.steps ?? []).map((s: any) => (
                            <div key={s.id} style={{ fontSize: 12, color: "var(--hf-text-tertiary)", padding: "3px 0" }}>
                              Step {s.stepOrder + 1}: <strong>{s.approverName ?? s.approverValue}</strong> — <span style={{ color: s.status === "APPROVED" ? "var(--hf-success-text-strong)" : s.status === "REJECTED" ? "var(--hf-danger-text)" : "var(--hf-text-faint)" }}>{s.status}</span>
                              {s.comment && <span style={{ color: "var(--hf-text-faint)" }}> — "{s.comment}"</span>}
                            </div>
                          ))}
                        </div>
                      )}
                    </td>
                  </tr>
                )}
                </Fragment>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {view === "log" && reversedCount > 0 && (
        <label style={{ display: "inline-flex", alignItems: "center", gap: 6, marginTop: 12, fontSize: 12, color: "var(--hf-text-muted)" }}>
          <input type="checkbox" checked={showReversed} onChange={e => setShowReversed(e.target.checked)} />
          Show {reversedCount} reversed {reversedCount === 1 ? "entry" : "entries"} (not counted in totals)
        </label>
      )}
      {reversing && (
        <ReverseModal
          title="Reverse dispatch"
          summary={`This puts ${Number(reversing.litresDispensed).toLocaleString()} L back into the tank${reversing.recipientName ? ` (issued to ${reversing.recipientName})` : ""}. The original record is kept for audit. A linked Fleet fill-up, if any, is not removed automatically.`}
          endpoint={`/api/v1/fuel/dispatches/${reversing.id}/reverse`}
          invalidate={[["dispatches"], ["tanks"]]}
          onClose={() => setReversing(null)}
        />
      )}

      {/* Dispatch Modal */}
      {showDispatch && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000, backdropFilter: "blur(2px)" }}>
          <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 28, width: 560, maxHeight: "90vh", overflowY: "auto", boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }}>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 22 }}>
              <h3 style={{ margin: 0, fontSize: 17, fontWeight: 700, color: "var(--hf-text)" }}>Dispatch Fuel</h3>
              <button onClick={() => { setShowDispatch(false); setError("") }} style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-text-faint)", display: "flex" }}><X size={20} /></button>
            </div>

            <div style={{ display: "flex", flexDirection: "column", gap: 14 }}>
              <div>
                <label style={lbl}>Source Tank *</label>
                <select value={form.tankId} onChange={e => setForm(f => ({ ...f, tankId: e.target.value }))} style={{ ...inp, background: "var(--hf-surface)" }}>
                  <option value="">Select tank...</option>
                  {(tanks as any[]).map(t => <option key={t.id} value={t.id}>{t.name} — {Number(t.currentLitres).toLocaleString()} L available ({t.fuelType})</option>)}
                </select>
              </div>

              <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 14 }}>
                <div>
                  <label style={lbl}>Litres to Dispatch *</label>
                  <input type="number" value={form.litresDispensed} onChange={e => setForm(f => ({ ...f, litresDispensed: e.target.value }))} placeholder="350" style={inp} autoFocus />
                </div>
                <div>
                  <label style={lbl}>Price per Litre (R)</label>
                  <input type="number" step="0.0001" value={form.pricePerLitre} onChange={e => setForm(f => ({ ...f, pricePerLitre: e.target.value }))} placeholder="22.8500" style={inp} />
                </div>
                <RecipientPicker kind={form.recipientKind} id={form.recipientId} text={form.recipientName}
                  choices={recipient.choices} loading={recipient.loading} failed={recipient.failed}
                  onKind={k => setForm(f => ({ ...f, recipientKind: k, recipientId: "", recipientName: "" }))}
                  onId={id => setForm(f => ({ ...f, recipientId: id }))}
                  onText={t => setForm(f => ({ ...f, recipientName: t }))}
                  inputStyle={inp} labelStyle={lbl} />
                {depotList.length > 1 && <div>
                  <label style={lbl} htmlFor="dsp-dest">Delivering to forecourt</label>
                  <select id="dsp-dest" value={form.destinationDepotId} onChange={e => setForm(f => ({ ...f, destinationDepotId: e.target.value, destinationTankId: "" }))} style={inp}>
                    <option value="">Not a supply run</option>
                    {depotList.map(x => <option key={x.id} value={x.id}>{x.code} - {x.name}</option>)}
                  </select>
                </div>}
                {form.destinationDepotId && intoTanks.length > 0 && <div>
                  <label style={lbl} htmlFor="dsp-dest-tank">Into forecourt tank</label>
                  <select id="dsp-dest-tank" value={form.destinationTankId} onChange={e => setForm(f => ({ ...f, destinationTankId: e.target.value }))} style={inp}>
                    <option value="">The forecourt will record a receipt</option>
                    {intoTanks.map(t => <option key={t.id} value={t.id}>{t.name}</option>)}
                  </select>
                  {form.destinationTankId && <p role="note" style={{ fontSize: 11.5, color: "var(--hf-text-muted)", margin: "4px 0 0" }}>The fuel moves straight into that tank as one stock transfer. The forecourt must not also record a receipt for this run.</p>}
                </div>}
                <div>
                  <label style={lbl}>Authorised By</label>
                  <input value={form.authorisedBy} onChange={e => setForm(f => ({ ...f, authorisedBy: e.target.value }))} placeholder="Thabo Mokoena" style={inp} />
                </div>
                <div>
                  <label style={lbl}>Odometer Reading (km)</label>
                  <input type="number" value={form.odometerReading} onChange={e => setForm(f => ({ ...f, odometerReading: e.target.value }))} placeholder="45 000" style={inp} />
                </div>
                <div>
                  <label style={lbl}>Machine Hours</label>
                  <input type="number" step="0.1" value={form.hoursReading} onChange={e => setForm(f => ({ ...f, hoursReading: e.target.value }))} placeholder="4 250.0" style={inp} />
                </div>
              </div>

              {form.recipientKind === "VEHICLE" && costTargets.length > 0 && (
                <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12 }}>
                  <div>
                    <label style={lbl}>Charge to project</label>
                    <select aria-label="Charge to project" value={form.projectId} onChange={e => setForm(f => ({ ...f, projectId: e.target.value, projectBudgetLineId: "" }))} style={inp}>
                      <option value="">Not charged to a project</option>
                      {costTargets.map(t => <option key={t.projectId} value={t.projectId}>{t.projectNumber} — {t.projectName}</option>)}
                    </select>
                  </div>
                  <div>
                    <label style={lbl}>Budget line {form.projectId ? "*" : ""}</label>
                    <select aria-label="Budget line" value={form.projectBudgetLineId} disabled={!form.projectId} onChange={e => setForm(f => ({ ...f, projectBudgetLineId: e.target.value }))} style={inp}>
                      <option value="">{form.projectId ? "Choose a line" : "—"}</option>
                      {(costTargets.find(t => t.projectId === form.projectId)?.lines ?? []).map(l => <option key={l.id} value={l.id}>{l.label}</option>)}
                    </select>
                  </div>
                </div>
              )}

              {selectedTank && form.litresDispensed && (
                <div style={{ padding: "10px 14px", background: Number(form.litresDispensed) > Number(selectedTank.currentLitres) ? "var(--hf-danger-soft)" : "var(--hf-success-soft)", border: `1px solid ${Number(form.litresDispensed) > Number(selectedTank.currentLitres) ? "var(--hf-danger-border)" : "var(--hf-success-border-subtle)"}`, borderRadius: 8, fontSize: 13, fontWeight: 600, display: "flex", alignItems: "center", gap: 8, color: Number(form.litresDispensed) > Number(selectedTank.currentLitres) ? "var(--hf-danger-text)" : "var(--hf-success-text-strong)" }}>
                  {Number(form.litresDispensed) > Number(selectedTank.currentLitres)
                    ? <><AlertTriangle size={14} /> Insufficient stock — available: {Number(selectedTank.currentLitres).toLocaleString()} L</>
                    : <>After dispatch: {(Number(selectedTank.currentLitres) - Number(form.litresDispensed)).toLocaleString()} L remaining</>}
                </div>
              )}
            </div>

            {error && <div style={{ marginTop: 14, padding: "10px 12px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 8, fontSize: 13, color: "var(--hf-danger-text)", display: "flex", alignItems: "center", gap: 8 }}><AlertCircle size={14} />{error}</div>}

            <div style={{ display: "flex", gap: 10, justifyContent: "flex-end", marginTop: 20 }}>
              <button onClick={() => { setShowDispatch(false); setError("") }} style={{ padding: "9px 18px", border: "1px solid var(--hf-border)", borderRadius: 9, background: "var(--hf-surface)", fontSize: 14, cursor: "pointer", color: "var(--hf-text-secondary)" }}>Cancel</button>
              <button
                onClick={() => dispatchFuel.mutate({ tankId: form.tankId, body: { litresDispensed: Number(form.litresDispensed), pricePerLitre: form.pricePerLitre ? Number(form.pricePerLitre) : null, dispatchedAt: new Date().toISOString(), ...recipientFields(recipientState, recipient.choices), authorisedBy: form.authorisedBy || null, odometerReading: form.odometerReading ? Number(form.odometerReading) : null, hoursReading: form.hoursReading ? Number(form.hoursReading) : null, notes: form.notes || null, ...(form.destinationDepotId ? { destinationDepotId: form.destinationDepotId } : {}), ...(form.destinationDepotId && form.destinationTankId ? { destinationTankId: form.destinationTankId } : {}), ...(form.recipientKind === "VEHICLE" && form.projectId && form.projectBudgetLineId ? { projectId: form.projectId, projectBudgetLineId: form.projectBudgetLineId } : {}) } })}
                disabled={!form.tankId || !form.litresDispensed || !recipientReady(recipientState, recipient.choices) || Number(form.litresDispensed) > Number(selectedTank?.currentLitres ?? 0) || (form.recipientKind === "VEHICLE" && !!form.projectId && !form.projectBudgetLineId) || dispatchFuel.isPending}
                style={{ padding: "9px 22px", background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 9, fontSize: 14, fontWeight: 700, cursor: "pointer" }}>
                {dispatchFuel.isPending ? "Dispatching..." : "Dispatch Fuel"}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
