// src/pages/recruitment-agency-portal/RecruitmentAgencyPortalClientDetailPage.tsx
import { useEffect, useState } from "react"
import { useParams } from "react-router-dom"
import { recruitmentAgencyPortalApi } from "../../api/recruitmentAgencyPortal.api"
import type { Requisition, Placement, AgencyInvoice, PortalClientSummary, PortalTimesheet, PortalFeedback } from "../../types/recruitmentAgencyPortal.types"
import { PortalShell } from "../accountant-portal/PortalShell"
import { color, radius, space, statusTone } from "../accountant-portal/portal-theme"

const fmtR = (n: any) => `R ${Number(n ?? 0).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}`

type TabId = "requisitions" | "timesheets" | "invoices"
const DAYS = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"]

export function RecruitmentAgencyPortalClientDetailPage() {
  const { clientId } = useParams<{ clientId: string }>()
  const [tab, setTab] = useState<TabId>("requisitions")
  const [clientName, setClientName] = useState("")

  const [requisitions, setRequisitions] = useState<Requisition[]>([])
  const [reqLoading, setReqLoading] = useState(true)
  const [expandedReq, setExpandedReq] = useState<string | null>(null)
  const [placements, setPlacements] = useState<Placement[]>([])

  const [sheets, setSheets] = useState<PortalTimesheet[]>([])
  const [sheetsLoading, setSheetsLoading] = useState(true)
  const [sheetError, setSheetError] = useState("")
  const [disputing, setDisputing] = useState<PortalTimesheet | null>(null)
  const [comment, setComment] = useState("")
  const [busy, setBusy] = useState("")

  const [feedback, setFeedback] = useState<PortalFeedback[]>([])
  const [giving, setGiving] = useState<Placement | null>(null)
  const [verdict, setVerdict] = useState("PROCEED")
  const [rating, setRating] = useState("")
  const [fbComment, setFbComment] = useState("")
  const [fbError, setFbError] = useState("")

  const [invoices, setInvoices] = useState<AgencyInvoice[]>([])
  const [invLoading, setInvLoading] = useState(true)

  useEffect(() => {
    if (!clientId) return
    recruitmentAgencyPortalApi.getMyClients().then((clients: PortalClientSummary[]) => {
      setClientName(clients.find(c => c.clientId === clientId)?.tradingName ?? "")
    })
    recruitmentAgencyPortalApi.getMyRequisitions(clientId).then(setRequisitions).finally(() => setReqLoading(false))
    recruitmentAgencyPortalApi.getMyTimesheets(clientId).then(setSheets).catch(() => setSheets([])).finally(() => setSheetsLoading(false))
    recruitmentAgencyPortalApi.getMyFeedback(clientId).then(setFeedback).catch(() => setFeedback([]))
    recruitmentAgencyPortalApi.getMyInvoices(clientId).then(res => setInvoices(res.content)).finally(() => setInvLoading(false))
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [clientId])

  const handleExpand = async (req: Requisition) => {
    if (expandedReq === req.id) { setExpandedReq(null); return }
    setExpandedReq(req.id)
    if (clientId) setPlacements(await recruitmentAgencyPortalApi.getMyPlacements(clientId, req.id))
  }

  const answer = async (s: PortalTimesheet, dispute: boolean) => {
    if (!clientId) return
    setBusy(s.id); setSheetError("")
    try {
      const updated = dispute ? await recruitmentAgencyPortalApi.disputeTimesheet(clientId, s.id, comment) : await recruitmentAgencyPortalApi.confirmTimesheet(clientId, s.id)
      setSheets(list => list.map(x => x.id === updated.id ? updated : x))
      setDisputing(null); setComment("")
    } catch (e: any) {
      setSheetError(e?.response?.data?.message ?? "Could not save your answer. The week may already have been approved.")
    } finally { setBusy("") }
  }

  const sendFeedback = async () => {
    if (!clientId || !giving) return
    if (verdict === "REJECT" && !fbComment.trim()) { setFbError("Please say why, so the agency can find you a better fit"); return }
    setBusy(giving.id); setFbError("")
    try {
      const saved = await recruitmentAgencyPortalApi.giveFeedback(clientId, giving.id, { verdict, rating: rating ? Number(rating) : null, comment: fbComment.trim() || null })
      setFeedback(list => [saved, ...list])
      setGiving(null); setVerdict("PROCEED"); setRating(""); setFbComment("")
    } catch (e: any) {
      setFbError(e?.response?.data?.message ?? "Could not send your feedback. Please try again.")
    } finally { setBusy("") }
  }

  const waiting = sheets.filter(s => !s.clientResponse).length
  const tabs: { id: TabId; label: string }[] = [
    { id: "requisitions", label: "Requisitions" },
    ...(sheetsLoading || sheets.length > 0 ? [{ id: "timesheets" as TabId, label: waiting > 0 ? `Timesheets (${waiting})` : "Timesheets" }] : []),
    { id: "invoices", label: "Invoices" },
  ]

  return (
    <PortalShell backTo="/recruitment-agency/portal">
      <div style={{ maxWidth: 780, margin: "0 auto", padding: `${space(9)} ${space(5)} ${space(12)}` }}>
        <h1 style={{ fontSize: 22, fontWeight: 800, color: color.ink, marginBottom: space(6) }}>{clientName || <span style={{ opacity: 0.3 }}>Loading…</span>}</h1>

        <div style={{ display: "flex", gap: space(1), borderBottom: `1px solid ${color.border}`, marginBottom: space(6) }}>
          {tabs.map(t => (
            <button key={t.id} onClick={() => setTab(t.id)} style={{ padding: `${space(2.5)} ${space(4)}`, background: "none", border: "none",
              borderBottom: tab === t.id ? `2px solid ${color.navy}` : "2px solid transparent", color: tab === t.id ? color.navyText : color.muted,
              fontWeight: tab === t.id ? 700 : 500, fontSize: 13.5, cursor: "pointer", marginBottom: -1 }}>{t.label}</button>
          ))}
        </div>

        {tab === "requisitions" && (
          reqLoading ? <LoadingRows /> : requisitions.length === 0 ? <EmptyState icon="📋" title="No open roles yet" body="Requisitions your agency is working on will appear here." /> : (
            <div style={{ display: "flex", flexDirection: "column", gap: space(2.5) }}>
              {requisitions.map(r => (
                <div key={r.id} style={{ background: color.surface, border: `1px solid ${color.border}`, borderRadius: radius.md }}>
                  <div style={{ padding: `${space(4)} ${space(5)}`, cursor: "pointer" }} onClick={() => handleExpand(r)}>
                    <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                      <span style={{ fontWeight: 700, fontSize: 14.5, color: color.ink }}>{r.title}</span>
                      <span style={{ background: (statusTone[r.status] ?? statusTone.PENDING).bg, color: (statusTone[r.status] ?? statusTone.PENDING).color, padding: "2px 9px", borderRadius: radius.pill, fontSize: 10.5, fontWeight: 700 }}>{r.status}</span>
                    </div>
                    <div style={{ fontSize: 12.5, color: color.faint, marginTop: space(1) }}>{r.candidateCount} candidate{r.candidateCount !== 1 ? "s" : ""} in pipeline</div>
                  </div>
                  {expandedReq === r.id && (
                    <div style={{ borderTop: `1px solid ${color.border}`, padding: space(4) }}>
                      {placements.length === 0 ? <div style={{ fontSize: 13, color: color.faint }}>No candidates submitted yet.</div> : placements.map(p => (
                        <div key={p.id} style={{ display: "flex", justifyContent: "space-between", padding: `${space(2)} 0`, borderBottom: `1px solid ${color.borderLight}` }}>
                          <span style={{ fontSize: 13, fontWeight: 600, color: color.ink }}>{p.candidateName}</span>
                          <span style={{ fontSize: 12, color: color.muted, display: "flex", alignItems: "center", gap: space(2) }}>
                            {(() => {
                              const last = feedback.find(f => f.placementId === p.id)
                              return last ? <em style={{ fontStyle: "normal", color: color.faint }}>You said: {last.verdict === "PROCEED" ? "proceed" : last.verdict === "HOLD" ? "hold" : "not for us"}</em> : null
                            })()}
                            {p.stage.replace(/_/g, " ")}
                            <button onClick={() => { setGiving(p); setFbError("") }} style={{ padding: "3px 10px", background: color.surface, color: color.navyText, border: `1px solid ${color.navy}`, borderRadius: radius.sm, fontSize: 11.5, fontWeight: 700, cursor: "pointer" }}>Give feedback</button>
                          </span>
                        </div>
                      ))}
                      {giving && (
                        <div style={{ marginTop: space(3), padding: space(4), border: `1px solid ${color.border}`, borderRadius: radius.md, background: color.surface }}>
                          <div style={{ fontWeight: 700, fontSize: 13.5, color: color.ink, marginBottom: space(2) }}>Your feedback on {giving.candidateName}</div>
                          <div style={{ display: "flex", gap: space(2), flexWrap: "wrap", marginBottom: space(2) }}>
                            {[["PROCEED", "Proceed"], ["HOLD", "Hold"], ["REJECT", "Not for us"]].map(([v, l]) => (
                              <button key={v} onClick={() => setVerdict(v)} style={{ padding: "5px 12px", borderRadius: radius.pill, fontSize: 12.5, fontWeight: 700, cursor: "pointer",
                                border: `1.5px solid ${verdict === v ? color.navy : color.border}`, background: verdict === v ? color.navy : color.surface, color: verdict === v ? "#fff" : color.ink }}>{l}</button>
                            ))}
                            <select value={rating} onChange={e => setRating(e.target.value)} style={{ padding: "5px 8px", border: `1px solid ${color.border}`, borderRadius: radius.sm, fontSize: 12.5 }}>
                              <option value="">No rating</option>
                              {[1, 2, 3, 4, 5].map(n => <option key={n} value={n}>{n} / 5</option>)}
                            </select>
                          </div>
                          <textarea value={fbComment} onChange={e => setFbComment(e.target.value)} rows={3} maxLength={1000}
                            placeholder={verdict === "REJECT" ? "Why? (required)" : "Anything the agency should know (optional)"}
                            style={{ width: "100%", boxSizing: "border-box", padding: "8px 10px", border: `1px solid ${color.border}`, borderRadius: radius.sm, fontSize: 13 }} />
                          {fbError && <div style={{ color: "var(--hf-danger-text)", fontSize: 12.5, marginTop: space(1) }}>{fbError}</div>}
                          <div style={{ display: "flex", justifyContent: "flex-end", gap: space(2), marginTop: space(2) }}>
                            <button onClick={() => setGiving(null)} style={{ padding: "6px 12px", background: color.surface, border: `1px solid ${color.border}`, borderRadius: radius.sm, fontSize: 12.5, cursor: "pointer" }}>Cancel</button>
                            <button onClick={sendFeedback} disabled={busy === giving.id} style={{ padding: "6px 14px", background: color.navy, color: "#fff", border: "none", borderRadius: radius.sm, fontSize: 12.5, fontWeight: 700, cursor: "pointer" }}>{busy === giving.id ? "Sending…" : "Send feedback"}</button>
                          </div>
                        </div>
                      )}
                    </div>
                  )}
                </div>
              ))}
            </div>
          )
        )}

        {tab === "timesheets" && (
          sheetsLoading ? <LoadingRows /> : sheets.length === 0 ? <EmptyState icon="🕒" title="No timesheets waiting" body="Hours your agency's temps have worked will appear here for you to confirm." /> : (
            <div style={{ display: "flex", flexDirection: "column", gap: space(2.5) }}>
              {sheetError && <div style={{ color: color.redText, fontSize: 13 }}>{sheetError}</div>}
              <div style={{ fontSize: 12.5, color: color.muted }}>Please confirm the hours below are correct, or tell us what is wrong. Your agency approves the week and invoices you after that.</div>
              {sheets.map(s => (
                <div key={s.id} style={{ padding: `${space(4)} ${space(5)}`, background: color.surface, border: `1px solid ${color.border}`, borderRadius: radius.md }}>
                  <div style={{ display: "flex", justifyContent: "space-between", alignItems: "baseline" }}>
                    <span style={{ fontWeight: 700, fontSize: 14.5, color: color.ink }}>{s.candidateName} <span style={{ fontWeight: 500, color: color.faint, fontSize: 12.5 }}>· {s.roleTitle}</span></span>
                    <span style={{ fontWeight: 700, color: color.ink }}>{s.totalHours} h</span>
                  </div>
                  <div style={{ fontSize: 12.5, color: color.faint, margin: `${space(1)} 0 ${space(2)}` }}>Week starting {new Date(s.weekStart + "T00:00:00").toLocaleDateString("en-ZA", { day: "numeric", month: "long", year: "numeric" })}</div>
                  <div style={{ display: "grid", gridTemplateColumns: "repeat(7, 1fr)", gap: 4, textAlign: "center" as const, fontSize: 12 }}>
                    {DAYS.map((d, i) => (
                      <div key={d} style={{ padding: "4px 0", background: color.borderLight, borderRadius: 4 }}>
                        <div style={{ color: color.faint, fontSize: 10.5 }}>{d}</div><div style={{ fontWeight: 600, color: color.ink }}>{s.hours[i] || "–"}</div>
                      </div>
                    ))}
                  </div>
                  {s.notes && <div style={{ fontSize: 12.5, color: color.muted, marginTop: space(2) }}>Note: {s.notes}</div>}
                  {s.clientResponse && (
                    <div style={{ fontSize: 12.5, marginTop: space(2), color: s.clientResponse === "DISPUTED" ? color.redText : color.muted, fontWeight: 600 }}>
                      You {s.clientResponse === "CONFIRMED" ? "confirmed" : "disputed"} these hours{s.clientComment ? `: "${s.clientComment}"` : ""}.
                    </div>
                  )}
                  {disputing?.id === s.id ? (
                    <div style={{ marginTop: space(3) }}>
                      <textarea value={comment} onChange={e => setComment(e.target.value)} maxLength={500} rows={2} placeholder="What is wrong with these hours?"
                        style={{ width: "100%", boxSizing: "border-box" as const, padding: space(2), border: `1px solid ${color.border}`, borderRadius: radius.md, fontSize: 13 }} />
                      <div style={{ display: "flex", gap: space(2), marginTop: space(2) }}>
                        <button disabled={busy === s.id || !comment.trim()} onClick={() => answer(s, true)} style={{ padding: `${space(2)} ${space(4)}`, background: color.navy, color: "#fff", border: "none", borderRadius: radius.md, fontWeight: 700, fontSize: 13, cursor: "pointer" }}>Send</button>
                        <button onClick={() => { setDisputing(null); setComment("") }} style={{ padding: `${space(2)} ${space(4)}`, background: "none", border: `1px solid ${color.border}`, borderRadius: radius.md, fontSize: 13, cursor: "pointer" }}>Cancel</button>
                      </div>
                    </div>
                  ) : (
                    <div style={{ display: "flex", gap: space(2), marginTop: space(3) }}>
                      {s.clientResponse !== "CONFIRMED" && <button disabled={busy === s.id} onClick={() => answer(s, false)} style={{ padding: `${space(2)} ${space(4)}`, background: color.navy, color: "#fff", border: "none", borderRadius: radius.md, fontWeight: 700, fontSize: 13, cursor: "pointer" }}>Confirm hours</button>}
                      <button onClick={() => { setDisputing(s); setComment("") }} style={{ padding: `${space(2)} ${space(4)}`, background: "none", border: `1px solid ${color.border}`, borderRadius: radius.md, fontSize: 13, cursor: "pointer" }}>{s.clientResponse === "DISPUTED" ? "Change comment" : "Something is wrong"}</button>
                    </div>
                  )}
                </div>
              ))}
            </div>
          )
        )}

        {tab === "invoices" && (
          invLoading ? <LoadingRows /> : invoices.length === 0 ? <EmptyState icon="🧾" title="No invoices yet" body="Placement fee invoices will appear here once a candidate is placed." /> : (
            <div style={{ display: "flex", flexDirection: "column", gap: space(2.5) }}>
              {invoices.map(inv => (
                <div key={inv.id} style={{ padding: `${space(4)} ${space(5)}`, background: color.surface, border: `1px solid ${color.border}`, borderRadius: radius.md, display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                  <div>
                    <div style={{ display: "flex", alignItems: "center", gap: space(2), marginBottom: space(1) }}>
                      <span style={{ fontWeight: 700, fontSize: 14.5, color: color.ink }}>{inv.invoiceNumber}</span>
                      <span style={{ background: (statusTone[inv.status] ?? statusTone.DRAFT).bg, color: (statusTone[inv.status] ?? statusTone.DRAFT).color, padding: "2px 9px", borderRadius: radius.pill, fontSize: 10.5, fontWeight: 700 }}>{inv.status}</span>
                    </div>
                    <div style={{ fontSize: 12.5, color: color.faint }}>{inv.description}</div>
                  </div>
                  <div style={{ textAlign: "right" as const }}>
                    <div style={{ fontWeight: 700, fontSize: 15, color: color.ink }}>{fmtR(inv.total)}</div>
                    {inv.balance > 0 && <div style={{ fontSize: 11.5, color: color.redText, fontWeight: 600 }}>{fmtR(inv.balance)} owing</div>}
                  </div>
                </div>
              ))}
            </div>
          )
        )}
      </div>
    </PortalShell>
  )
}

function LoadingRows() {
  return <div style={{ display: "flex", flexDirection: "column", gap: space(2.5) }}>{[0, 1, 2].map(i => <div key={i} style={{ height: 68, background: color.surface, border: `1px solid ${color.border}`, borderRadius: radius.md, opacity: 0.5 }} />)}</div>
}
function EmptyState({ icon, title, body }: { icon: string; title: string; body: string }) {
  return (
    <div style={{ textAlign: "center" as const, padding: `${space(12)} ${space(6)}`, background: color.surface, border: `1px dashed ${color.border}`, borderRadius: radius.lg }}>
      <div style={{ fontSize: 30, marginBottom: space(3) }}>{icon}</div>
      <div style={{ fontSize: 14.5, fontWeight: 700, color: color.ink, marginBottom: space(1) }}>{title}</div>
      <div style={{ fontSize: 13, color: color.muted, maxWidth: 300, margin: "0 auto" }}>{body}</div>
    </div>
  )
}
