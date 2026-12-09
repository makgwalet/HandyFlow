// Client take-on: paste or upload a trial balance, check it against the client's chart, and save it as one draft journal.
import { useState } from "react"
import { useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorOf, money, unwrap } from "./bookkeeping.logic"
import { isReady, openingBody, parseTrialBalance, type Preview } from "./opening.logic"
import ClientScope from "./ClientScope"
import { btn, card, danger, field, muted, primary, right, td, th } from "./ui"

export default function OpeningBalancesTab() { return <ClientScope>{id => <Opening clientId={id} />}</ClientScope> }

function Opening({ clientId }: { clientId: string }) {
  const qc = useQueryClient()
  const base = `/api/v1/bookkeeping/clients/${clientId}/opening-balances`
  const [text, setText] = useState(""), [date, setDate] = useState(""), [description, setDescription] = useState("")
  const [preview, setPreview] = useState<Preview | null>(null), [readProblems, setReadProblems] = useState<string[]>([])
  const [error, setError] = useState<string | null>(null), [saved, setSaved] = useState<string | null>(null)
  const edited = () => { setPreview(null); setSaved(null); setError(null) }
  const body = () => openingBody(date, description, parseTrialBalance(text).rows)

  const check = useMutation({
    mutationFn: async () => {
      const parsed = parseTrialBalance(text)
      setReadProblems(parsed.problems)
      if (parsed.problems.length > 0) return null
      return unwrap(await apiClient.post(`${base}/preview`, body())) as Preview
    },
    onSuccess: p => { setPreview(p); setError(null) }, onError: e => setError(errorOf(e)),
  })
  const save = useMutation({
    mutationFn: async () => unwrap(await apiClient.post(base, body())) as { entryNumber?: string },
    onSuccess: j => { setSaved(j?.entryNumber ?? "the new journal"); setPreview(null); setText(""); setError(null); qc.invalidateQueries({ queryKey: ["bk-journals"] }) },
    onError: e => setError(errorOf(e)),
  })
  const noDate = date === ""
  const ready = isReady(preview) && !noDate
  const readFile = async (f: File | undefined) => { if (f) { setText(await f.text()); edited() } }

  return (
    <div>
      <p style={muted}>Take a client on from their trial balance as at a date. Account codes must already be on the client's chart. Nothing is balanced for you: if debits and credits differ, it says by how much and will not save. It is saved as a <b>draft journal</b> that still has to be posted under Journals.</p>
      {saved && <div role="status" style={card}>Saved as draft journal {saved}. Open Journals to check and post it.</div>}
      <div style={card}>
        <div style={{ display: "flex", gap: 10, flexWrap: "wrap", marginBottom: 8 }}>
          <label style={muted}>As at date <input aria-label="As at date" type="date" value={date} onChange={e => { setDate(e.target.value); edited() }} style={field} /></label>
          <label style={{ ...muted, flex: 1, minWidth: 220 }}>Description (optional) <input aria-label="Description" value={description} onChange={e => setDescription(e.target.value)} placeholder="Opening balances as at …" style={{ ...field, width: "100%" }} /></label>
          <label style={muted}>Upload CSV <input aria-label="Upload trial balance" type="file" accept=".csv,.txt,.tsv" onChange={e => readFile(e.target.files?.[0])} /></label>
        </div>
        <textarea aria-label="Trial balance" value={text} onChange={e => { setText(e.target.value); edited() }} rows={9}
          placeholder={"Paste rows from Excel or a CSV, for example:\nCode,Name,Debit,Credit\n1000,Bank,15000.00,\n2000,Creditors,,15000.00\n\nOr two columns, code and balance (negative = credit)."}
          style={{ ...field, width: "100%", fontFamily: "monospace" }} />
        <div style={{ display: "flex", gap: 8, marginTop: 8, alignItems: "center" }}>
          <button style={btn} disabled={check.isPending || text.trim() === ""} onClick={() => check.mutate()}>Check</button>
          <button style={primary} disabled={!ready || save.isPending} onClick={() => save.mutate()}>Save as draft journal</button>
          {noDate && text.trim() !== "" && <span style={muted}>Choose the as-at date to save.</span>}
        </div>
        {error && <p role="alert" style={danger}>{error}</p>}
        {readProblems.length > 0 && <ul role="alert" style={danger}>{readProblems.map((p, i) => <li key={i}>{p}</li>)}</ul>}
      </div>
      {preview && (
        <div style={card}>
          {preview.alreadyExists && <p role="alert" style={danger}>This client already has an opening balances journal. Delete that draft before making another.</p>}
          {preview.result.problems.length > 0 && <ul role="alert" style={danger}>{preview.result.problems.map((p, i) => <li key={i}>{p}</li>)}</ul>}
          {preview.result.lines.length > 0 && (
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12 }}>
              <thead><tr><th style={th}>Account code</th><th style={{ ...th, ...right }}>Debit</th><th style={{ ...th, ...right }}>Credit</th></tr></thead>
              <tbody>
                {preview.result.lines.map(l => <tr key={l.code} style={{ borderTop: "1px solid var(--hf-border)" }}><td style={td}>{l.code}</td><td style={{ ...td, ...right }}>{l.debit ? money(l.debit) : "—"}</td><td style={{ ...td, ...right }}>{l.credit ? money(l.credit) : "—"}</td></tr>)}
                <tr style={{ borderTop: "2px solid var(--hf-border)" }}><td style={td}><b>Total</b></td><td style={{ ...td, ...right, fontWeight: 700 }}>{money(preview.result.totalDebit)}</td><td style={{ ...td, ...right, fontWeight: 700 }}>{money(preview.result.totalCredit)}</td></tr>
              </tbody>
            </table>
          )}
          {ready && <p style={muted}>Balanced{preview.result.zeroRowsSkipped > 0 ? `, ${preview.result.zeroRowsSkipped} zero ${preview.result.zeroRowsSkipped === 1 ? "row" : "rows"} left out` : ""}. Ready to save as a draft journal.</p>}
        </div>
      )}
    </div>
  )
}
