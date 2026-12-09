// src/pages/debtcollection/MyWorkTab.tsx
// "My Work": the collector's ranked queue (GET /work-items/my), with the reasons behind each ranking,
// snooze (date + reason) and complete (outcome valid for the item's type). Uses the existing work-queue API.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { card, inp, lbl, primaryBtn, ghostBtn } from "./ui"
import { BAND_LABEL, TYPE_LABEL, DISPOSITION_LABEL, completeProblem, snoozeProblem, dueLabel, isOverdue } from "./mywork.logic"

const BASE = "/api/v1/debtcollection/work-items"
const fmtR = (n: any) => n != null ? `R ${Number(n).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}` : "—"
const BANDS = ["URGENT", "HIGH", "MEDIUM", "LOW"]

export default function MyWorkTab() {
  const qc = useQueryClient()
  const canManage = usePermissions(["DEBTCOLLECTION_MANAGE", "DEBTCOLLECTION_ADMIN"])
  const [open, setOpen] = useState<string | null>(null)
  const [mode, setMode] = useState<"complete" | "snooze" | null>(null)
  const [disposition, setDisposition] = useState("")
  const [notes, setNotes] = useState("")
  const [until, setUntil] = useState("")
  const [reason, setReason] = useState("")
  const [error, setError] = useState<string | null>(null)

  const queue = useQuery<any[]>({
    queryKey: ["dc-my-work"],
    queryFn: async () => { const r = await apiClient.get(`${BASE}/my`); const d = r.data?.data ?? r.data; return d?.content ?? d ?? [] },
  })
  const summary = useQuery<Record<string, number>>({
    queryKey: ["dc-my-work-summary"],
    queryFn: async () => { const r = await apiClient.get(`${BASE}/my/summary`); return r.data?.data ?? r.data ?? {} },
  })

  const reset = () => { setOpen(null); setMode(null); setDisposition(""); setNotes(""); setUntil(""); setReason(""); setError(null) }
  const done = () => { reset(); qc.invalidateQueries({ queryKey: ["dc-my-work"] }); qc.invalidateQueries({ queryKey: ["dc-my-work-summary"] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Something went wrong. Please try again.")

  const complete = useMutation({
    mutationFn: (id: string) => apiClient.post(`${BASE}/${id}/complete`, { disposition, notes: notes.trim() || null }),
    onSuccess: done, onError: fail,
  })
  const snooze = useMutation({
    mutationFn: (id: string) => apiClient.post(`${BASE}/${id}/snooze`, { until, reason: reason.trim() }),
    onSuccess: done, onError: fail,
  })

  const items = queue.data ?? []
  const problem = (mode === "complete" ? completeProblem(disposition, notes) : mode === "snooze" ? snoozeProblem(until, reason) : null)

  return (
    <div>
      <div style={{ display: "flex", gap: 10, marginBottom: 16, flexWrap: "wrap" }}>
        {BANDS.map(b => (
          <div key={b} style={{ ...card, padding: "10px 16px", minWidth: 90 }}>
            <div style={{ fontSize: 22, fontWeight: 800 }}>{summary.data?.[b] ?? 0}</div>
            <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{BAND_LABEL[b]}</div>
          </div>
        ))}
      </div>

      {queue.isLoading && <div style={{ color: "var(--hf-text-muted)" }}>Loading your work…</div>}
      {queue.isError && <div role="alert" style={{ color: "var(--hf-danger-text, #b42318)" }}>Could not load your work queue.</div>}
      {!queue.isLoading && !queue.isError && items.length === 0 && (
        <div style={{ ...card, textAlign: "center", color: "var(--hf-text-muted)" }}>Nothing waiting for you. New items appear here as promises and instalments fall due.</div>
      )}

      <div style={{ display: "grid", gap: 10 }}>
        {items.map(w => {
          const isOpen = open === w.id
          return (
            <div key={w.id} style={card}>
              <div style={{ display: "flex", justifyContent: "space-between", gap: 12, flexWrap: "wrap" }}>
                <div>
                  <div style={{ fontWeight: 700 }}>{w.title}</div>
                  <div style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>
                    {TYPE_LABEL[w.type] ?? w.type} · {w.debtorName ?? "Unknown debtor"} · case {w.caseNumber ?? "—"} · {fmtR(w.totalOutstanding)}
                  </div>
                  {w.dueDate && <div style={{ fontSize: 13, color: isOverdue(w.dueDate) ? "var(--hf-danger-text, #b42318)" : "var(--hf-text-muted)", fontWeight: isOverdue(w.dueDate) ? 700 : 400 }}>{dueLabel(w.dueDate)}</div>}
                  {w.priorityReasons && <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginTop: 4 }}>Why this is ranked here: {w.priorityReasons}</div>}
                </div>
                <div style={{ textAlign: "right" }}>
                  <div style={{ fontWeight: 700 }}>{BAND_LABEL[w.band] ?? w.band}</div>
                  <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>score {w.effectivePriority}</div>
                  {w.status === "SNOOZED" && <div style={{ fontSize: 12 }}>Snoozed until {w.snoozedUntil}</div>}
                </div>
              </div>

              {canManage && !isOpen && (
                <div style={{ display: "flex", gap: 8, marginTop: 10 }}>
                  <button style={ghostBtn} onClick={() => { reset(); setOpen(w.id); setMode("complete") }}>Complete</button>
                  <button style={ghostBtn} onClick={() => { reset(); setOpen(w.id); setMode("snooze") }}>Snooze</button>
                </div>
              )}

              {isOpen && mode === "complete" && (
                <div style={{ marginTop: 12 }}>
                  <label style={lbl} htmlFor={`disp-${w.id}`}>Outcome</label>
                  <select id={`disp-${w.id}`} style={inp} value={disposition} onChange={e => setDisposition(e.target.value)}>
                    <option value="">Choose…</option>
                    {(w.allowedDispositions ?? []).map((d: string) => <option key={d} value={d}>{DISPOSITION_LABEL[d] ?? d}</option>)}
                  </select>
                  <label style={{ ...lbl, marginTop: 10 }} htmlFor={`notes-${w.id}`}>Notes</label>
                  <textarea id={`notes-${w.id}`} style={inp} rows={2} value={notes} onChange={e => setNotes(e.target.value)} />
                </div>
              )}
              {isOpen && mode === "snooze" && (
                <div style={{ marginTop: 12 }}>
                  <label style={lbl} htmlFor={`until-${w.id}`}>Come back on</label>
                  <input id={`until-${w.id}`} type="date" style={inp} value={until} onChange={e => setUntil(e.target.value)} />
                  <label style={{ ...lbl, marginTop: 10 }} htmlFor={`reason-${w.id}`}>Reason</label>
                  <input id={`reason-${w.id}`} style={inp} value={reason} onChange={e => setReason(e.target.value)} />
                </div>
              )}
              {isOpen && mode && (
                <div style={{ marginTop: 12 }}>
                  {problem && <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginBottom: 6 }}>{problem}</div>}
                  {error && <div role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text, #b42318)", marginBottom: 6 }}>{error}</div>}
                  <div style={{ display: "flex", gap: 8 }}>
                    <button style={primaryBtn(!!problem)} disabled={!!problem}
                      onClick={() => mode === "complete" ? complete.mutate(w.id) : snooze.mutate(w.id)}>
                      {mode === "complete" ? "Save outcome" : "Snooze"}
                    </button>
                    <button style={ghostBtn} onClick={reset}>Cancel</button>
                  </div>
                </div>
              )}
            </div>
          )
        })}
      </div>
    </div>
  )
}
