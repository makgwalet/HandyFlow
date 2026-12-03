// src/pages/recruitment-agency-portal/InterviewReplyPage.tsx
// The page behind the link in an interview email or text. No login: the secret in the link is the credential. Opening it changes
// nothing; only the two buttons answer. The candidate can change their answer until the interview starts.
import { useEffect, useState } from "react"
import { useParams } from "react-router-dom"
import { recruitmentAgencyApi } from "../../api/recruitmentAgency.api"
import type { PublicInterview } from "../../types/recruitmentAgency.types"
import { color, radius, space } from "../accountant-portal/portal-theme"

const btn = (primary: boolean): React.CSSProperties => ({
  padding: `${space(3)} ${space(5)}`, borderRadius: radius.md, fontWeight: 700, fontSize: 14, cursor: "pointer",
  background: primary ? color.navy : "none", color: primary ? "#fff" : color.ink, border: primary ? "none" : `1px solid ${color.border}`,
})

export default function InterviewReplyPage() {
  const { token } = useParams<{ token: string }>()
  const [data, setData] = useState<PublicInterview | null>(null)
  const [invalid, setInvalid] = useState(false)
  const [error, setError] = useState("")
  const [busy, setBusy] = useState(false)
  const [declining, setDeclining] = useState(false)
  const [note, setNote] = useState("")
  const [thanks, setThanks] = useState<"CONFIRMED" | "DECLINED" | null>(null)

  useEffect(() => {
    if (!token) { setInvalid(true); return }
    recruitmentAgencyApi.getInterviewReply(token).then(setData).catch(() => setInvalid(true))
  }, [token])

  const answer = async (a: "CONFIRMED" | "DECLINED") => {
    if (!token) return
    setBusy(true); setError("")
    try {
      const d = await recruitmentAgencyApi.answerInterviewReply(token, a, a === "DECLINED" ? note : undefined)
      setData(d); setThanks(a); setDeclining(false)
    } catch (e: any) {
      setError(e?.response?.data?.message ?? "We could not save your answer. Please try again, or contact the recruiter.")
    } finally { setBusy(false) }
  }

  const contact = data ? [data.agencyEmail, data.agencyPhone].filter(Boolean).join(" · ") : ""

  return (
    <div style={{ minHeight: "100vh", background: color.borderLight, display: "flex", justifyContent: "center", padding: `${space(10)} ${space(4)}` }}>
      <div style={{ width: "100%", maxWidth: 480, background: color.surface, border: `1px solid ${color.border}`, borderRadius: radius.lg, padding: space(7), alignSelf: "flex-start" }}>
        {invalid ? (
          <>
            <h1 style={{ fontSize: 20, fontWeight: 800, color: color.ink, marginTop: 0 }}>This link is not valid any more</h1>
            <p style={{ fontSize: 14, color: color.muted }}>The interview may have been cancelled or the link may be incomplete. Please contact your recruiter.</p>
          </>
        ) : !data ? (
          <div style={{ color: color.faint, fontSize: 14 }}>Loading…</div>
        ) : (
          <>
            <div style={{ fontSize: 12, color: color.faint, marginBottom: space(1) }}>{data.agencyName ?? "Your recruiter"}</div>
            <h1 style={{ fontSize: 20, fontWeight: 800, color: color.ink, marginTop: 0 }}>Hi {data.candidateFirstName}, can you make your interview?</h1>
            <div style={{ fontSize: 14, color: color.ink, lineHeight: 1.7, margin: `${space(4)} 0` }}>
              {data.roleTitle && <div><b>Role:</b> {data.roleTitle}</div>}
              <div><b>When:</b> {data.when} (South African time)</div>
              <div><b>How long:</b> {data.durationMinutes} minutes</div>
              {data.how && <div><b>How:</b> {data.how}</div>}
              {data.interviewer && <div><b>Speaking with:</b> {data.interviewer}</div>}
            </div>

            {thanks && (
              <div style={{ background: thanks === "CONFIRMED" ? "#ecfdf3" : "#fffaeb", border: `1px solid ${color.border}`, borderRadius: radius.md, padding: space(3), fontSize: 14, marginBottom: space(4) }}>
                {thanks === "CONFIRMED" ? "Thank you, we have noted that you will be there." : "Thank you for letting us know. Your recruiter will be in touch about another time."}
              </div>
            )}

            {!data.canAnswer ? (
              <p style={{ fontSize: 14, color: color.muted }}>
                {data.status === "CANCELLED" ? "This interview has been cancelled." : "This interview is no longer open for a reply."}
                {contact && <> If you have questions, contact {contact}.</>}
              </p>
            ) : declining ? (
              <div>
                <textarea value={note} onChange={e => setNote(e.target.value)} maxLength={300} rows={3} placeholder="Optional: tell us why, or when suits you better"
                  style={{ width: "100%", boxSizing: "border-box", padding: space(2), border: `1px solid ${color.border}`, borderRadius: radius.md, fontSize: 14 }} />
                <div style={{ display: "flex", gap: space(2), marginTop: space(3) }}>
                  <button disabled={busy} onClick={() => answer("DECLINED")} style={btn(true)}>Send</button>
                  <button disabled={busy} onClick={() => setDeclining(false)} style={btn(false)}>Back</button>
                </div>
              </div>
            ) : (
              <div style={{ display: "flex", gap: space(2), flexWrap: "wrap" }}>
                {data.response !== "CONFIRMED" && <button disabled={busy} onClick={() => answer("CONFIRMED")} style={btn(true)}>Yes, I will be there</button>}
                {data.response !== "DECLINED" && <button disabled={busy} onClick={() => setDeclining(true)} style={btn(false)}>I cannot make it</button>}
              </div>
            )}

            {data.response && !thanks && <p style={{ fontSize: 13, color: color.muted, marginTop: space(3) }}>You said: {data.response === "CONFIRMED" ? "you will be there" : "you cannot make it"}. You can change this until the interview starts.</p>}
            {error && <p style={{ fontSize: 13, color: color.redText }}>{error}</p>}
            {contact && data.canAnswer && <p style={{ fontSize: 12, color: color.faint, marginTop: space(5) }}>Questions? {contact}</p>}
          </>
        )}
      </div>
    </div>
  )
}
