// Adds the lines of an insurer's CSV statement. Staff choose the columns and see the lines first; a person matches them afterwards.
import { useMemo, useState } from "react"
import { useMutation } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, ErrorLine, muted, td, th } from "../projects/tabs/pmKit"
import { Pick, money } from "../insurance/parts"
import { BASE } from "./lookups"
import { NO_COLUMN, buildLines, guessColumns, parseCsv, uploadProblem, type Mapping } from "./statementCsv.logic"

export default function StatementUpload({ statementId, onClose, onDone }: { statementId: string; onClose: () => void; onDone: () => void }) {
  const [rows, setRows] = useState<string[][] | null>(null), [fileName, setFileName] = useState("")
  const [hasHeader, setHasHeader] = useState(true)
  const [map, setMap] = useState<Mapping>({ policy: NO_COLUMN, description: NO_COLUMN, amount: NO_COLUMN })
  const [err, setErr] = useState("")
  const built = useMemo(() => (rows ? buildLines(rows, map, hasHeader) : null), [rows, map, hasHeader])
  const problem = built ? uploadProblem(map, built) : "Choose a file"
  const send = useMutation({
    mutationFn: async () => (await apiClient.post(`${BASE}/statements/${statementId}/lines/bulk`, { lines: built!.lines })).data,
    onSuccess: () => { toast.success(`${built!.lines.length} lines added. Now match them to the expected commission`); onDone(); onClose() },
    onError: async (e: unknown) => setErr(await errorText(e, "The lines were not added")),
  })

  async function choose(file: File | undefined) {
    setErr("")
    if (!file) return
    try {
      const parsed = parseCsv(await file.text())
      if (parsed.length === 0) { setRows(null); setErr("That file is empty"); return }
      setFileName(file.name); setRows(parsed); setMap(guessColumns(parsed[0]))
    } catch { setRows(null); setErr("That file could not be read") }
  }

  const width = rows ? Math.max(...rows.slice(0, 20).map(r => r.length)) : 0
  const columns: (readonly [string, string])[] = Array.from({ length: width }, (_, i) => [String(i), hasHeader && rows?.[0]?.[i]?.trim() ? rows[0][i].trim() : `Column ${i + 1}`] as const)
  const pickCol = (key: keyof Mapping, label: string, blank: string) => (
    <Pick label={label} value={map[key] === NO_COLUMN ? "" : String(map[key])} blank={blank} options={columns}
      onChange={v => setMap({ ...map, [key]: v === "" ? NO_COLUMN : Number(v) })} />)

  return (
    <Dialog title="Add lines from a CSV file" onClose={onClose} width={720}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || send.isPending} onClick={() => { setErr(""); send.mutate() }}>
        {built ? `Add ${built.lines.length} lines` : "Add lines"}</Btn></>}>
      <input type="file" accept=".csv,text/csv,text/plain" aria-label="Statement file" onChange={e => choose(e.target.files?.[0])} />
      <div style={{ ...muted, margin: "6px 0 10px" }}>Save the insurer's statement as a CSV file first. The file stays in your browser; only the lines you confirm here are sent. The lines come in unmatched.</div>
      {rows && built && (<>
        <div style={{ display: "flex", gap: 12, flexWrap: "wrap", alignItems: "flex-end" }}>
          {pickCol("policy", "Policy number column", "None")}
          {pickCol("description", "Description column", "None")}
          {pickCol("amount", "Amount column", "Choose…")}
          <label style={{ display: "flex", gap: 6, alignItems: "center" }}>
            <input type="checkbox" checked={hasHeader} onChange={e => setHasHeader(e.target.checked)} /> First row is headings
          </label>
        </div>
        <div style={{ margin: "10px 0 4px" }}><b>{fileName}</b> · {built.lines.length} lines can be added{built.skipped.length > 0 && <> · {built.skipped.length} rows left out</>}</div>
        {built.lines.length > 0 && (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Policy number</th><th style={th}>Description</th><th style={th}>Amount</th></tr></thead>
            <tbody>{built.lines.slice(0, 8).map((l, i) => <tr key={i}><td style={td}>{l.policyNumber ?? "—"}</td><td style={td}>{l.description ?? ""}</td><td style={td}>{money(l.amount)}</td></tr>)}</tbody>
          </table>)}
        {built.lines.length > 8 && <div style={muted}>…and {built.lines.length - 8} more lines</div>}
        {built.skipped.length > 0 && (
          <div style={{ marginTop: 8 }}>
            <div style={muted}>Rows left out (they are not added):</div>
            <ul style={{ margin: "4px 0 0 18px", padding: 0 }}>{built.skipped.slice(0, 10).map(s => <li key={s.row}>Row {s.row}: {s.reason}</li>)}</ul>
            {built.skipped.length > 10 && <div style={muted}>…and {built.skipped.length - 10} more</div>}
          </div>)}
        {problem && <div style={{ ...muted, marginTop: 8 }}>{problem}</div>}
      </>)}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}
