// "My leave": the signed-in person's own balances and requests, a form to ask for leave, and cancel while a request is still waiting.
// The server finds the person from the login and counts the days; a manager or HR decides.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { fmtDate } from "./er.logic"
import { card, errorText, input, label, plain, primary, td, th, unwrap } from "./letters.shared"
import { Notice } from "./ErParts"
import { workingDays } from "./leave.logic"
import {
  EMPTY_MY_LEAVE, balanceLine, canCancelOwn, cancelHelp, certificateNote, leaveLabel, myRequestBody, myRequestProblem, notLinkedText, statusLabel,
  type MyBalance, type MyLeaveForm, type MyLeaveRequest, type SelfMe,
} from "./selfService.logic"

const BASE = "/api/v1/hr/me"
const TYPES = ["ANNUAL", "SICK", "FAMILY_RESPONSIBILITY", "MATERNITY", "PATERNITY", "STUDY", "PARENTAL", "UNPAID"]
const page = (r: unknown): MyLeaveRequest[] => { const d = unwrap<any>(r as never); return Array.isArray(d) ? d : (d?.content ?? []) }

export default function MyLeave() {
  const qc = useQueryClient()
  const [form, setForm] = useState<MyLeaveForm>(EMPTY_MY_LEAVE)
  const [open, setOpen] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [done, setDone] = useState<string | null>(null)
  const me = useQuery<SelfMe>({ queryKey: ["hr-me"], queryFn: async () => unwrap<SelfMe>(await apiClient.get(BASE)) })
  const linked = me.data?.linked === true
  const balances = useQuery<MyBalance[]>({
    queryKey: ["hr-me-leave-balances"], enabled: linked,
    queryFn: async () => unwrap<MyBalance[]>(await apiClient.get(`${BASE}/leave-balances`)) ?? [],
  })
  const requests = useQuery<MyLeaveRequest[]>({
    queryKey: ["hr-me-leave-requests"], enabled: linked,
    queryFn: async () => page(await apiClient.get(`${BASE}/leave-requests`)),
  })
  const refresh = () => { qc.invalidateQueries({ queryKey: ["hr-me-leave-balances"] }); qc.invalidateQueries({ queryKey: ["hr-me-leave-requests"] }) }
  const submit = useMutation({
    mutationFn: async () => apiClient.post(`${BASE}/leave-requests`, myRequestBody(form)),
    onSuccess: () => { refresh(); setOpen(false); setForm(EMPTY_MY_LEAVE); setError(null); setDone("Your leave request has been sent for approval.") },
    onError: (e) => { setDone(null); setError(errorText(e, "The leave request could not be sent.")) },
  })
  const cancel = useMutation({
    mutationFn: async (id: string) => apiClient.post(`${BASE}/leave-requests/${id}/cancel`, {}),
    onSuccess: () => { refresh(); setError(null); setDone("Your leave request has been cancelled.") },
    onError: (e) => { setDone(null); setError(errorText(e, "The leave request could not be cancelled.")) },
  })
  const problem = open ? myRequestProblem(form) : null
  const days = workingDays(form.startDate, form.endDate, form.halfDay)
  const note = certificateNote(form)
  const set = (patch: Partial<MyLeaveForm>) => setForm(f => ({ ...f, ...patch }))
  const rows = requests.data ?? []

  return (
    <div>
      <p style={{ margin: "0 0 14px", fontSize: 13, color: "var(--hf-text-muted)" }}>
        Your leave balances and requests. Your manager or HR decides each request. You see only your own.
      </p>
      {me.isError && <Notice kind="error">{errorText(me.error, "Your leave could not be loaded.")}</Notice>}
      {me.data && !linked && <div style={{ ...card, padding: 14, fontSize: 13 }}>{notLinkedText(me.data)}</div>}
      {balances.isError && <Notice kind="error">{errorText(balances.error, "Your balances could not be loaded.")}</Notice>}
      {requests.isError && <Notice kind="error">{errorText(requests.error, "Your requests could not be loaded.")}</Notice>}
      {error && <Notice kind="error">{error}</Notice>}
      {done && <Notice kind="ok">{done}</Notice>}
      {linked && (<>
        <div style={{ ...card, padding: 14, marginBottom: 14 }}>
          <div style={{ fontWeight: 700, marginBottom: 8 }}>Balances</div>
          {balances.isLoading && <div style={{ fontSize: 13 }}>Loading…</div>}
          {!balances.isLoading && (balances.data ?? []).length === 0 && <div style={{ fontSize: 13 }}>No leave has been set up for you yet. Ask HR.</div>}
          {(balances.data ?? []).map(b => (
            <div key={b.id} style={{ display: "flex", justifyContent: "space-between", padding: "6px 0", fontSize: 13, borderTop: "1px solid var(--hf-border)" }}>
              <strong>{leaveLabel(b.leaveType)}</strong><span>{balanceLine(b)}</span>
            </div>
          ))}
        </div>

        <div style={{ margin: "0 0 10px" }}>
          {!open && <button style={primary} onClick={() => { setOpen(true); setDone(null) }}>Ask for leave</button>}
        </div>

        {open && (
          <div style={{ ...card, padding: 14, marginBottom: 14 }}>
            <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(160px, 1fr))", gap: 10 }}>
              <div><label style={label}>Type of leave</label>
                <select aria-label="Type of leave" style={input} value={form.leaveType} onChange={e => set({ leaveType: e.target.value })}>
                  {TYPES.map(t => <option key={t} value={t}>{leaveLabel(t)}</option>)}
                </select></div>
              <div><label style={label}>First day</label>
                <input aria-label="First day" type="date" style={input} value={form.startDate} onChange={e => set({ startDate: e.target.value, endDate: form.endDate || e.target.value })} /></div>
              <div><label style={label}>Last day</label>
                <input aria-label="Last day" type="date" style={input} value={form.endDate} onChange={e => set({ endDate: e.target.value })} /></div>
            </div>
            <label style={{ ...label, marginTop: 10, display: "flex", gap: 6, alignItems: "center" }}>
              <input type="checkbox" checked={form.halfDay} onChange={e => set({ halfDay: e.target.checked })} /> Half a day
            </label>
            <div style={{ marginTop: 6 }}><label style={label}>Reason (optional)</label>
              <input aria-label="Reason" style={input} value={form.reason} onChange={e => set({ reason: e.target.value })} /></div>
            {form.leaveType === "SICK" && (
              <label style={{ ...label, marginTop: 10, display: "flex", gap: 6, alignItems: "center" }}>
                <input type="checkbox" checked={form.medicalCertificate} onChange={e => set({ medicalCertificate: e.target.checked })} /> I have a medical certificate
              </label>
            )}
            {note && <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "8px 0 0" }}>{note}</p>}
            {form.startDate && form.endDate && !problem && (
              <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "8px 0 0" }}>
                {days} working day{days === 1 ? "" : "s"} (weekends excluded; public holidays are taken off when you send it)
              </p>
            )}
            {problem && form.startDate && <p style={{ fontSize: 12, color: "var(--hf-danger-text)", margin: "8px 0 0" }}>{problem}</p>}
            <div style={{ display: "flex", gap: 8, marginTop: 12 }}>
              <button style={primary} disabled={!!problem || submit.isPending} onClick={() => submit.mutate()}>{submit.isPending ? "Sending…" : "Send request"}</button>
              <button style={plain} onClick={() => { setOpen(false); setForm(EMPTY_MY_LEAVE); setError(null) }}>Close</button>
            </div>
          </div>
        )}

        <div style={card}>
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Leave</th><th style={th}>Dates</th><th style={th}>Days</th><th style={th}>Status</th><th style={th}></th></tr></thead>
            <tbody>
              {requests.isLoading && <tr><td style={td} colSpan={5}>Loading…</td></tr>}
              {!requests.isLoading && rows.length === 0 && <tr><td style={td} colSpan={5}>You have not asked for any leave yet.</td></tr>}
              {rows.map(r => (
                <tr key={r.id}>
                  <td style={td}><strong>{leaveLabel(r.leaveType)}</strong>{r.reason && <div style={{ color: "var(--hf-text-muted)" }}>{r.reason}</div>}</td>
                  <td style={td}>{fmtDate(r.startDate)}{r.endDate !== r.startDate ? ` to ${fmtDate(r.endDate)}` : ""}</td>
                  <td style={td}>{Number(r.daysRequested)}</td>
                  <td style={td}>{statusLabel(r.status)}{r.status === "REJECTED" && r.rejectionReason && <div style={{ color: "var(--hf-text-muted)" }}>{r.rejectionReason}</div>}</td>
                  <td style={td}>
                    {canCancelOwn(r) && <button style={plain} disabled={cancel.isPending} onClick={() => cancel.mutate(r.id)}>Cancel request</button>}
                    {cancelHelp(r) && <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{cancelHelp(r)}</span>}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </>)}
    </div>
  )
}
