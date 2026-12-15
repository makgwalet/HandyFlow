// src/pages/bookings/AvailabilityTab.tsx
//
// Working hours and blocked time. Shows what is already set (the old screen only let you add), lets one set of hours be applied to
// several days at once, a day be switched off, and any time from 00:00 to 24:00 be used (night shifts, 24-hour sites).
// Rules the server applies: a person's own hours replace the business hours for that weekday; a day with neither is closed.
import { useMemo, useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { Plus, X, AlertCircle, CheckCircle, Trash2, Pencil } from "lucide-react"
import { useBookingsAccess } from "./access"
import {
  END_TIMES, START_TIMES, WEEK, WEEKDAYS, addDaysTo, blockError, dayLabel, hoursError, localDate, sendEnd, showTime, weekSummary,
  type HoursRow,
} from "./hours.logic"

interface Block { id: string; staffId: string | null; blockDate: string; startTime: string | null; endTime: string | null; reason: string | null }
const BUSINESS = "business"

function errMsg(e: any, fallback: string): string {
  return e?.response?.data?.message ?? fallback
}

export default function AvailabilityTab() {
  const qc = useQueryClient()
  const { canSetup: canManage } = useBookingsAccess()
  const today = localDate()

  const [who, setWho] = useState<string>(BUSINESS)
  const [editing, setEditing] = useState<{ days: number[]; start: string; end: string } | null>(null)
  const [message, setMessage] = useState<{ ok: boolean; text: string } | null>(null)
  const [showBlock, setShowBlock] = useState(false)
  const [blockForm, setBlockForm] = useState({ staffId: "", blockDate: "", startTime: "", endTime: "", reason: "" })
  const [blockProblem, setBlockProblem] = useState("")
  const [confirmBlock, setConfirmBlock] = useState<Block | null>(null)

  const { data: staff = [] } = useQuery<any[]>({
    queryKey: ["booking-staff"],
    queryFn: async () => (await apiClient.get("/api/v1/bookings/staff")).data ?? [],
  })
  const staffId = who === BUSINESS ? null : who
  const hoursKey = ["booking-hours", who]
  const { data: hours = [], isLoading: loadingHours } = useQuery<HoursRow[]>({
    queryKey: hoursKey,
    queryFn: async () => (await apiClient.get("/api/v1/bookings/availability", { params: staffId ? { staffId } : {} })).data ?? [],
  })
  const { data: businessHours = [] } = useQuery<HoursRow[]>({
    queryKey: ["booking-hours", BUSINESS],
    queryFn: async () => (await apiClient.get("/api/v1/bookings/availability")).data ?? [],
  })
  const blocksKey = ["booking-blocks"]
  const { data: blocks = [], isLoading: loadingBlocks } = useQuery<Block[]>({
    queryKey: blocksKey,
    queryFn: async () => (await apiClient.get("/api/v1/bookings/blocks", { params: { from: today, to: addDaysTo(today, 120) } })).data ?? [],
  })

  const week = useMemo(() => weekSummary(hours), [hours])
  const businessWeek = useMemo(() => weekSummary(businessHours), [businessHours])
  const staffName = (id: string | null) => (id ? staff.find((s: any) => s.id === id)?.name ?? "Staff member" : "Everyone")

  const saveHours = useMutation({
    mutationFn: async (v: { days: number[]; start: string; end: string }) => {
      for (const d of v.days) {
        await apiClient.post("/api/v1/bookings/availability", { staffId, dayOfWeek: d, startTime: v.start, endTime: sendEnd(v.end) })
      }
    },
    onSuccess: () => { setMessage({ ok: true, text: "Working hours saved" }); setEditing(null); qc.invalidateQueries({ queryKey: ["booking-hours"] }) },
    onError: (e: any) => { setMessage({ ok: false, text: errMsg(e, "Could not save the hours") }); qc.invalidateQueries({ queryKey: ["booking-hours"] }) },
  })
  const dayOff = useMutation({
    mutationFn: (id: string) => apiClient.delete(`/api/v1/bookings/availability/${id}`),
    onSuccess: () => { setMessage({ ok: true, text: "Day switched off" }); qc.invalidateQueries({ queryKey: ["booking-hours"] }) },
    onError: (e: any) => setMessage({ ok: false, text: errMsg(e, "Could not remove those hours") }),
  })
  const addBlock = useMutation({
    mutationFn: (body: any) => apiClient.post("/api/v1/bookings/blocks", body),
    onSuccess: () => { setShowBlock(false); setBlockForm({ staffId: "", blockDate: "", startTime: "", endTime: "", reason: "" }); setBlockProblem(""); qc.invalidateQueries({ queryKey: blocksKey }) },
    onError: (e: any) => setBlockProblem(errMsg(e, "Could not add the block")),
  })
  const removeBlock = useMutation({
    mutationFn: (id: string) => apiClient.delete(`/api/v1/bookings/blocks/${id}`),
    onSuccess: () => { setConfirmBlock(null); qc.invalidateQueries({ queryKey: blocksKey }) },
    onError: (e: any) => { setConfirmBlock(null); setMessage({ ok: false, text: errMsg(e, "Could not remove the block") }) },
  })

  const startEdit = (day: number, row: HoursRow | null) => {
    setMessage(null)
    setEditing({ days: [day], start: row ? showTime(row.startTime) : "08:00", end: row ? showTime(row.endTime, true) : "17:00" })
  }
  const problem = editing ? hoursError(editing.start, editing.end) : null
  const toggleDay = (d: number) => setEditing(e => e && ({ ...e, days: e.days.includes(d) ? e.days.filter(x => x !== d) : [...e.days, d] }))

  const submitBlock = () => {
    const p = blockError(blockForm.blockDate, blockForm.startTime, blockForm.endTime, today)
    if (p) { setBlockProblem(p); return }
    setBlockProblem("")
    addBlock.mutate({
      staffId: blockForm.staffId || null, blockDate: blockForm.blockDate,
      startTime: blockForm.startTime || null, endTime: blockForm.endTime ? sendEnd(blockForm.endTime) : null, reason: blockForm.reason.trim() || null,
    })
  }

  return (
    <div>
      {message && (
        <div role={message.ok ? "status" : "alert"} style={{ ...banner, ...(message.ok ? okBanner : errBanner), marginBottom: 16 }}>
          {message.ok ? <CheckCircle size={14} /> : <AlertCircle size={14} />}{message.text}
        </div>
      )}
      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(340px, 1fr))", gap: 28 }}>

        {/* ── Working hours ──────────────────────────────────────────────── */}
        <section aria-labelledby="hours-h">
          <h3 id="hours-h" style={h3}>Working hours</h3>
          <p style={sub}>When bookings can be made. A person's own hours replace the business hours on that day; a day with no hours is closed.</p>

          <label style={lbl} htmlFor="hours-who">Whose hours</label>
          <select id="hours-who" value={who} onChange={e => { setWho(e.target.value); setEditing(null); setMessage(null) }} style={{ ...inp, marginBottom: 14 }}>
            <option value={BUSINESS}>Business hours (everyone)</option>
            {staff.map((s: any) => <option key={s.id} value={s.id}>{s.name}</option>)}
          </select>

          {loadingHours ? <div style={{ color: "var(--hf-text-faint)", fontSize: 13 }}>Loading hours…</div> : (
            <ul style={{ listStyle: "none", margin: 0, padding: 0, border: "1px solid var(--hf-border)", borderRadius: 10, overflow: "hidden" }}>
              {week.map(({ day, row }, i) => {
                const inherited = !row && staffId ? businessWeek[i].row : null
                return (
                  <li key={day.value} style={{ display: "flex", alignItems: "center", gap: 10, padding: "10px 14px", borderTop: i ? "1px solid var(--hf-border)" : "none", background: "var(--hf-surface)" }}>
                    <span style={{ width: 92, fontWeight: 600, fontSize: 13, color: "var(--hf-text)" }}>{day.label}</span>
                    <span style={{ flex: 1, fontSize: 13, color: row ? "var(--hf-text)" : "var(--hf-text-faint)" }}>
                      {row ? `${showTime(row.startTime)} – ${showTime(row.endTime, true)}`
                        : inherited ? `Business hours: ${showTime(inherited.startTime)} – ${showTime(inherited.endTime, true)}`
                        : "Closed"}
                    </span>
                    {canManage && (
                      <>
                        <button type="button" aria-label={`${row ? "Change" : "Set"} hours for ${day.label}`} onClick={() => startEdit(day.value, row)} style={iconBtn}><Pencil size={14} /></button>
                        {row && <button type="button" aria-label={`Remove hours for ${day.label}`} disabled={dayOff.isPending} onClick={() => dayOff.mutate(row.id)} style={iconBtn}><Trash2 size={14} /></button>}
                      </>
                    )}
                  </li>
                )
              })}
            </ul>
          )}
          {!canManage && <p style={{ ...sub, marginTop: 10 }}>You can look at the hours but not change them.</p>}

          {editing && canManage && (
            <div style={{ marginTop: 16, padding: 16, border: "1px solid var(--hf-border)", borderRadius: 10, background: "var(--hf-surface-muted)" }}>
              <div style={{ ...lbl, marginBottom: 8 }}>Apply to</div>
              <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginBottom: 10 }}>
                {WEEK.map(d => (
                  <button key={d.value} type="button" aria-pressed={editing.days.includes(d.value)} onClick={() => toggleDay(d.value)}
                    style={{ ...chip, ...(editing.days.includes(d.value) ? chipOn : {}) }}>{d.short}</button>
                ))}
              </div>
              <div style={{ display: "flex", gap: 6, marginBottom: 12 }}>
                <button type="button" style={linkBtn} onClick={() => setEditing(e => e && ({ ...e, days: WEEKDAYS }))}>Mon–Fri</button>
                <button type="button" style={linkBtn} onClick={() => setEditing(e => e && ({ ...e, days: WEEK.map(d => d.value) }))}>Every day</button>
              </div>
              <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12 }}>
                <div>
                  <label style={lbl} htmlFor="h-start">Opens</label>
                  <select id="h-start" value={editing.start} onChange={e => setEditing(x => x && ({ ...x, start: e.target.value }))} style={inp}>
                    {START_TIMES.map(t => <option key={t} value={t}>{t}</option>)}
                  </select>
                </div>
                <div>
                  <label style={lbl} htmlFor="h-end">Closes</label>
                  <select id="h-end" value={editing.end} onChange={e => setEditing(x => x && ({ ...x, end: e.target.value }))} style={inp}>
                    {END_TIMES.map(t => <option key={t} value={t}>{t}</option>)}
                  </select>
                </div>
              </div>
              {problem && <div role="alert" style={{ ...banner, ...errBanner, marginTop: 12 }}><AlertCircle size={14} />{problem}</div>}
              {!problem && editing.days.length === 0 && <div style={{ ...sub, marginTop: 10 }}>Choose at least one day.</div>}
              <div style={{ display: "flex", gap: 10, justifyContent: "flex-end", marginTop: 14 }}>
                <button type="button" onClick={() => setEditing(null)} style={btnGhost}>Cancel</button>
                <button type="button" disabled={!!problem || editing.days.length === 0 || saveHours.isPending} onClick={() => saveHours.mutate(editing)} style={btnPrimary}>
                  {saveHours.isPending ? "Saving…" : `Save for ${editing.days.length} day${editing.days.length === 1 ? "" : "s"}`}
                </button>
              </div>
            </div>
          )}
        </section>

        {/* ── Time blocks ────────────────────────────────────────────────── */}
        <section aria-labelledby="blocks-h">
          <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-start", gap: 12 }}>
            <div>
              <h3 id="blocks-h" style={h3}>Time blocks</h3>
              <p style={sub}>Lunch, leave, public holidays, maintenance. Blocks stop new bookings; bookings already made stay.</p>
            </div>
            {canManage && <button type="button" onClick={() => { setBlockProblem(""); setShowBlock(true) }} style={{ ...btnDanger, whiteSpace: "nowrap" }}><Plus size={13} /> Add block</button>}
          </div>

          {canManage && (
            <div style={{ display: "flex", gap: 8, flexWrap: "wrap", margin: "4px 0 14px" }}>
              {[
                { label: "Lunch break", start: "12:00", end: "13:00", reason: "Lunch" },
                { label: "Public holiday", start: "", end: "", reason: "Public holiday" },
                { label: "Staff training", start: "09:00", end: "17:00", reason: "Staff training" },
              ].map(p => (
                <button key={p.label} type="button" style={chip}
                  onClick={() => { setBlockForm(f => ({ ...f, startTime: p.start, endTime: p.end, reason: p.reason })); setBlockProblem(""); setShowBlock(true) }}>{p.label}</button>
              ))}
            </div>
          )}

          {loadingBlocks ? <div style={{ color: "var(--hf-text-faint)", fontSize: 13 }}>Loading blocks…</div>
            : blocks.length === 0 ? <div style={{ padding: 16, border: "1px dashed var(--hf-border)", borderRadius: 10, fontSize: 13, color: "var(--hf-text-faint)" }}>Nothing is blocked in the next four months.</div>
            : (
              <ul style={{ listStyle: "none", margin: 0, padding: 0, border: "1px solid var(--hf-border)", borderRadius: 10, overflow: "hidden" }}>
                {blocks.map((b, i) => (
                  <li key={b.id} style={{ display: "flex", alignItems: "center", gap: 10, padding: "10px 14px", borderTop: i ? "1px solid var(--hf-border)" : "none", background: "var(--hf-surface)" }}>
                    <div style={{ flex: 1, minWidth: 0 }}>
                      <div style={{ fontSize: 13, fontWeight: 600, color: "var(--hf-text)" }}>
                        {dayLabel(b.blockDate)} · {b.startTime ? `${showTime(b.startTime)} – ${showTime(b.endTime, true)}` : "Whole day"}
                      </div>
                      <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>{staffName(b.staffId)}{b.reason ? ` · ${b.reason}` : ""}</div>
                    </div>
                    {canManage && <button type="button" aria-label={`Remove block on ${dayLabel(b.blockDate)}`} onClick={() => setConfirmBlock(b)} style={iconBtn}><Trash2 size={14} /></button>}
                  </li>
                ))}
              </ul>
            )}
        </section>
      </div>

      {/* ── Add block ───────────────────────────────────────────────────── */}
      {showBlock && (
        <div role="dialog" aria-modal="true" aria-label="Block time" style={overlay}>
          <div style={modal}>
            <div style={{ display: "flex", justifyContent: "space-between", marginBottom: 18 }}>
              <h3 style={{ margin: 0, fontSize: 17, fontWeight: 700, color: "var(--hf-text)" }}>Block time</h3>
              <button type="button" aria-label="Close" onClick={() => setShowBlock(false)} style={{ ...iconBtn, color: "var(--hf-text-faint)" }}><X size={20} /></button>
            </div>
            <div style={{ display: "flex", flexDirection: "column", gap: 14 }}>
              <div>
                <label style={lbl} htmlFor="b-staff">Who</label>
                <select id="b-staff" value={blockForm.staffId} onChange={e => setBlockForm(f => ({ ...f, staffId: e.target.value }))} style={inp}>
                  <option value="">Everyone</option>
                  {staff.map((s: any) => <option key={s.id} value={s.id}>{s.name}</option>)}
                </select>
              </div>
              <div>
                <label style={lbl} htmlFor="b-date">Date</label>
                <input id="b-date" type="date" min={today} value={blockForm.blockDate} onChange={e => setBlockForm(f => ({ ...f, blockDate: e.target.value }))} style={inp} />
              </div>
              <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12 }}>
                <div>
                  <label style={lbl} htmlFor="b-start">From</label>
                  <select id="b-start" value={blockForm.startTime} onChange={e => setBlockForm(f => ({ ...f, startTime: e.target.value }))} style={inp}>
                    <option value="">Whole day</option>
                    {START_TIMES.map(t => <option key={t} value={t}>{t}</option>)}
                  </select>
                </div>
                <div>
                  <label style={lbl} htmlFor="b-end">To</label>
                  <select id="b-end" value={blockForm.endTime} onChange={e => setBlockForm(f => ({ ...f, endTime: e.target.value }))} style={inp}>
                    <option value="">Whole day</option>
                    {END_TIMES.map(t => <option key={t} value={t}>{t}</option>)}
                  </select>
                </div>
              </div>
              <div>
                <label style={lbl} htmlFor="b-reason">Reason</label>
                <input id="b-reason" maxLength={500} value={blockForm.reason} onChange={e => setBlockForm(f => ({ ...f, reason: e.target.value }))} placeholder="e.g. Public holiday, Lunch, Leave" style={inp} />
              </div>
            </div>
            {blockProblem && <div role="alert" style={{ ...banner, ...errBanner, marginTop: 14 }}><AlertCircle size={14} />{blockProblem}</div>}
            <div style={{ display: "flex", gap: 10, justifyContent: "flex-end", marginTop: 20 }}>
              <button type="button" onClick={() => setShowBlock(false)} style={btnGhost}>Cancel</button>
              <button type="button" onClick={submitBlock} disabled={addBlock.isPending} style={btnDangerSolid}>{addBlock.isPending ? "Blocking…" : "Block time"}</button>
            </div>
          </div>
        </div>
      )}

      {/* ── Remove block ────────────────────────────────────────────────── */}
      {confirmBlock && (
        <div role="alertdialog" aria-modal="true" aria-label="Remove block" style={overlay}>
          <div style={{ ...modal, width: 400 }}>
            <h3 style={{ margin: "0 0 8px", fontSize: 16, color: "var(--hf-text)" }}>Remove this block?</h3>
            <p style={{ ...sub, margin: "0 0 18px" }}>
              {dayLabel(confirmBlock.blockDate)}, {confirmBlock.startTime ? `${showTime(confirmBlock.startTime)} – ${showTime(confirmBlock.endTime, true)}` : "whole day"} ({staffName(confirmBlock.staffId)}).
              That time can be booked again.
            </p>
            <div style={{ display: "flex", gap: 10, justifyContent: "flex-end" }}>
              <button type="button" onClick={() => setConfirmBlock(null)} style={btnGhost}>Keep it</button>
              <button type="button" disabled={removeBlock.isPending} onClick={() => removeBlock.mutate(confirmBlock.id)} style={btnDangerSolid}>{removeBlock.isPending ? "Removing…" : "Remove block"}</button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}

const h3: React.CSSProperties = { fontSize: 15, fontWeight: 700, color: "var(--hf-text)", margin: "0 0 4px" }
const sub: React.CSSProperties = { fontSize: 13, color: "var(--hf-text-faint)", margin: "0 0 14px", lineHeight: 1.5 }
const lbl: React.CSSProperties = { display: "block", fontSize: 13, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 5 }
const inp: React.CSSProperties = { width: "100%", padding: "9px 12px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 14, boxSizing: "border-box", background: "var(--hf-surface)", color: "var(--hf-text)" }
const iconBtn: React.CSSProperties = { background: "none", border: "none", cursor: "pointer", color: "var(--hf-text-muted)", display: "flex", padding: 6, borderRadius: 6 }
const chip: React.CSSProperties = { padding: "7px 12px", borderRadius: 8, fontSize: 12, fontWeight: 600, cursor: "pointer", border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text-secondary)" }
const chipOn: React.CSSProperties = { background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", borderColor: "var(--hf-primary)" }
const linkBtn: React.CSSProperties = { background: "none", border: "none", cursor: "pointer", fontSize: 12, color: "var(--hf-primary)", padding: 0, fontWeight: 600 }
const btnPrimary: React.CSSProperties = { padding: "9px 18px", background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 9, fontSize: 14, fontWeight: 600, cursor: "pointer" }
const btnGhost: React.CSSProperties = { padding: "9px 18px", border: "1px solid var(--hf-border)", borderRadius: 9, background: "var(--hf-surface)", fontSize: 14, cursor: "pointer", color: "var(--hf-text-secondary)" }
const btnDanger: React.CSSProperties = { display: "flex", alignItems: "center", gap: 6, padding: "8px 14px", background: "var(--hf-danger-soft)", color: "var(--hf-danger-text)", border: "1px solid var(--hf-danger-border)", borderRadius: 8, fontSize: 13, fontWeight: 600, cursor: "pointer" }
const btnDangerSolid: React.CSSProperties = { padding: "9px 20px", background: "var(--hf-danger)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 9, fontSize: 14, fontWeight: 600, cursor: "pointer" }
const banner: React.CSSProperties = { padding: "10px 12px", borderRadius: 8, fontSize: 13, display: "flex", alignItems: "center", gap: 8 }
const errBanner: React.CSSProperties = { background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", color: "var(--hf-danger-text)" }
const okBanner: React.CSSProperties = { background: "var(--hf-success-soft)", border: "1px solid var(--hf-success-border)", color: "var(--hf-success-text-strong)" }
const overlay: React.CSSProperties = { position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000, backdropFilter: "blur(2px)" }
const modal: React.CSSProperties = { background: "var(--hf-surface)", borderRadius: 14, padding: 26, width: 460, maxWidth: "92vw", boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }
