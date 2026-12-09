// The practice's own details: name, registration number and how clients reach it.
import { useEffect, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { errorOf, unwrap } from "./bookkeeping.logic"
import { dueDayOf } from "./deadline.logic"
import { reminderDaysOf, remindersSummary } from "./reminders.logic"
import { btn, danger, field, muted, primary } from "./ui"
import PlanPanel from "./PlanPanel"

interface Profile { id: string; practiceName: string; registrationNumber: string | null; contactEmail: string | null; contactPhone: string | null; notes: string | null }
const EMPTY = { practiceName: "", registrationNumber: "", contactEmail: "", contactPhone: "", notes: "" }
const looksLikeEmail = (s: string) => !s.trim() || /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(s.trim())

export default function ProfileTab() {
  const qc = useQueryClient()
  const canEdit = usePermissions(["BOOKKEEPING_MANAGE", "BOOKKEEPING_ADMIN"])
  const [form, setForm] = useState(EMPTY), [error, setError] = useState<string | null>(null), [saved, setSaved] = useState(false)
  // A practice that has not saved a profile yet gets a 404; that means "empty form", not an error.
  const { data, isLoading } = useQuery<Profile | null>({
    queryKey: ["bk-profile"], retry: false,
    queryFn: async () => { try { return unwrap(await apiClient.get("/api/v1/bookkeeping/profile")) as Profile } catch (e: any) { if (e?.response?.status === 404) return null; throw e } },
  })
  useEffect(() => { if (data) setForm({ practiceName: data.practiceName, registrationNumber: data.registrationNumber ?? "", contactEmail: data.contactEmail ?? "", contactPhone: data.contactPhone ?? "", notes: data.notes ?? "" }) }, [data])
  const set = (k: keyof typeof EMPTY) => (e: { target: { value: string } }) => { setSaved(false); setForm(f => ({ ...f, [k]: e.target.value })) }
  const save = useMutation({
    mutationFn: () => apiClient.put("/api/v1/bookkeeping/profile", Object.fromEntries(Object.entries(form).map(([k, v]) => [k, v.trim() || null]))),
    onSuccess: () => { setError(null); setSaved(true); qc.invalidateQueries({ queryKey: ["bk-profile"] }) },
    onError: e => { setSaved(false); setError(errorOf(e)) },
  })
  const canAdmin = usePermissions(["BOOKKEEPING_ADMIN"])
  type Settings = { journalSeparation: string; closeDueDay?: number; clientReminders?: string; reminderAfterDays?: number; reconciliationReview?: string }
  const { data: settings } = useQuery<Settings>({ queryKey: ["bk-settings"], queryFn: async () => unwrap(await apiClient.get("/api/v1/bookkeeping/settings")) as Settings })
  const separationOn = settings?.journalSeparation === "ON"
  const [dueDay, setDueDay] = useState("")
  useEffect(() => { if (settings?.closeDueDay != null) setDueDay(String(settings.closeDueDay)) }, [settings?.closeDueDay])
  const day = dueDayOf(dueDay)
  const saveDay = useMutation({
    mutationFn: () => apiClient.put("/api/v1/bookkeeping/settings", { closeDueDay: day }),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ["bk-settings"] }); qc.invalidateQueries({ queryKey: ["bk-work-queue"] }) }, onError: e => setError(errorOf(e)),
  })
  const toggle = useMutation({
    mutationFn: () => apiClient.put("/api/v1/bookkeeping/settings", { journalSeparation: separationOn ? "OFF" : "ON" }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["bk-settings"] }), onError: e => setError(errorOf(e)),
  })
  const reviewOn = settings?.reconciliationReview === "ON"
  const toggleReview = useMutation({
    mutationFn: () => apiClient.put("/api/v1/bookkeeping/settings", { reconciliationReview: reviewOn ? "OFF" : "ON" }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["bk-settings"] }), onError: e => setError(errorOf(e)),
  })
  const remindersOn = settings?.clientReminders === "ON"
  const [remDays, setRemDays] = useState("")
  useEffect(() => { if (settings?.reminderAfterDays != null) setRemDays(String(settings.reminderAfterDays)) }, [settings?.reminderAfterDays])
  const remDaysValue = reminderDaysOf(remDays)
  const saveReminders = useMutation({
    mutationFn: (body: { clientReminders?: string; reminderAfterDays?: number }) => apiClient.put("/api/v1/bookkeeping/settings", body),
    onSuccess: () => { setError(null); qc.invalidateQueries({ queryKey: ["bk-settings"] }) }, onError: e => setError(errorOf(e)),
  })
  const valid = form.practiceName.trim().length > 0 && looksLikeEmail(form.contactEmail)
  const row = (label: string, key: keyof typeof EMPTY, props: object = {}) => (
    <label style={{ display: "block", marginBottom: 12 }}>
      <span style={{ display: "block", fontSize: 12, fontWeight: 600, marginBottom: 4 }}>{label}</span>
      <input value={form[key]} onChange={set(key)} disabled={!canEdit} style={{ ...field, width: "100%", boxSizing: "border-box" }} {...props} />
    </label>
  )
  return (
    <div style={{ maxWidth: 560 }}>
      <h3 style={{ marginTop: 0 }}>Practice details</h3>
      {isLoading ? <p style={muted}>Loading…</p> : (
        <>
          {!data && <p style={muted}>No details saved yet.{canEdit ? " Fill these in so your clients know who the work is done by." : ""}</p>}
          {row("Practice name", "practiceName", { maxLength: 255, "aria-required": true })}
          {row("Registration number", "registrationNumber")}
          {row("Contact email", "contactEmail", { type: "email" })}
          {row("Contact phone", "contactPhone")}
          <label style={{ display: "block", marginBottom: 12 }}>
            <span style={{ display: "block", fontSize: 12, fontWeight: 600, marginBottom: 4 }}>Notes</span>
            <textarea rows={4} value={form.notes} onChange={set("notes")} disabled={!canEdit} style={{ ...field, width: "100%", boxSizing: "border-box", resize: "vertical" }} />
          </label>
          {!looksLikeEmail(form.contactEmail) && <div role="alert" style={danger}>That email address does not look right.</div>}
          {error && <div role="alert" style={danger}>{error}</div>}
          {saved && <div role="status" style={muted}>Saved.</div>}
          {canEdit && <button style={{ ...primary, marginTop: 8 }} disabled={!valid || save.isPending} onClick={() => save.mutate()}>{save.isPending ? "Saving…" : "Save details"}</button>}
        </>
      )}
      <h3 style={{ marginTop: 28 }}>Journal posting</h3>
      <p style={muted}>
        {separationOn ? "On: someone who prepared a journal can post it only by saying why, and the reason is kept with it." : "Off: anyone who can manage the books can post a journal they prepared."}
        {" "}Who posted each journal is recorded either way.
      </p>
      {canAdmin && <button style={btn} disabled={toggle.isPending || !settings} onClick={() => toggle.mutate()}>{separationOn ? "Turn off" : "Turn on"} separate posting</button>}
      <h3 style={{ marginTop: 28 }}>Reconciliation review</h3>
      <p style={muted}>
        {reviewOn ? "On: a second person can review a signed bank reconciliation. Someone who signed one can review it only by saying why, and the reason is kept with it." : "Off: anyone who can manage the books can review a signed reconciliation, including the person who signed it."}
        {" "}Who signed and who reviewed each reconciliation is recorded either way. Closing a month does not wait for a review.
      </p>
      {canAdmin && <button style={btn} disabled={toggleReview.isPending || !settings} onClick={() => toggleReview.mutate()}>{reviewOn ? "Turn off" : "Turn on"} reconciliation review</button>}
      <h3 style={{ marginTop: 28 }}>Month-end deadline</h3>
      <p style={muted}>A month's books are due on this day of the following month. The work queue shows a client as overdue after it. Weekends and public holidays are not skipped.</p>
      {canAdmin && (
        <div style={{ display: "flex", gap: 8, alignItems: "center" }}>
          <input aria-label="Books due on day" value={dueDay} onChange={e => setDueDay(e.target.value)} style={{ ...field, width: 70 }} />
          <button style={btn} disabled={day == null || saveDay.isPending || day === settings?.closeDueDay} onClick={() => saveDay.mutate()}>Save due day</button>
          {day == null && <span style={muted}>A whole number from 1 to 28.</span>}
        </div>
      )}
      <h3 style={{ marginTop: 28 }}>Client reminders</h3>
      <p style={muted}>{remindersSummary(remindersOn, settings?.reminderAfterDays ?? 7)} Only clients with an active portal login are emailed.</p>
      {canAdmin && (
        <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
          <button style={btn} disabled={saveReminders.isPending || !settings} onClick={() => saveReminders.mutate({ clientReminders: remindersOn ? "OFF" : "ON" })}>{remindersOn ? "Turn off" : "Turn on"} client reminders</button>
          <input aria-label="Remind after days" value={remDays} onChange={e => setRemDays(e.target.value)} style={{ ...field, width: 70 }} />
          <button style={btn} disabled={remDaysValue == null || saveReminders.isPending || remDaysValue === settings?.reminderAfterDays} onClick={() => saveReminders.mutate({ reminderAfterDays: remDaysValue as number })}>Save days</button>
          {remDaysValue == null && <span style={muted}>A whole number from 2 to 60.</span>}
        </div>
      )}
      <PlanPanel />
    </div>
  )
}
