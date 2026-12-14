// src/pages/bookings/OnlineBookingTab.tsx
//
// The owner's settings for the public booking page: on or off, whether new online bookings wait for approval, how late a customer may cancel,
// and the intro and policy text. Everyone with Bookings access can see it; changing it needs the admin permission.
import { useEffect, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { useBookingsAccess } from "./access"

interface Settings { enabled: boolean; requireApproval: boolean; cancelCutoffHours: number; introText?: string | null; policyText?: string | null; slug?: string | null; pageUrl?: string | null }

const label = { fontSize: 13, fontWeight: 600, color: "var(--hf-text)", display: "block", marginBottom: 4 } as const
const field = { width: "100%", padding: "9px 12px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 14, boxSizing: "border-box", background: "var(--hf-surface)", color: "var(--hf-text)" } as const

export default function OnlineBookingTab() {
  const { canAdmin } = useBookingsAccess()
  const qc = useQueryClient()
  const { data, isLoading, isError } = useQuery<Settings>({
    queryKey: ["bookings-online-settings"],
    queryFn: async () => { const r = await apiClient.get("/api/v1/bookings/online-settings"); return r.data?.data ?? r.data },
  })
  const [form, setForm] = useState<Settings | null>(null)
  const [msg, setMsg] = useState("")
  useEffect(() => { if (data) setForm(data) }, [data])

  const save = useMutation({
    mutationFn: async (f: Settings) => (await apiClient.put("/api/v1/bookings/online-settings", {
      enabled: f.enabled, requireApproval: f.requireApproval, cancelCutoffHours: Math.max(0, Math.min(720, Number(f.cancelCutoffHours) || 0)),
      introText: f.introText || null, policyText: f.policyText || null,
    })).data,
    onSuccess: () => { setMsg("Saved."); qc.invalidateQueries({ queryKey: ["bookings-online-settings"] }) },
    onError: () => setMsg("Could not save. Please try again."),
  })

  if (isLoading) return <div style={{ color: "var(--hf-text-faint)" }}>Loading…</div>
  if (isError || !form) return <div style={{ color: "var(--hf-danger-text)" }}>Could not load the online booking settings.</div>
  const set = (p: Partial<Settings>) => { setMsg(""); setForm({ ...form, ...p }) }

  return (
    <div style={{ maxWidth: 640, display: "grid", gap: 16 }}>
      <div>
        <h2 style={{ margin: 0, fontSize: 18, color: "var(--hf-text)" }}>Online booking</h2>
        <p style={{ margin: "4px 0 0", color: "var(--hf-text-faint)", fontSize: 13 }}>Let customers book themselves on a page with your name on it. They use your services, hours and people exactly as set up here.</p>
      </div>

      <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 14, color: "var(--hf-text)" }}>
        <input type="checkbox" checked={form.enabled} disabled={!canAdmin} onChange={e => set({ enabled: e.target.checked })} />
        Take bookings online
      </label>

      {form.pageUrl && (
        <div style={{ fontSize: 13, color: "var(--hf-text-secondary)" }}>
          Your page: <a href={form.pageUrl} target="_blank" rel="noreferrer">{form.pageUrl}</a>
          {!form.enabled && " (switched off: customers see “not available” until you turn it on and save)"}
        </div>
      )}

      <label style={{ display: "flex", gap: 8, alignItems: "flex-start", fontSize: 14, color: "var(--hf-text)" }}>
        <input type="checkbox" checked={form.requireApproval} disabled={!canAdmin} onChange={e => set({ requireApproval: e.target.checked })} style={{ marginTop: 3 }} />
        <span>I confirm each online booking myself<br /><span style={{ color: "var(--hf-text-faint)", fontSize: 12 }}>Untick to confirm bookings automatically. The time is held for the customer either way.</span></span>
      </label>

      <div>
        <label style={label}>Customers can cancel online up to this many hours before (0 = until it starts)</label>
        <input type="number" min={0} max={720} style={{ ...field, width: 140 }} disabled={!canAdmin} value={form.cancelCutoffHours} onChange={e => set({ cancelCutoffHours: Number(e.target.value) })} />
      </div>
      <div>
        <label style={label}>Welcome line (optional)</label>
        <textarea style={{ ...field, minHeight: 60 }} maxLength={500} disabled={!canAdmin} value={form.introText ?? ""} onChange={e => set({ introText: e.target.value })} />
      </div>
      <div>
        <label style={label}>Booking policy shown before they book (optional)</label>
        <textarea style={{ ...field, minHeight: 80 }} maxLength={1000} disabled={!canAdmin} placeholder="For example: late arrivals of more than 15 minutes may be moved." value={form.policyText ?? ""} onChange={e => set({ policyText: e.target.value })} />
      </div>

      {canAdmin
        ? <div style={{ display: "flex", gap: 12, alignItems: "center" }}>
            <button type="button" disabled={save.isPending} onClick={() => save.mutate(form)} style={{ padding: "9px 18px", borderRadius: 8, border: "none", background: "var(--hf-brand, #0F5E9C)", color: "#fff", fontSize: 14, fontWeight: 600, cursor: "pointer" }}>{save.isPending ? "Saving…" : "Save"}</button>
            {msg && <span role="status" style={{ fontSize: 13, color: "var(--hf-text-secondary)" }}>{msg}</span>}
          </div>
        : <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>Only an administrator can change these settings.</div>}
    </div>
  )
}
