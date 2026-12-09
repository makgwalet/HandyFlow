// A client's own journal: draft, check it balances, post.
import { Fragment, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { useSubmitGuard } from "../../hooks/useSubmitGuard"
import { usePermissions } from "../../hooks/usePermission"
import { dateText, errorOf, money, rowsOf, unwrap, type Account } from "./bookkeeping.logic"
import { emptyLine, journalProblem, journalRequest, journalTotals, type Journal } from "./practice.logic"
import { MIN_SELF_POST_REASON, needsSelfPostReason, selfPostBody, selfPostReasonProblem } from "./journalPost.logic"
import { canDiscard, canEdit, canReverse, correctionReasonProblem, discardBody, discardedMessage, editBody, editedMessage, formFromJournal, reverseBody, reversalNote } from "./correction.logic"
import ClientScope from "./ClientScope"
import { btn, card, danger, field, muted, primary, right, td, th } from "./ui"

export default function JournalsTab() { return <ClientScope>{id => <Journals clientId={id} />}</ClientScope> }

function Journals({ clientId }: { clientId: string }) {
  const qc = useQueryClient()
  const canManage = usePermissions(["BOOKKEEPING_MANAGE", "BOOKKEEPING_ADMIN"])
  const canPost = usePermissions(["BOOKKEEPING_JOURNAL_POST", "BOOKKEEPING_ADMIN"])
  const base = "/api/v1/bookkeeping"
  const [date, setDate] = useState(new Date().toISOString().slice(0, 10)), [description, setDescription] = useState(""), [reference, setReference] = useState("")
  const [lines, setLines] = useState([emptyLine(), emptyLine()])
  const [open, setOpen] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [asking, setAsking] = useState<string | null>(null), [reason, setReason] = useState("")
  const [reversing, setReversing] = useState<string | null>(null), [revReason, setRevReason] = useState(""), [revDate, setRevDate] = useState(""), [note, setNote] = useState<string | null>(null)
  const [editing, setEditing] = useState<string | null>(null)
  const [discarding, setDiscarding] = useState<string | null>(null), [discardWhy, setDiscardWhy] = useState("")
  const { data: accounts = [] } = useQuery<Account[]>({ queryKey: ["bk-accounts", clientId], queryFn: async () => rowsOf<Account>(await apiClient.get(`${base}/clients/${clientId}/accounts`)) })
  const { data: check } = useQuery<{ journalsWithNegativeLines?: number; entryNumbers?: string[] }>({ queryKey: ["bk-journal-check", clientId], queryFn: async () => unwrap(await apiClient.get(`${base}/clients/${clientId}/journal-checks`)) as any })
  const { data: journals = [] } = useQuery<Journal[]>({ queryKey: ["bk-journals", clientId], queryFn: async () => rowsOf<Journal>(await apiClient.get(`${base}/clients/${clientId}/journal-entries?size=50&sort=entryDate,desc`)) })
  const refresh = () => { qc.invalidateQueries({ queryKey: ["bk-journals"] }); qc.invalidateQueries({ queryKey: ["bk-work-queue"] }) }
  const create = useMutation({ mutationFn: () => apiClient.post(`${base}/journal-entries`, journalRequest(clientId, date, description, reference, lines)),
    onSuccess: () => { setError(null); setDescription(""); setReference(""); setLines([emptyLine(), emptyLine()]); refresh() }, onError: e => setError(errorOf(e)) })
  const resetForm = () => { setEditing(null); setDate(new Date().toISOString().slice(0, 10)); setDescription(""); setReference(""); setLines([emptyLine(), emptyLine()]) }
  const update = useMutation({
    mutationFn: (id: string) => apiClient.put(`${base}/journal-entries/${id}`, editBody(date, description, reference, lines)),
    onSuccess: (_r, id) => { setError(null); setNote(editedMessage(numberOf(id))); resetForm(); refresh() }, onError: e => setError(errorOf(e)) })
  const startEdit = (j: Journal) => { const f = formFromJournal(j); setEditing(j.id); setDate(f.date); setDescription(f.description); setReference(f.reference); setLines(f.lines.length >= 2 ? f.lines : [...f.lines, emptyLine()]); setNote(null); setError(null); setOpen(null) }
  // The first try sends no reason; if the business keeps preparer and poster apart and this is your own journal, ask why.
  const post = useMutation({
    mutationFn: ({ id, why }: { id: string; why?: string }) => why === undefined ? apiClient.post(`${base}/journal-entries/${id}/post`) : apiClient.post(`${base}/journal-entries/${id}/post`, selfPostBody(why)),
    onSuccess: () => { setError(null); setAsking(null); setReason(""); refresh() },
    onError: (e, v) => { if (needsSelfPostReason(e)) { setError(null); setAsking(v.id) } else setError(errorOf(e)) },
  })
  const reverse = useMutation({
    mutationFn: async (id: string) => unwrap(await apiClient.post(`${base}/journal-entries/${id}/reverse`, reverseBody(revDate, revReason))) as { entryNumber?: string },
    onSuccess: r => { setError(null); setNote(`Reversed. The reversal is journal ${r?.entryNumber ?? "posted"}.`); setReversing(null); setRevReason(""); setRevDate(""); refresh() },
    onError: e => setError(errorOf(e)),
  })
  const discard = useMutation({
    mutationFn: async (id: string) => unwrap(await apiClient.post(`${base}/journal-entries/${id}/discard`, discardBody(discardWhy))),
    onSuccess: (_r, id) => { setError(null); setNote(discardedMessage(numberOf(id))); setDiscarding(null); setDiscardWhy(""); setOpen(null); refresh() },
    onError: e => setError(errorOf(e)),
  })
  const numberOf = (id: string) => journals.find(j => j.id === id)?.entryNumber ?? null
  const setLine = (i: number, k: string, v: string) => setLines(ls => ls.map((l, j) => (j === i ? { ...l, [k]: v } : l)))
  const problem = journalProblem(date, lines)
  const submitGuard = useSubmitGuard(problem)
  const totals = journalTotals(lines)
  const nameOf = (id: string) => { const a = accounts.find(x => x.id === id); return a ? `${a.accountCode} ${a.accountName}` : "—" }
  return (
    <div>
      {(check?.journalsWithNegativeLines ?? 0) > 0 && (
        <div role="alert" style={{ ...card, ...danger }}>
          {check?.journalsWithNegativeLines} {check?.journalsWithNegativeLines === 1 ? "journal has" : "journals have"} a negative amount on a line ({(check?.entryNumbers ?? []).join(", ")}). New journals no longer allow this. Reverse each one and enter the correct journal.
        </div>
      )}
      {canManage && (
        <div style={card}>
          <h3 style={{ marginTop: 0 }}>{editing ? `Edit draft ${numberOf(editing) ?? ""}` : "New journal"}</h3>
          {editing && <p style={muted}>You are changing a draft in place. The number stays the same and the change is recorded. Nothing is posted until you post it.</p>}
          <div style={{ display: "flex", gap: 8, flexWrap: "wrap", marginBottom: 8 }}>
            <input aria-label="Journal date" type="date" value={date} onChange={e => setDate(e.target.value)} style={field} />
            <input aria-label="Journal description" placeholder="Description" value={description} onChange={e => setDescription(e.target.value)} style={{ ...field, width: 280 }} />
            <input aria-label="Journal reference" placeholder="Reference" value={reference} onChange={e => setReference(e.target.value)} style={{ ...field, width: 140 }} />
          </div>
          <table style={{ borderCollapse: "collapse", fontSize: 12 }}>
            <thead><tr><th style={th}>Account</th><th style={th}>Note</th><th style={{ ...th, ...right }}>Debit</th><th style={{ ...th, ...right }}>Credit</th></tr></thead>
            <tbody>{lines.map((l, i) => (
              <tr key={i}>
                <td style={td}><select aria-label={`Line ${i + 1} account`} value={l.accountId} onChange={e => setLine(i, "accountId", e.target.value)} style={{ ...field, minWidth: 220 }}>
                  <option value="">Choose…</option>{accounts.map(a => <option key={a.id} value={a.id}>{a.accountCode} {a.accountName}</option>)}</select></td>
                <td style={td}><input aria-label={`Line ${i + 1} note`} value={l.description} onChange={e => setLine(i, "description", e.target.value)} style={{ ...field, width: 160 }} /></td>
                <td style={td}><input aria-label={`Line ${i + 1} debit`} value={l.debit} onChange={e => setLine(i, "debit", e.target.value)} style={{ ...field, width: 100, textAlign: "right" }} /></td>
                <td style={td}><input aria-label={`Line ${i + 1} credit`} value={l.credit} onChange={e => setLine(i, "credit", e.target.value)} style={{ ...field, width: 100, textAlign: "right" }} /></td>
              </tr>))}
              <tr><td style={td}><button style={btn} onClick={() => setLines(ls => [...ls, emptyLine()])}>Add line</button></td><td style={{ ...td, ...right }}><b>Totals</b></td>
                <td style={{ ...td, ...right }}>{money(totals.debit)}</td><td style={{ ...td, ...right }}>{money(totals.credit)}</td></tr>
            </tbody>
          </table>
          <div style={{ marginTop: 8, display: "flex", gap: 10, alignItems: "center" }}>
            {editing
              ? <><button style={primary} disabled={update.isPending} onClick={submitGuard.guard(() => update.mutate(editing))}>Save changes</button>
                  <button style={btn} onClick={resetForm}>Cancel edit</button></>
              : <button style={primary} disabled={create.isPending} onClick={submitGuard.guard(() => create.mutate())}>Save as draft</button>}
            {submitGuard.shown && <span role="alert" style={danger}>{submitGuard.shown}</span>}
            {problem && lines.some(l => l.accountId || l.debit || l.credit) && <span style={muted}>{problem}</span>}
          </div>
        </div>
      )}
      {error && <div role="alert" style={{ ...danger, marginBottom: 8 }}>{error}</div>}
      {note && <div role="status" style={card}>{note}</div>}
      {asking && (
        <div style={card}>
          <b>You prepared this journal.</b> <span style={muted}>Your practice asks for a second person to post journals. If you are the only person, say why you are posting it yourself; the reason is kept with the journal.</span>
          <div style={{ display: "flex", gap: 8, marginTop: 8, flexWrap: "wrap", alignItems: "center" }}>
            <input aria-label="Why you are posting your own journal" value={reason} onChange={e => setReason(e.target.value)} placeholder={`At least ${MIN_SELF_POST_REASON} characters`} style={{ ...field, width: 340 }} />
            <button style={primary} disabled={!!selfPostReasonProblem(reason) || post.isPending} onClick={() => post.mutate({ id: asking, why: reason })}>Post journal</button>
            <button style={btn} onClick={() => { setAsking(null); setReason("") }}>Cancel</button>
          </div>
        </div>
      )}
      {discarding && (
        <div style={card}>
          <b>Delete draft {numberOf(discarding) ?? ""}</b> <span style={muted}>Only drafts can be deleted. Nothing has been posted, so no figures change. If a bank line is matched to it, remove that match first. A posted journal is reversed instead.</span>
          <input aria-label="Why delete (optional)" value={discardWhy} onChange={e => setDiscardWhy(e.target.value)} placeholder="Why (optional)" style={{ ...field, width: "100%", marginTop: 6 }} />
          <div style={{ display: "flex", gap: 8, marginTop: 8 }}>
            <button style={primary} disabled={discard.isPending} onClick={() => discard.mutate(discarding)}>Delete draft journal</button>
            <button style={btn} onClick={() => { setDiscarding(null); setDiscardWhy("") }}>Cancel</button>
          </div>
        </div>
      )}
      {reversing && (
        <div style={card}>
          <b>Reverse {numberOf(reversing) ?? "this journal"}</b> <span style={muted}>A new posted journal swaps every debit and credit. Nothing is edited or deleted, and the two are linked. If a bank line is matched to this journal, remove that match first.</span>
          <div style={{ display: "flex", gap: 8, marginTop: 8, flexWrap: "wrap", alignItems: "center" }}>
            <input aria-label="Why it is being reversed" value={revReason} onChange={e => setRevReason(e.target.value)} placeholder="Why (at least 10 characters)" style={{ ...field, width: 340 }} />
            <label style={muted}>Reversal date (blank = the journal's own date) <input aria-label="Reversal date" type="date" value={revDate} onChange={e => setRevDate(e.target.value)} style={field} /></label>
            <button style={primary} disabled={!!correctionReasonProblem(revReason) || reverse.isPending} onClick={() => reverse.mutate(reversing)}>Reverse journal</button>
            <button style={btn} onClick={() => { setReversing(null); setRevReason(""); setRevDate("") }}>Cancel</button>
          </div>
        </div>
      )}
      <div style={card}>
        {journals.length === 0 && <p style={muted}>No journals yet.</p>}
        {journals.length > 0 && (
          <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12 }}>
            <thead><tr><th style={th}>No.</th><th style={th}>Date</th><th style={th}>Description</th><th style={{ ...th, ...right }}>Amount</th><th style={th}>Status</th><th /></tr></thead>
            <tbody>{journals.map(j => (
              <Fragment key={j.id}>
                <tr style={{ borderTop: "1px solid var(--hf-border)" }}>
                  <td style={{ ...td, fontFamily: "monospace" }}>{j.entryNumber}</td><td style={td}>{dateText(j.entryDate)}</td><td style={td}>{j.description || j.reference || "—"}</td>
                  <td style={{ ...td, ...right }}>{money(j.totalDebit)}</td><td style={td}>{j.status === "POSTED" ? "Posted" : "Draft"}{reversalNote(j, numberOf) && <div style={muted}>{reversalNote(j, numberOf)}</div>}</td>
                  <td style={{ ...td, ...right }}><button style={btn} onClick={() => setOpen(open === j.id ? null : j.id)}>{open === j.id ? "Hide" : "Lines"}</button>{" "}
                    {canPost && j.status !== "POSTED" && <button style={primary} disabled={post.isPending} onClick={() => post.mutate({ id: j.id })}>Post</button>}
                    {canManage && canEdit(j) && <button style={btn} onClick={() => startEdit(j)}>Edit</button>}{" "}
                    {canManage && canDiscard(j) && <button style={btn} onClick={() => { setDiscarding(j.id); setNote(null); setError(null) }}>Delete draft</button>}{" "}
                    {canPost && canReverse(j) && <button style={btn} onClick={() => { setReversing(j.id); setNote(null); setError(null) }}>Reverse</button>}</td>
                </tr>
                {open === j.id && j.lines.map(l => (
                  <tr key={l.id} style={{ background: "var(--hf-surface-2, transparent)" }}>
                    <td /><td colSpan={2} style={td}>{nameOf(l.accountId)}{l.description ? ` — ${l.description}` : ""}</td>
                    <td style={{ ...td, ...right }}>{l.debitAmount ? `Dr ${money(l.debitAmount)}` : `Cr ${money(l.creditAmount)}`}</td><td colSpan={2} />
                  </tr>))}
              </Fragment>))}</tbody>
          </table>
        )}
      </div>
    </div>
  )
}
