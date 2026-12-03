// src/pages/recruitment-agency/CandidateTimelinePanel.tsx
//
// One history of the candidate: applications, being put forward, interviews and their results, assessments, messages and client
// feedback, newest first. It only reads what the other cards on this page hold, so nothing is entered twice.
import { useEffect, useState } from "react"
import { Card } from "../../components/DashboardBits"
import { recruitmentAgencyApi } from "../../api/recruitmentAgency.api"
import { TIMELINE_KIND_LABEL, type CandidateTimeline, type TimelineKind } from "../../types/recruitmentAgency.types"
import { FAINT, INK, MUTED, Empty, ErrorBox } from "./RecruitmentAgencyPage"

const msg = (e: any, fallback: string) => e?.response?.data?.message ?? fallback
const fmtT = (iso: string) => new Date(iso).toLocaleString("en-ZA", { day: "numeric", month: "short", year: "numeric", hour: "2-digit", minute: "2-digit" })
const DOT: Record<TimelineKind, string> = {
  CANDIDATE: "#64748b", APPLICATION: "#2563eb", PLACEMENT: "#7c3aed", INTERVIEW: "#0d9488", ASSESSMENT: "#d97706", MESSAGE: "#475569", FEEDBACK: "#be185d",
}
const PAGE = 15

export function CandidateTimelineCard({ candidateId }: { candidateId: string }) {
  const [data, setData] = useState<CandidateTimeline | null>(null)
  const [error, setError] = useState("")
  const [only, setOnly] = useState<TimelineKind | "">("")
  const [shown, setShown] = useState(PAGE)

  useEffect(() => {
    recruitmentAgencyApi.getCandidateTimeline(candidateId).then(setData).catch(e => setError(msg(e, "Could not load the history")))
  }, [candidateId])

  const kinds = data ? (Object.keys(TIMELINE_KIND_LABEL) as TimelineKind[]).filter(k => data.events.some(e => e.kind === k)) : []
  const events = (data?.events ?? []).filter(e => !only || e.kind === only)

  return (
    <Card title="History">
      <div style={{ fontSize: 12, color: MUTED, marginBottom: 8 }}>Everything that has happened with this candidate, latest first.</div>
      {error ? <ErrorBox text={error} /> : !data ? <Empty text="Loading…" /> : (
        <>
          {kinds.length > 1 && (
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginBottom: 10 }}>
              {(["", ...kinds] as (TimelineKind | "")[]).map(k => (
                <button key={k || "all"} onClick={() => { setOnly(k); setShown(PAGE) }}
                  style={{ padding: "3px 10px", borderRadius: 20, fontSize: 11.5, fontWeight: 700, cursor: "pointer",
                    border: "1px solid var(--hf-border)", background: only === k ? "var(--hf-text-strong, #0f172a)" : "var(--hf-surface)", color: only === k ? "#fff" : INK }}>
                  {k ? TIMELINE_KIND_LABEL[k] : "All"}
                </button>
              ))}
            </div>
          )}
          {events.length === 0 ? <div style={{ fontSize: 12.5, color: MUTED }}>Nothing yet.</div> : (
            <div style={{ display: "flex", flexDirection: "column" }}>
              {events.slice(0, shown).map((e, i) => (
                <div key={i} style={{ display: "flex", gap: 10, padding: "7px 0", borderBottom: "1px solid var(--hf-border)" }}>
                  <span style={{ width: 9, height: 9, borderRadius: 9, background: DOT[e.kind], marginTop: 5, flexShrink: 0 }} title={TIMELINE_KIND_LABEL[e.kind]} />
                  <div style={{ minWidth: 0 }}>
                    <div style={{ fontSize: 13, fontWeight: 600, color: INK }}>{e.title}</div>
                    {e.detail && <div style={{ fontSize: 12, color: INK, marginTop: 1, whiteSpace: "pre-wrap" }}>{e.detail}</div>}
                    <div style={{ fontSize: 11.5, color: FAINT, marginTop: 1 }}>{fmtT(e.at)}</div>
                  </div>
                </div>
              ))}
            </div>
          )}
          {events.length > shown && (
            <button onClick={() => setShown(n => n + PAGE)} style={{ marginTop: 8, background: "none", border: "none", color: "var(--hf-link, #2563eb)", fontSize: 12.5, fontWeight: 700, cursor: "pointer", padding: 0 }}>
              Show more ({events.length - shown} older)
            </button>
          )}
          {data.total > data.events.length && <div style={{ fontSize: 11.5, color: FAINT, marginTop: 6 }}>Showing the latest {data.events.length} of {data.total} events.</div>}
        </>
      )}
    </Card>
  )
}
