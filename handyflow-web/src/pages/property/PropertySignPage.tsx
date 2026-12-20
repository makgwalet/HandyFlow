// The page a landlord or tenant opens from their emailed link to sign a lease: read it, get a code by SMS, draw a signature (PR-16).
import { useRef, useState } from "react"
import { useParams } from "react-router-dom"
import { useQuery, useMutation } from "@tanstack/react-query"
import { signLinkApi } from "../../api/propertySigning.api"
import { errorMessage } from "../../store/toast.store"

const card: React.CSSProperties = { background: "var(--hf-surface, #fff)", border: "1px solid var(--hf-border, #e2e8f0)", borderRadius: 10, padding: 18, marginBottom: 14 }
const btn: React.CSSProperties = { background: "var(--hf-primary, #0f766e)", color: "#fff", border: 0, borderRadius: 8, padding: "10px 18px", fontWeight: 700, cursor: "pointer" }
const field: React.CSSProperties = { width: "100%", padding: 10, border: "1px solid var(--hf-border, #cbd5e1)", borderRadius: 8, fontSize: 15, boxSizing: "border-box" }

function Pad({ onChange }: { onChange: (png: string | null) => void }) {
  const ref = useRef<HTMLCanvasElement>(null)
  const drawing = useRef(false)
  const pos = (e: React.PointerEvent<HTMLCanvasElement>) => { const r = e.currentTarget.getBoundingClientRect(); return { x: (e.clientX - r.left) * (e.currentTarget.width / r.width), y: (e.clientY - r.top) * (e.currentTarget.height / r.height) } }
  const start = (e: React.PointerEvent<HTMLCanvasElement>) => { const c = ref.current?.getContext("2d"); if (!c) return; drawing.current = true; e.currentTarget.setPointerCapture?.(e.pointerId); const p = pos(e); c.lineWidth = 3; c.lineCap = "round"; c.strokeStyle = "#000"; c.beginPath(); c.moveTo(p.x, p.y) }
  const move = (e: React.PointerEvent<HTMLCanvasElement>) => { if (!drawing.current) return; const c = ref.current?.getContext("2d"); if (!c) return; const p = pos(e); c.lineTo(p.x, p.y); c.stroke() }
  const end = () => { if (!drawing.current) return; drawing.current = false; onChange(ref.current?.toDataURL("image/png") ?? null) }
  const clear = () => { const cv = ref.current; cv?.getContext("2d")?.clearRect(0, 0, cv.width, cv.height); onChange(null) }
  return (
    <div>
      <canvas ref={ref} width={600} height={200} aria-label="Signature box" onPointerDown={start} onPointerMove={move} onPointerUp={end} onPointerLeave={end}
        style={{ width: "100%", maxWidth: 600, height: 160, border: "2px dashed var(--hf-border, #94a3b8)", borderRadius: 8, touchAction: "none", background: "#fff" }} />
      <div><button type="button" onClick={clear} style={{ ...btn, background: "transparent", color: "var(--hf-text, #0f172a)", border: "1px solid var(--hf-border, #cbd5e1)", marginTop: 6 }}>Clear</button></div>
    </div>
  )
}

