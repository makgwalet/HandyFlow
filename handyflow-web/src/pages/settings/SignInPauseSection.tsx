// "Sign-in protection": the company's own number of wrong passwords before a short pause, and the minutes to wait. Always on; the numbers must stay inside the platform limits.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { PAUSE_URL, eventLine, numbersProblem, reasonProblem, summaryLine, type PauseView } from "./signInPause.logic"

const unwrap = <T,>(r: any): T => r.data?.data ?? r.data
const field: React.CSSProperties = { padding: "7px 9px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "7px 14px", borderRadius: 8, fontSize: 13, fontWeight: 600, cursor: "pointer", border: "1px solid var(--hf-border)", background: "var(--hf-surface)" }
const errText = (e: any, fallback: string) => (typeof e?.response?.data?.message === "string" && e.response.data.message) || fallback

export default function SignInPauseSection() {
  const qc = useQueryClient()
  const q = useQuery<PauseView | undefined>({ queryKey: ["signin-pause"], retry: false, queryFn: async () => unwrap<PauseView>(await apiClient.get(PAUSE_URL)) })
  const [attempts, setAttempts] = useState<string | null>(null), [minutes, setMinutes] = useState<string | null>(null), [why, setWhy] = useState("")
  const [error, setError] = useState(""), [saved, setSaved] = useState("")
  const done = (m: string) => { setError(""); setSaved(m); setWhy(""); setAttempts(null); setMinutes(null); qc.invalidateQueries({ queryKey: ["signin-pause"] }) }
  const save = useMutation({
    mutationFn: async (v: { a: number; m: number }) => apiClient.put(PAUSE_URL, { attempts: v.a, minutes: v.m, reason: why }),
    onSuccess: () => done("Saved."), onError: e => { setSaved(""); setError(errText(e, "The numbers could not be saved.")) },
  })
  const reset = useMutation({
    mutationFn: async () => apiClient.post(`${PAUSE_URL}/use-server-setting`, { reason: why }),
    onSuccess: () => done("Back to the server's setting."), onError: e => { setSaved(""); setError(errText(e, "It could not be changed.")) },
  })
  const v = q.data
  if (q.isError || !v || !Array.isArray(v.history)) return null // no right to see it, or not loaded: show nothing
  const a = attempts ?? String(v.own?.attempts ?? v.effectiveAttempts), m = minutes ?? String(v.own?.minutes ?? v.effectiveMinutes)
  const problem = numbersProblem(a, m, why)
  return (
    <section aria-label="Sign-in protection">
      <div style={{ fontSize: 13, marginBottom: 6 }}>{summaryLine(v)}</div>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginBottom: 8 }}>After that many wrong passwords in a row, signing in waits for the minutes below, whatever password is then tried. The wait ends by itself. 0 switches it off for this company.</div>
      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "flex-end" }}>
        <div><label htmlFor="sp-a" style={{ display: "block", fontSize: 12 }}>Wrong passwords allowed</label><input id="sp-a" inputMode="numeric" value={a} style={{ ...field, width: 90 }} onChange={e => setAttempts(e.target.value)} /></div>
        <div><label htmlFor="sp-m" style={{ display: "block", fontSize: 12 }}>Minutes to wait</label><input id="sp-m" inputMode="numeric" value={m} style={{ ...field, width: 90 }} onChange={e => setMinutes(e.target.value)} /></div>
        <div><label htmlFor="sp-w" style={{ display: "block", fontSize: 12 }}>Reason</label><input id="sp-w" value={why} style={{ ...field, width: 220 }} onChange={e => setWhy(e.target.value)} /></div>
        <button type="button" style={btn} disabled={!!problem || save.isPending} onClick={() => save.mutate({ a: Number(a), m: Number(m) })}>Save for this company</button>
        {v.own && <button type="button" style={btn} disabled={!!reasonProblem(why) || reset.isPending} onClick={() => reset.mutate()}>Use the server's setting</button>}
      </div>
      {(attempts !== null || minutes !== null || why !== "") && problem && <div style={{ fontSize: 12, color: "var(--hf-danger-text)", marginTop: 6 }}>{problem}</div>}
      {error && <div role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)", marginTop: 6 }}>{error}</div>}
      {saved && <div role="status" style={{ fontSize: 12, color: "var(--hf-success-text-strong)", marginTop: 6 }}>{saved}</div>}
      {v.history.length > 0 && <ul aria-label="Recent changes" style={{ margin: "8px 0 0", paddingLeft: 18, fontSize: 12, color: "var(--hf-text-secondary)" }}>{v.history.map((e, i) => <li key={i}>{eventLine(e)}</li>)}</ul>}
    </section>)
}
