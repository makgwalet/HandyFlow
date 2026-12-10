// Journal entry testing: import the client's journal listing, pick entries by the firm's own criteria, make a sample of them.
import { ImportAssistant } from "./ImportAssistant"
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { NO_CRITERIA, journalCriteriaBody, journalCriteriaProblem, money, type JournalCriteria } from "./auditPractice.logic"

const BASE = "/api/v1/audit-practice/engagements"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const h3: React.CSSProperties = { fontSize: 14, margin: "20px 0 6px" }

interface Summary { id: string; ref: string; label: string; sourceNote: string | null; lines: number; entries: number; unbalancedEntries: number; firstDate: string | null; lastDate: string | null; totalDebit: number; totalCredit: number }
interface Hit { entryNo: string; postedOn: string; lines: number; matchedLines: number; debit: number; credit: number; description: string | null; reasons: string[] }
interface Result { criteria: string; entries: number; matched: number; shown: Hit[]; truncated: boolean }

export function JournalSection({ id, status, manage }: { id: string; status: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [f, setF] = useState({ label: "", sourceNote: "", text: "" })
  const [openId, setOpenId] = useState<string | null>(null)
  const [c, setC] = useState<JournalCriteria>(NO_CRITERIA)
  const [res, setRes] = useState<Result | null>(null)
  const [title, setTitle] = useState("")
  const [made, setMade] = useState<string | null>(null)
  const list = useQuery<Summary[]>({ queryKey: ["ap-journals", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/journals`)) })
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not complete that. Please try again.")
  const save = useMutation({ mutationFn: async () => unwrap(await apiClient.post(`${BASE}/${id}/journals`, { label: f.label.trim(), sourceNote: f.sourceNote.trim() || null, text: f.text })),
    onSuccess: () => { setF({ label: "", sourceNote: "", text: "" }); setError(null); qc.invalidateQueries({ queryKey: ["ap-journals", id] }) }, onError: fail })
  const run = useMutation({ mutationFn: async () => unwrap(await apiClient.post(`${BASE}/${id}/journals/${openId}/run`, journalCriteriaBody(c))), onSuccess: (r: Result) => { setRes(r); setMade(null); setError(null) }, onError: fail })
  const sample = useMutation({ mutationFn: async () => unwrap(await apiClient.post(`${BASE}/${id}/journals/${openId}/to-sample`, { title: title.trim(), criteria: journalCriteriaBody(c) })),
    onSuccess: (d: any) => { setMade(d?.ref ?? "the sample"); setTitle(""); setError(null); qc.invalidateQueries({ queryKey: ["ap-samples", id] }) }, onError: fail })
  const rows = list.data ?? []
  const open = manage && ["PLANNING", "FIELDWORK", "REVIEW", "REPORTING"].includes(status)
  const cur = rows.find(r => r.id === openId)
  const problem = journalCriteriaProblem(c)
  const set = (p: Partial<JournalCriteria>) => { setC({ ...c, ...p }); setRes(null); setMade(null) }
  return (
    <section>
      <h3 style={h3}>Journal entry testing</h3>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {list.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the journal listings. Please try again.</p>}
      {list.data && rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No journal listing imported yet.</p>}
      {rows.map(r => (
        <div key={r.id} style={{ padding: "6px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <strong>{r.ref}</strong> · {r.label} · {r.entries} entries, {r.lines} lines{r.firstDate ? ` · ${r.firstDate} to ${r.lastDate}` : ""}
          {r.unbalancedEntries > 0 && <span style={{ color: "var(--hf-danger-text)" }}> · {r.unbalancedEntries} entr{r.unbalancedEntries === 1 ? "y does" : "ies do"} not balance</span>}{" "}
          <button style={btn} onClick={() => { setOpenId(openId === r.id ? null : r.id); setRes(null); setMade(null); setC(NO_CRITERIA) }}>{openId === r.id ? `Close ${r.ref}` : `Test ${r.ref}`}</button>
        </div>
      ))}
      {cur && (
        <div style={{ margin: "8px 0", padding: 10, border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13 }}>
          <div style={{ marginBottom: 6 }}>Choose the criteria that matter for this client. You decide which to use; none is assumed.</div>
          <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "center" }}>
            <label><input type="checkbox" checked={c.weekend} onChange={e => set({ weekend: e.target.checked })} /> Posted on a weekend</label>
            <label><input type="checkbox" checked={c.blank} onChange={e => set({ blank: e.target.checked })} /> No description</label>
            <label><input type="checkbox" checked={c.unbalanced} onChange={e => set({ unbalanced: e.target.checked })} /> Debits do not equal credits</label>
            <input aria-label="Round amount multiple" style={{ ...inp, width: 150 }} inputMode="decimal" placeholder="Round to (e.g. 1000)" value={c.round} onChange={e => set({ round: e.target.value })} />
            <input aria-label="Minimum amount" style={{ ...inp, width: 150 }} inputMode="decimal" placeholder="Amount of at least" value={c.min} onChange={e => set({ min: e.target.value })} />
            <input aria-label="Posted from" type="date" style={inp} value={c.after} onChange={e => set({ after: e.target.value })} />
            <input aria-label="Posted to" type="date" style={inp} value={c.before} onChange={e => set({ before: e.target.value })} />
            <input aria-label="Posted by" style={{ ...inp, width: 150 }} placeholder="Posted by" value={c.postedBy} onChange={e => set({ postedBy: e.target.value })} />
            <input aria-label="Account" style={{ ...inp, width: 130 }} placeholder="Account" value={c.account} onChange={e => set({ account: e.target.value })} />
            <select aria-label="Match" style={inp} value={c.mode} onChange={e => set({ mode: e.target.value as "ANY" | "ALL" })}><option value="ANY">Meets any criterion</option><option value="ALL">Meets all criteria</option></select>
            <button style={btn} disabled={!!problem || run.isPending} onClick={() => run.mutate()}>Find entries</button>
            {problem && <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{problem}</span>}
          </div>
          {res && (
            <div style={{ marginTop: 8 }}>
              <div><strong>{res.matched}</strong> of {res.entries} entries: {res.criteria}.{res.truncated ? ` Showing the first ${res.shown.length}.` : ""}</div>
              {res.shown.map(h => (
                <div key={h.entryNo} style={{ padding: "3px 0", borderTop: "1px solid var(--hf-border-subtle)" }}>
                  {h.entryNo} · {h.postedOn} · {h.lines} line{h.lines === 1 ? "" : "s"} · Debits {money(h.debit)}{h.description ? ` · ${h.description}` : ""} · {h.reasons.join(", ")}
                </div>
              ))}
              {open && res.matched > 0 && (
                <div style={{ marginTop: 8, display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center" }}>
                  <input aria-label="Sample title" style={{ ...inp, minWidth: 260 }} placeholder="Title for a sample of these entries" value={title} onChange={e => setTitle(e.target.value)} />
                  <button style={btn} disabled={!title.trim() || sample.isPending} onClick={() => sample.mutate()}>Make a sample of these entries</button>
                </div>
              )}
              {made && <p style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>{made} was made. Test the entries one by one in Samples.</p>}
            </div>
          )}
        </div>
      )}
      {open && (
        <div style={{ marginTop: 10, display: "flex", gap: 6, flexWrap: "wrap" }}>
          <input aria-label="Journal listing label" style={{ ...inp, minWidth: 220 }} placeholder="Label, e.g. Full year journals" value={f.label} onChange={e => setF({ ...f, label: e.target.value })} />
          <input aria-label="Journal source" style={{ ...inp, minWidth: 220 }} placeholder="Where it came from (optional)" value={f.sourceNote} onChange={e => setF({ ...f, sourceNote: e.target.value })} />
          <ImportAssistant target="JOURNAL" onUse={t => setF({ ...f, text: t })} />
          <textarea aria-label="Journal lines" style={{ ...inp, width: "100%", minHeight: 80 }} placeholder={"One line each: entry no, date (2026-02-28), account, description, debit, credit, posted by"} value={f.text} onChange={e => setF({ ...f, text: e.target.value })} />
          <button style={btn} disabled={!f.label.trim() || !f.text.trim() || save.isPending} onClick={() => save.mutate()}>Import journal listing</button>
        </div>
      )}
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>A listing is what the client supplied and is never edited; import a new one instead. This is not a ledger. Use tabs between columns if descriptions contain commas. The criteria only pick entries to look at: they say nothing about whether an entry is wrong.</p>
    </section>
  )
}
