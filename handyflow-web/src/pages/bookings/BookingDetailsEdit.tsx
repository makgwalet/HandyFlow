// src/pages/bookings/BookingDetailsEdit.tsx
// "Edit details" in the booking drawer: fix the client's name, contact and notes while the booking is not finished.
import { useState } from "react"
import { useMutation } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { useBookingsAccess } from "./access"
import { canEditDetails, changed, checkDetails, toForm } from "./details.logic"

interface Props {
  booking: { id: string; status: string; clientName?: string; clientEmail?: string; clientPhone?: string; notes?: string }
  onSaved: () => void
}

const field = { width: "100%", padding: "8px 10px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, boxSizing: "border-box", background: "var(--hf-surface)", color: "var(--hf-text)" } as const

export default function BookingDetailsEdit({ booking, onSaved }: Props) {
  const { canBook } = useBookingsAccess()
  const original = toForm(booking)
  const [form, setForm] = useState(original)
  const [open, setOpen] = useState(false)
  const [err, setErr] = useState("")

  const save = useMutation({
    mutationFn: async () => apiClient.put(`/api/v1/bookings/${booking.id}/details`, form),
    onSuccess: () => { setOpen(false); setErr(""); onSaved() },
    onError: (e: any) => setErr(e?.response?.data?.message ?? "Could not save. Please try again."),
  })

  if (!canBook || !canEditDetails(booking.status)) return null

  if (!open) {
    return <button type="button" onClick={() => { setForm(original); setErr(""); setOpen(true) }}
      style={{ marginTop: 12, padding: "6px 12px", borderRadius: 8, fontSize: 12, cursor: "pointer", border: "1px solid var(--hf-border)", background: "var(--hf-surface-muted)", color: "var(--hf-text-secondary)" }}>Edit details</button>
  }

  const problem = checkDetails(form)
  const set = (k: keyof typeof form) => (e: { target: { value: string } }) => { setForm({ ...form, [k]: e.target.value }); setErr("") }
  return (
    <div style={{ marginTop: 12, padding: 12, border: "1px solid var(--hf-border)", borderRadius: 10, display: "grid", gap: 8 }}>
      <label style={{ fontSize: 12 }}>Name<input value={form.clientName} onChange={set("clientName")} maxLength={200} style={field} /></label>
      <label style={{ fontSize: 12 }}>Email<input value={form.clientEmail} onChange={set("clientEmail")} maxLength={200} style={field} /></label>
      <label style={{ fontSize: 12 }}>Phone<input value={form.clientPhone} onChange={set("clientPhone")} maxLength={30} style={field} /></label>
      <label style={{ fontSize: 12 }}>Notes<textarea value={form.notes} onChange={set("notes")} maxLength={2000} rows={3} style={field} /></label>
      {(problem || err) && <div role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>{err || problem}</div>}
      <div style={{ display: "flex", gap: 8, justifyContent: "flex-end" }}>
        <button type="button" onClick={() => setOpen(false)} style={{ padding: "6px 12px", borderRadius: 8, fontSize: 12, cursor: "pointer", border: "1px solid var(--hf-border)", background: "transparent", color: "var(--hf-text-secondary)" }}>Cancel</button>
        <button type="button" disabled={!!problem || !changed(original, form) || save.isPending} onClick={() => save.mutate()}
          style={{ padding: "6px 12px", borderRadius: 8, fontSize: 12, cursor: "pointer", border: "none", background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", opacity: problem || !changed(original, form) ? 0.5 : 1 }}>{save.isPending ? "Saving…" : "Save"}</button>
      </div>
    </div>
  )
}
