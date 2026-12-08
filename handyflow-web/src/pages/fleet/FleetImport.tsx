// src/pages/fleet/FleetImport.tsx
//
// Bring vehicles or drivers in from a spreadsheet. Choose a CSV; the screen reads it and says what it could not. "Check file" sends it with
// dryRun (nothing is created) and "Import" does it for real. The server checks every row again. Anything already on file is skipped, never changed.
import { useState } from "react"
import { Download, Upload } from "lucide-react"
import { useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorMessage, unwrapOne } from "./apiShape"
import { useFleetCan } from "./useFleetCan"
import {
  doneMessage, importButtonLabel, importPath, kindLabel, optionalLabels, readCsv, requiredLabels, resultSummary, rowsNeedingAttention, templateCsv,
  templateFileName, type ImportKind, type ImportResult, type ReadFile,
} from "./fleetImport.logic"

const btnGhost: React.CSSProperties = { padding: "7px 14px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text)", fontWeight: 600, fontSize: 12.5, cursor: "pointer" }
const btnPrimary: React.CSSProperties = { padding: "7px 14px", borderRadius: 8, border: "none", background: "var(--hf-brand)", color: "var(--hf-on-brand, #fff)", fontWeight: 700, fontSize: 12.5, cursor: "pointer" }

export default function FleetImport() {
  const qc = useQueryClient()
  const canVehicles = useFleetCan("vehicle"), canDrivers = useFleetCan("driver")
  const [kind, setKind] = useState<ImportKind>("vehicles")
  const [fileName, setFileName] = useState(""), [read, setRead] = useState<ReadFile | null>(null)
  const [result, setResult] = useState<ImportResult | null>(null), [done, setDone] = useState<string | null>(null), [error, setError] = useState<string | null>(null)

  const allowed = kind === "vehicles" ? canVehicles : canDrivers
  const reset = () => { setFileName(""); setRead(null); setResult(null); setDone(null); setError(null) }

  const send = useMutation({
    mutationFn: async (v: { rows: Record<string, string>[]; dryRun: boolean }) => unwrapOne<ImportResult>(await apiClient.post(importPath(kind), v)),
    onSuccess: (r, v) => {
      setError(null)
      if (v.dryRun) { setResult(r); setDone(null); return }
      setDone(doneMessage(kind, r)); setResult(null); setRead(null); setFileName("")
      qc.invalidateQueries({ queryKey: ["fleet"] }); qc.invalidateQueries({ queryKey: ["fleet-vehicles"] }); qc.invalidateQueries({ queryKey: ["fleet-drivers"] })
    },
    onError: e => setError(errorMessage(e, "Could not import. Try again.")),
  })

  const choose = async (file: File | undefined) => {
    setResult(null); setDone(null); setError(null)
    if (!file) { setRead(null); setFileName(""); return }
    setFileName(file.name)
    setRead(readCsv(kind, await file.text()))
  }

  const downloadTemplate = () => {
    const url = URL.createObjectURL(new Blob([templateCsv(kind)], { type: "text/csv" }))
    const a = document.createElement("a")
    a.href = url; a.download = templateFileName(kind); a.click()
    URL.revokeObjectURL(url)
  }

  const canCheck = allowed && !!read && read.problems.length === 0 && read.rows.length > 0
  const label = importButtonLabel(kind, result)
  const attention = result ? rowsNeedingAttention(result) : []
  const noun = kind === "vehicles" ? "vehicles" : "drivers"

  return (
    <div style={{ maxWidth: 820 }}>
      <h2 style={{ fontSize: 18, margin: "0 0 4px" }}>Import from a spreadsheet</h2>
      <p style={{ fontSize: 12.5, color: "var(--hf-text-muted)", margin: "0 0 12px" }}>
        Starting from Excel? Save the sheet as CSV and bring it in here. Nothing is created until you press Import, and anything already on file is skipped, never changed.
      </p>
      <div role="radiogroup" aria-label="What to import" style={{ display: "flex", gap: 8, marginBottom: 12 }}>
        {(["vehicles", "drivers"] as ImportKind[]).map(k => (
          <button key={k} type="button" role="radio" aria-checked={kind === k} onClick={() => { setKind(k); reset() }}
            style={{ ...btnGhost, ...(kind === k ? { background: "var(--hf-brand)", color: "var(--hf-on-brand, #fff)", border: "1px solid var(--hf-brand)" } : {}) }}>{kindLabel(k)}</button>
        ))}
      </div>
      <div style={{ background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 16 }}>
        <p style={{ fontSize: 12.5, color: "var(--hf-text-muted)", margin: "0 0 10px" }}>
          Needed columns: {requiredLabels(kind).join(", ")}. Optional: {optionalLabels(kind).join(", ")}. Dates as 2027-03-31 or 31/03/2027. Up to 500 {noun} at a time.
        </p>
        {!allowed && <p role="note" style={{ fontSize: 12.5, color: "var(--hf-warning-text)", margin: "0 0 10px" }}>You can look at this screen, but importing {noun} needs permission to manage {noun}.</p>}
        <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center", marginBottom: 10 }}>
          <label style={{ ...btnGhost, display: "inline-flex", alignItems: "center", cursor: allowed ? "pointer" : "not-allowed", opacity: allowed ? 1 : 0.6 }}>
            <Upload size={13} style={{ marginRight: 5 }} />Choose CSV file
            <input type="file" accept=".csv,.txt,text/csv" disabled={!allowed} onChange={e => void choose(e.target.files?.[0])} style={{ display: "none" }} aria-label="CSV file" />
          </label>
          <button type="button" onClick={downloadTemplate} style={btnGhost}><Download size={13} style={{ marginRight: 5, verticalAlign: -2 }} />Download template</button>
          {fileName && <span style={{ fontSize: 12.5, color: "var(--hf-text-muted)" }}>{fileName}{read && read.problems.length === 0 ? ` · ${read.rows.length} rows` : ""}</span>}
        </div>

        {read && read.problems.map(p => <p key={p} role="alert" style={{ fontSize: 12.5, color: "var(--hf-danger-text)", margin: "0 0 6px" }}>{p}</p>)}
        {read && read.ignored.length > 0 && <p style={{ fontSize: 12, color: "var(--hf-text-faint)", margin: "0 0 6px" }}>Not used: {read.ignored.join(", ")}.</p>}

        {result && (
          <div style={{ marginBottom: 10 }}>
            <p role="status" style={{ fontSize: 13, fontWeight: 700, margin: "0 0 6px" }}>{resultSummary(result)}</p>
            {attention.length > 0 && (
              <div style={{ border: "1px solid var(--hf-border)", borderRadius: 8, overflow: "hidden", maxHeight: 260, overflowY: "auto", background: "var(--hf-surface)" }}>
                {attention.map((r, i) => (
                  <div key={r.line} style={{ display: "flex", gap: 10, padding: "6px 10px", fontSize: 12.5, borderTop: i === 0 ? "none" : "1px solid var(--hf-border-subtle)" }}>
                    <span style={{ width: 54, color: "var(--hf-text-faint)", flexShrink: 0 }}>Row {r.line}</span>
                    <span style={{ width: 130, fontWeight: 600, flexShrink: 0, overflow: "hidden", textOverflow: "ellipsis" }}>{r.key || "(blank)"}</span>
                    <span style={{ color: r.status === "ERROR" ? "var(--hf-danger-text)" : "var(--hf-warning-text)" }}>{r.message}</span>
                  </div>
                ))}
              </div>
            )}
          </div>
        )}
        {done && <p role="status" style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-success-text-strong)", margin: "0 0 10px" }}>{done}</p>}
        {error && <p role="alert" style={{ fontSize: 12.5, color: "var(--hf-danger-text)", margin: "0 0 10px" }}>{error}</p>}

        <div style={{ display: "flex", gap: 8 }}>
          <button type="button" disabled={!canCheck || send.isPending} onClick={() => read && send.mutate({ rows: read.rows, dryRun: true })}
            style={{ ...(label ? btnGhost : btnPrimary), opacity: !canCheck || send.isPending ? 0.6 : 1 }}>
            {send.isPending && send.variables?.dryRun ? "Checking…" : result ? "Check again" : "Check file"}
          </button>
          {label && read && (
            <button type="button" disabled={send.isPending} onClick={() => send.mutate({ rows: read.rows, dryRun: false })} style={{ ...btnPrimary, opacity: send.isPending ? 0.6 : 1 }}>
              {send.isPending && !send.variables?.dryRun ? "Importing…" : label}
            </button>
          )}
        </div>
      </div>
    </div>
  )
}
