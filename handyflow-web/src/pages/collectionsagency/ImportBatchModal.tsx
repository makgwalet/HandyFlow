// Import a debtor portfolio from a spreadsheet saved as CSV: check it, reconcile it with the client's cover note, then place it.
import { useState } from "react"
import { useMutation, useQueryClient } from "@tanstack/react-query"
import { X } from "lucide-react"
import { apiClient } from "../../api/client"
import { CA_ACCENT } from "./constants"
import { parseImport, statedProblem, toStated } from "./import.logic"

const inputStyle: React.CSSProperties = { width: "100%", padding: "8px 11px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, boxSizing: "border-box", fontFamily: "inherit" }
const labelStyle: React.CSSProperties = { fontSize: 11.5, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 4, display: "block" }
const fmtMoney = (n: number) => new Intl.NumberFormat("en-ZA", { style: "currency", currency: "ZAR" }).format(n ?? 0)

interface Problem { row: number; severity: "ERROR" | "WARNING"; message: string }
interface CheckResult { count: number; total: number; statedCount: number | null; statedTotal: number | null; countMatches: boolean | null; totalMatches: boolean | null; problems: Problem[]; canPlace: boolean }
const unwrap = (r: any) => r.data?.data ?? r.data

export default function ImportBatchModal({ clientId, onClose }: { clientId: string; onClose: () => void }) {
  const qc = useQueryClient()
  const base = `/api/v1/collections-agency/clients/${clientId}/placement-batches`
  const [text, setText] = useState("")
  const [batchReference, setBatchReference] = useState("")
  const [placedDate, setPlacedDate] = useState(new Date().toISOString().slice(0, 10))
  const [statedCount, setStatedCount] = useState("")
  const [statedTotal, setStatedTotal] = useState("")
  const [result, setResult] = useState<CheckResult | null>(null)
  const [error, setError] = useState<string | null>(null)

  const parsed = parseImport(text)
  const statedErr = statedProblem(statedCount, statedTotal)
  const stated = toStated(statedCount, statedTotal)
  const readable = text.trim() !== "" && parsed.missingRequired.length === 0 && parsed.lines.length > 0 && parsed.rowNotes.length === 0

  const payloadLines = parsed.lines.map(l => ({ ...l, originalCreditorName: l.originalCreditorName || null, debtorIdNumber: l.debtorIdNumber || null }))
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Something went wrong. Please try again.")

  const check = useMutation({
    mutationFn: async () => unwrap(await apiClient.post(`${base}/preview`, { lines: payloadLines, ...stated })) as CheckResult,
    onSuccess: r => { setError(null); setResult(r) }, onError: fail,
  })
  const place = useMutation({
    mutationFn: async () => apiClient.post(base, { batchReference: batchReference || null, placedDate, lines: payloadLines, notes: null, ...stated, verify: true }),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ["ca-batches", clientId] }); onClose() }, onError: fail,
  })
  const onFile = async (f?: File) => { if (f) { setText(await f.text()); setResult(null) } }
  const errors = result?.problems.filter(p => p.severity === "ERROR") ?? []
  const warnings = result?.problems.filter(p => p.severity === "WARNING") ?? []

  return (
    <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.45)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 300 }} onClick={onClose}>
      <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 26, width: 760, maxHeight: "90vh", overflowY: "auto" }} onClick={e => e.stopPropagation()}>
        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 14 }}>
          <h3 style={{ fontSize: 16, fontWeight: 700, margin: 0 }}>Import a portfolio from a spreadsheet</h3>
          <button aria-label="Close" onClick={onClose} style={{ background: "none", border: "none", cursor: "pointer" }}><X size={18} /></button>
        </div>
        <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "0 0 12px" }}>Save the client's spreadsheet as CSV, then choose the file or paste it below. The first row must name the columns, for example Account Number, Debtor Name, Amount, Cell, Email.</p>

        <input aria-label="CSV file" type="file" accept=".csv,text/csv,text/plain" onChange={e => onFile(e.target.files?.[0])} style={{ marginBottom: 10 }} />
        <label style={labelStyle} htmlFor="imp-text">Or paste the rows</label>
        <textarea id="imp-text" rows={6} style={{ ...inputStyle, fontFamily: "monospace", fontSize: 12, marginBottom: 10 }} value={text} onChange={e => { setText(e.target.value); setResult(null) }} />

        {text.trim() !== "" && (
          <div style={{ fontSize: 12.5, marginBottom: 12 }}>
            <p style={{ margin: "0 0 2px" }}>{parsed.lines.length} row{parsed.lines.length === 1 ? "" : "s"} read.</p>
            {parsed.missingRequired.length > 0 && <p style={{ margin: "0 0 2px", color: "var(--hf-danger-text)" }}>Missing column: {parsed.missingRequired.join(", ")}.</p>}
            {parsed.unknownColumns.length > 0 && <p style={{ margin: "0 0 2px", color: "var(--hf-warning-text-deep)" }}>Ignored columns: {parsed.unknownColumns.join(", ")}.</p>}
            {parsed.rowNotes.slice(0, 10).map((n, i) => <p key={i} style={{ margin: "0 0 2px", color: "var(--hf-danger-text)" }}>Row {n.row}: {n.message}</p>)}
          </div>
        )}

        <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr 1fr 1fr", gap: 12, marginBottom: 14 }}>
          <div><label style={labelStyle} htmlFor="imp-ref">Batch reference</label><input id="imp-ref" style={inputStyle} value={batchReference} onChange={e => setBatchReference(e.target.value)} /></div>
          <div><label style={labelStyle} htmlFor="imp-date">Placed date</label><input id="imp-date" type="date" style={inputStyle} value={placedDate} onChange={e => setPlacedDate(e.target.value)} /></div>
          <div><label style={labelStyle} htmlFor="imp-count">Accounts, per client's note</label><input id="imp-count" style={inputStyle} value={statedCount} onChange={e => { setStatedCount(e.target.value); setResult(null) }} /></div>
          <div><label style={labelStyle} htmlFor="imp-total">Total, per client's note</label><input id="imp-total" style={inputStyle} value={statedTotal} onChange={e => { setStatedTotal(e.target.value); setResult(null) }} /></div>
        </div>
        {statedErr && <p style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>{statedErr}</p>}

        {result && (
          <div style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 14, marginBottom: 12 }}>
            <p style={{ fontSize: 13, fontWeight: 700, margin: "0 0 6px" }}>{result.count} accounts, {fmtMoney(result.total)}</p>
            {result.countMatches === true && <p style={{ fontSize: 12.5, margin: "0 0 2px", color: "var(--hf-success-text)" }}>The number of accounts matches the client's note.</p>}
            {result.countMatches === false && <p style={{ fontSize: 12.5, margin: "0 0 2px", color: "var(--hf-danger-text)" }}>The file has {result.count} accounts but the client's note says {result.statedCount}.</p>}
            {result.totalMatches === true && <p style={{ fontSize: 12.5, margin: "0 0 2px", color: "var(--hf-success-text)" }}>The total matches the client's note.</p>}
            {result.totalMatches === false && <p style={{ fontSize: 12.5, margin: "0 0 2px", color: "var(--hf-danger-text)" }}>The file totals {fmtMoney(result.total)} but the client's note says {fmtMoney(result.statedTotal ?? 0)}.</p>}
            {errors.slice(0, 25).map((p, i) => <p key={i} style={{ fontSize: 12.5, margin: "2px 0", color: "var(--hf-danger-text)" }}>Row {p.row}: {p.message}</p>)}
            {errors.length > 25 && <p style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>…and {errors.length - 25} more problems.</p>}
            {warnings.length > 0 && <p style={{ fontSize: 12.5, margin: "6px 0 0", color: "var(--hf-warning-text-deep)" }}>{warnings.length} thing{warnings.length === 1 ? "" : "s"} worth a look, for example row {warnings[0].row}: {warnings[0].message}</p>}
            {result.canPlace && <p style={{ fontSize: 12.5, margin: "6px 0 0", fontWeight: 600 }}>No problems stop this batch from being placed.</p>}
          </div>
        )}
        {error && <p style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</p>}

        <div style={{ display: "flex", justifyContent: "flex-end", gap: 10, marginTop: 14 }}>
          <button onClick={onClose} style={{ padding: "9px 16px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 13, cursor: "pointer" }}>Cancel</button>
          <button onClick={() => check.mutate()} disabled={!readable || !!statedErr || check.isPending}
            style={{ padding: "9px 16px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 13, cursor: readable && !statedErr ? "pointer" : "not-allowed" }}>{check.isPending ? "Checking…" : "Check the file"}</button>
          <button onClick={() => place.mutate()} disabled={!result?.canPlace || place.isPending}
            style={{ padding: "9px 18px", borderRadius: 8, border: "none", background: result?.canPlace ? CA_ACCENT : "var(--hf-border-strong)", color: "var(--hf-text-on-solid)", fontSize: 13, fontWeight: 600, cursor: result?.canPlace ? "pointer" : "not-allowed" }}>
            {place.isPending ? "Placing…" : `Place ${result?.count ?? ""} accounts`.replace("  ", " ")}</button>
        </div>
      </div>
    </div>
  )
}