export default function PropertySignPage() {
  const { token = "" } = useParams()
  const q = useQuery({ queryKey: ["property-sign", token], queryFn: () => signLinkApi.open(token), retry: false })
  const [otp, setOtp] = useState(""); const [name, setName] = useState(""); const [agreed, setAgreed] = useState(false)
  const [sig, setSig] = useState<string | null>(null); const [sentTo, setSentTo] = useState<string | null>(null); const [done, setDone] = useState<null | { allSigned: boolean }>(null)
  const [err, setErr] = useState<string | null>(null)
  const send = useMutation({ mutationFn: () => signLinkApi.otp(token), onSuccess: r => { setErr(null); setSentTo(r.phone || "your phone") }, onError: e => setErr(errorMessage(e, "The code was not sent.")) })
  const submit = useMutation({ mutationFn: () => signLinkApi.submit(token, { otp, signature: sig!, typedName: name || q.data?.signerName || "", agreed }), onSuccess: r => { setErr(null); setDone({ allSigned: r.allSigned }) }, onError: e => setErr(errorMessage(e, "Your signature was not saved.")) })
  const openPdf = async () => { try { const b = await signLinkApi.pdf(token); window.open(URL.createObjectURL(b), "_blank") } catch (e) { setErr(errorMessage(e, "The PDF could not be opened.")) } }

  if (q.isLoading) return <div style={{ padding: 40, textAlign: "center" }}>Loading…</div>
  if (q.isError || !q.data) return <div style={{ maxWidth: 520, margin: "60px auto", padding: 20 }}><div style={card}><h2 style={{ marginTop: 0 }}>This link does not work</h2><p>{errorMessage(q.error, "This signing link is not valid or has expired. Ask the sender for a new one.")}</p></div></div>
  const v = q.data
  if (done) return <div style={{ maxWidth: 520, margin: "60px auto", padding: 20 }}><div style={card}><h2 style={{ marginTop: 0 }}>Thank you, you have signed</h2><p>{done.allSigned ? "Everyone has signed. A signed copy has been emailed to you." : "The other party will be asked to sign next. You will get a signed copy by email when they have."}</p></div></div>
  const ready = agreed && otp.length === 6 && !!sig && !submit.isPending
  return (
    <div style={{ maxWidth: 720, margin: "30px auto", padding: "0 16px" }}>
      <div style={card}>
        <h1 style={{ margin: "0 0 4px", fontSize: 22 }}>{v.title}</h1>
        <div style={{ color: "var(--hf-text-muted, #64748b)", marginBottom: 10 }}>{v.unitLabel} · version {v.version} · you are signing as the {v.role === "LANDLORD" ? "landlord" : "tenant"}, {v.signerName}</div>
        {v.amendmentNote && <p><strong>What this amendment changes:</strong> {v.amendmentNote}</p>}
        <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 14 }}><tbody>{v.terms.map(t => <tr key={t.label}><td style={{ padding: "4px 8px 4px 0", color: "#64748b", width: "35%" }}>{t.label}</td><td style={{ padding: "4px 0" }}><strong>{t.value}</strong></td></tr>)}</tbody></table>
        <div style={{ margin: "12px 0", maxHeight: 280, overflow: "auto", whiteSpace: "pre-wrap", fontSize: 13, border: "1px solid var(--hf-border, #e2e8f0)", borderRadius: 8, padding: 10 }}>{v.clauses}</div>
        <button type="button" onClick={openPdf} style={{ ...btn, background: "transparent", color: "var(--hf-text, #0f172a)", border: "1px solid var(--hf-border, #cbd5e1)" }}>Open as PDF</button>
        <div style={{ fontSize: 11, color: "#94a3b8", marginTop: 8, wordBreak: "break-all" }}>Document fingerprint: {v.contentHash}</div>
      </div>
      <div style={card}>
        <h3 style={{ marginTop: 0 }}>1. Confirm it is you</h3>
        {!sentTo ? <button type="button" style={btn} disabled={send.isPending} onClick={() => send.mutate()}>Send me a code by SMS</button>
          : <><div style={{ fontSize: 13, marginBottom: 6 }}>A 6-digit code was sent to {sentTo}. <button type="button" onClick={() => send.mutate()} style={{ background: "none", border: 0, color: "var(--hf-primary, #0f766e)", cursor: "pointer", textDecoration: "underline" }}>Send again</button></div>
            <input aria-label="Code" inputMode="numeric" maxLength={6} value={otp} onChange={e => setOtp(e.target.value.replace(/\D/g, ""))} style={{ ...field, maxWidth: 200, letterSpacing: 6, fontSize: 20 }} /></>}
        <h3>2. Draw your signature</h3>
        <Pad onChange={setSig} />
        <h3>3. Your name</h3>
        <input aria-label="Your full name" value={name} placeholder={v.signerName} onChange={e => setName(e.target.value)} style={field} />
        <label style={{ display: "flex", gap: 8, margin: "14px 0", fontSize: 14 }}><input type="checkbox" checked={agreed} onChange={e => setAgreed(e.target.checked)} /> I have read this lease and I agree to it. I understand my drawn signature and code are my electronic signature.</label>
        {err && <div role="alert" style={{ color: "#b91c1c", marginBottom: 10 }}>{err}</div>}
        <button type="button" style={{ ...btn, opacity: ready ? 1 : 0.5 }} disabled={!ready} onClick={() => submit.mutate()}>Sign the lease</button>
      </div>
    </div>
  )
}
