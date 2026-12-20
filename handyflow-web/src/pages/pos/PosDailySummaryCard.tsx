// The nightly takings email (POS-5): on or off, and the one address it goes to. Administrators change it; managers can read it.

import { useEffect, useState } from "react"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"

export default function PosDailySummaryCard() {
  const canEdit = usePermission("POS_ADMIN")
  const [on, setOn] = useState(false)
  const [email, setEmail] = useState("")
  const [loaded, setLoaded] = useState(false)
  const [msg, setMsg] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    let live = true
    apiClient.get("/api/v1/pos/settings/daily-summary")
      .then((r) => { if (!live) return; const d = r.data?.data ?? r.data; setOn(!!d?.on); setEmail(d?.email ?? ""); setLoaded(true) })
      .catch(() => { if (live) setLoaded(false) })
    return () => { live = false }
  }, [])

  const save = async () => {
    setError(null); setMsg(null)
    try {
      await apiClient.put("/api/v1/pos/settings/daily-summary", { on, email: email.trim() || null })
      setMsg("Saved")
    } catch (e) {
      setError((e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || "Could not save.")
    }
  }

  if (!loaded) return null
  return (
    <div style={{ marginTop: 16, padding: 10, border: "1px solid var(--hf-border, #ccc)", borderRadius: 6, fontSize: 12 }}>
      <div style={{ fontSize: 11, fontWeight: 700, marginBottom: 4 }}>Daily takings email</div>
      <label style={{ display: "block", marginBottom: 6 }}>
        <input type="checkbox" checked={on} disabled={!canEdit} onChange={(e) => setOn(e.target.checked)} /> Email me each evening (about 21:30) with the day's takings
      </label>
      <input aria-label="Daily summary address" type="email" placeholder="Owner's email address" value={email} disabled={!canEdit}
        onChange={(e) => setEmail(e.target.value)} style={{ width: "100%" }} maxLength={254} />
      {canEdit && <div style={{ marginTop: 6 }}><button type="button" onClick={save}>Save</button></div>}
      {msg && <div role="status" style={{ marginTop: 4, color: "#2e7d32" }}>{msg}</div>}
      {error && <div role="alert" style={{ marginTop: 4, color: "#b00020" }}>{error}</div>}
    </div>
  )
}
