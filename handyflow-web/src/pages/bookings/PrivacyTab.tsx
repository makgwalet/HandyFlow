// src/pages/bookings/PrivacyTab.tsx
//
// POPIA tools: download everything held about one customer, remove their personal details from finished appointments, set how long details
// are kept, and see who did what. Administrators only: the server checks, and this screen says so for everyone else.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { useBookingsAccess } from "./access"
import { actionText, exportFileName, lookupError, removeMessage, retentionValue } from "./privacy.logic"
import { localIso } from "../bookings-public/publicBooking.logic"

const field = { width: "100%", padding: "9px 12px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 14, boxSizing: "border-box", background: "var(--hf-surface)", color: "var(--hf-text)" } as const
const btn = (danger = false) => ({ padding: "9px 16px", borderRadius: 8, border: danger ? "none" : "1px solid var(--hf-border)", background: danger ? "var(--hf-danger-text)" : "var(--hf-surface)", color: danger ? "#fff" : "var(--hf-text)", fontSize: 14, cursor: "pointer" }) as const
const card = { border: "1px solid var(--hf-border)", borderRadius: 12, padding: 18 } as const

export default function PrivacyTab() {
  const { canAdmin } = useBookingsAccess()
  const qc = useQueryClient()
  const [email, setEmail] = useState(""); const [phone, setPhone] = useState("")
  const [confirming, setConfirming] = useState(false)
  const [msg, setMsg] = useState(""); const [err, setErr] = useState("")
  const [months, setMonths] = useState<string | null>(null)
  const [retMsg, setRetMsg] = useState("")

  const retention = useQuery<{ months: number | null }>({
    queryKey: ["bookings-privacy-retention"], enabled: canAdmin,
    queryFn: async () => { const r = await apiClient.get("/api/v1/bookings/privacy/retention"); return r.data?.data ?? r.data },
  })
  const log = useQuery<{ userName: string; action: string; subject: string; affected: number; at: string }[]>({
    queryKey: ["bookings-privacy-log"], enabled: canAdmin,
    queryFn: async () => { const r = await apiClient.get("/api/v1/bookings/privacy/log"); return r.data?.data ?? r.data ?? [] },
  })

  const problem = lookupError(email, phone)
  const body = { email: email.trim() || null, phone: phone.trim() || null }
  const serverText = (e: any, fallback: string) => e?.response?.data?.message ?? fallback

  const exportMut = useMutation({
    mutationFn: async () => (await apiClient.post("/api/v1/bookings/privacy/export", body)).data?.data,
    onSuccess: (d: any) => {
      setErr(""); setMsg(d.count === 0 ? "Nothing is held about that customer in Bookings." : `Downloaded ${d.count} booking${d.count === 1 ? "" : "s"}.`)
      if (d.count > 0) {
        const url = URL.createObjectURL(new Blob([JSON.stringify(d.bookings, null, 2)], { type: "application/json" }))
        const a = document.createElement("a"); a.href = url; a.download = exportFileName(localIso(new Date()))
        document.body.appendChild(a); a.click(); document.body.removeChild(a); URL.revokeObjectURL(url)
      }
      qc.invalidateQueries({ queryKey: ["bookings-privacy-log"] })
    },
    onError: (e) => { setMsg(""); setErr(serverText(e, "Could not get their data. Please try again.")) },
  })
  const removeMut = useMutation({
    mutationFn: async () => (await apiClient.post("/api/v1/bookings/privacy/remove", body)).data?.data,
    onSuccess: (d: any) => { setErr(""); setConfirming(false); setMsg(removeMessage(d.removed, d.kept)); qc.invalidateQueries({ queryKey: ["bookings-privacy-log"] }) },
    onError: (e) => { setMsg(""); setConfirming(false); setErr(serverText(e, "Could not remove their details. Please try again.")) },
  })
  const retMut = useMutation({
    mutationFn: async (v: number | null) => (await apiClient.put("/api/v1/bookings/privacy/retention", { months: v })).data?.data,
    onSuccess: () => { setRetMsg("Saved."); setMonths(null); qc.invalidateQueries({ queryKey: ["bookings-privacy-retention"] }) },
    onError: (e) => setRetMsg(serverText(e, "Could not save. Please try again.")),
  })

  if (!canAdmin) return <div style={{ color: "var(--hf-text-faint)", fontSize: 14 }}>Only an administrator can use the privacy tools.</div>

  const shown = months ?? (retention.data?.months == null ? "" : String(retention.data.months))
  const saveRetention = () => {
    const r = retentionValue(shown)
    if ("error" in r) { setRetMsg(r.error); return }
    setRetMsg(""); retMut.mutate(r.value)
  }

  return (
    <div style={{ maxWidth: 720, display: "grid", gap: 18 }}>
      <div>
        <h2 style={{ margin: 0, fontSize: 18, color: "var(--hf-text)" }}>Privacy (POPIA)</h2>
        <p style={{ margin: "4px 0 0", color: "var(--hf-text-faint)", fontSize: 13 }}>When a customer asks what you hold about them, or asks you to remove it. Customers are found by email, phone, or both. Everything you do here is logged.</p>
      </div>

      <div style={card}>
        <h3 style={{ margin: "0 0 10px", fontSize: 15, color: "var(--hf-text)" }}>One customer's details</h3>
        <div style={{ display: "grid", gap: 8, gridTemplateColumns: "1fr 1fr" }}>
          <input style={field} placeholder="Email" value={email} onChange={e => { setEmail(e.target.value); setMsg(""); setErr(""); setConfirming(false) }} />
          <input style={field} placeholder="Phone" value={phone} onChange={e => { setPhone(e.target.value); setMsg(""); setErr(""); setConfirming(false) }} />
        </div>
        <div style={{ display: "flex", gap: 8, marginTop: 12, flexWrap: "wrap" }}>
          <button type="button" style={btn()} disabled={!!problem || exportMut.isPending} onClick={() => exportMut.mutate()}>{exportMut.isPending ? "Working…" : "Download their data"}</button>
          {!confirming && <button type="button" style={btn()} disabled={!!problem} onClick={() => setConfirming(true)}>Remove their details…</button>}
        </div>
        {confirming && (
          <div style={{ marginTop: 12, padding: 12, background: "var(--hf-danger-soft)", borderRadius: 8, fontSize: 13, color: "var(--hf-text)" }}>
            This clears the name, email, phone and notes from every <b>finished</b> appointment of this customer. The bookings stay in your diary and figures, without the person. It cannot be undone. Download their data first if they asked for a copy.
            <div style={{ display: "flex", gap: 8, marginTop: 10 }}>
              <button type="button" style={btn(true)} disabled={removeMut.isPending} onClick={() => removeMut.mutate()}>{removeMut.isPending ? "Removing…" : "Yes, remove their details"}</button>
              <button type="button" style={btn()} onClick={() => setConfirming(false)}>Keep them</button>
            </div>
          </div>
        )}
        {msg && <div role="status" style={{ marginTop: 10, fontSize: 13, color: "var(--hf-text-secondary)" }}>{msg}</div>}
        {err && <div role="alert" style={{ marginTop: 10, fontSize: 13, color: "var(--hf-danger-text)" }}>{err}</div>}
      </div>

      <div style={card}>
        <h3 style={{ margin: "0 0 6px", fontSize: 15, color: "var(--hf-text)" }}>How long details are kept</h3>
        <p style={{ margin: "0 0 10px", fontSize: 13, color: "var(--hf-text-faint)" }}>Each night, details of finished appointments older than this are removed. Leave empty to keep them until you remove them yourself.</p>
        <div style={{ display: "flex", gap: 8, alignItems: "center" }}>
          <input type="number" min={6} max={120} style={{ ...field, width: 120 }} placeholder="months" value={shown} onChange={e => { setMonths(e.target.value); setRetMsg("") }} />
          <span style={{ fontSize: 13, color: "var(--hf-text-secondary)" }}>months after the appointment</span>
          <button type="button" style={btn()} disabled={retMut.isPending} onClick={saveRetention}>Save</button>
          {retMsg && <span role="status" style={{ fontSize: 13, color: "var(--hf-text-secondary)" }}>{retMsg}</span>}
        </div>
      </div>

      <div style={card}>
        <h3 style={{ margin: "0 0 10px", fontSize: 15, color: "var(--hf-text)" }}>Who did what</h3>
        {(log.data ?? []).length === 0
          ? <div style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Nothing yet.</div>
          : <table style={{ width: "100%", fontSize: 13, borderCollapse: "collapse" }}>
              <tbody>
                {(log.data ?? []).map((l, i) => (
                  <tr key={i} style={{ borderTop: "1px solid var(--hf-border)" }}>
                    <td style={{ padding: "6px 8px 6px 0", color: "var(--hf-text-faint)", whiteSpace: "nowrap" }}>{new Date(l.at).toLocaleString()}</td>
                    <td style={{ padding: "6px 8px", color: "var(--hf-text)" }}>{l.userName ?? "—"}</td>
                    <td style={{ padding: "6px 8px", color: "var(--hf-text)" }}>{actionText(l.action)}</td>
                    <td style={{ padding: "6px 8px", color: "var(--hf-text-secondary)" }}>{l.subject}</td>
                    <td style={{ padding: "6px 0 6px 8px", color: "var(--hf-text-secondary)", textAlign: "right" }}>{l.affected}</td>
                  </tr>
                ))}
              </tbody>
            </table>}
      </div>
    </div>
  )
}
