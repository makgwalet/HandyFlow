// Import employees from a CSV or Excel file: choose, check every row, then import the valid ones.
import { useState } from "react"
import { payrollBureauApi } from "../../api/payrollBureau.api"
import type { PayClient } from "../../types/payrollBureau.types"
import type { ImportPreview, ImportRow } from "../../types/payInputs.types"
import { Table, Empty, ErrorBox } from "./ui"
import { templateCsv } from "./importTemplate"
import { fmtD, fmtR, INK, MUTED, FAINT, btnPrimary, btnSecondary, rowStyle, cellStyle, card } from "./uiStyles"

const message = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback

function downloadTemplate() {
  const url = URL.createObjectURL(new Blob([templateCsv()], { type: "text/csv;charset=utf-8" }))
  const a = document.createElement("a"); a.href = url; a.download = "employee-import-template.csv"; a.click(); URL.revokeObjectURL(url)
}

const STATUS_TEXT: Record<ImportRow["status"], string> = { VALID: "Ready", DUPLICATE: "Skipped (duplicate)", ERROR: "Has problems", IMPORTED: "Imported" }
const STATUS_COLOUR: Record<ImportRow["status"], string> = { VALID: "var(--hf-success-text-strong)", DUPLICATE: FAINT, ERROR: "var(--hf-danger-text)", IMPORTED: "var(--hf-success-text-strong)" }

export function ImportEmployees({ client, onClose, onImported }: { client: PayClient; onClose: () => void; onImported: () => void }) {
  const [file, setFile] = useState<File | null>(null)
  const [preview, setPreview] = useState<ImportPreview | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")
  const [show, setShow] = useState<"ALL" | "PROBLEMS">("PROBLEMS")

  const check = async (f: File) => {
    setFile(f); setPreview(null); setError(""); setBusy(true)
    try { setPreview(await payrollBureauApi.importEmployees(client.id, f, false)) } catch (e) { setError(message(e, "Could not read that file")) } finally { setBusy(false) }
  }
  const commit = async () => {
    if (!file) return
    setBusy(true); setError("")
    try { const r = await payrollBureauApi.importEmployees(client.id, file, true); setPreview(r); onImported() } catch (e) { setError(message(e, "The import failed. Nothing was saved.")) } finally { setBusy(false) }
  }
  const blocked = preview && preview.missingColumns.length > 0
  const rows = preview ? (show === "ALL" ? preview.rows : preview.rows.filter(r => r.status !== "VALID" && r.status !== "IMPORTED" || r.warnings.length > 0)) : []

  return (
    <div style={{ ...card, marginBottom: 16 }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-start", gap: 12, flexWrap: "wrap" as const }}>
        <div>
          <h2 style={{ margin: 0, fontSize: 16, color: INK }}>Import employees for {client.tradingName}</h2>
          <p style={{ margin: "2px 0 0", fontSize: 12.5, color: MUTED }}>Use a .csv or .xlsx file with one employee per row. Every row is checked first and nothing is saved until you confirm. Employees whose ID number already exists are skipped.</p>
        </div>
        <div style={{ display: "flex", gap: 8 }}>
          <button style={btnSecondary} onClick={downloadTemplate}>Download template</button>
          <button style={btnSecondary} onClick={onClose}>Close</button>
        </div>
      </div>
      {!preview?.committed && (
        <div style={{ marginTop: 14 }}>
          <input aria-label="Employee file" type="file" accept=".csv,.xlsx,.txt" disabled={busy} onChange={e => { const f = e.target.files?.[0]; if (f) check(f) }} />
        </div>
      )}
      {busy && <p style={{ fontSize: 13, color: MUTED }}>Working…</p>}
      {error && <div style={{ marginTop: 10 }}><ErrorBox text={error} /></div>}
      {blocked && preview && <div style={{ marginTop: 10 }}><ErrorBox text={`The file is missing required columns: ${preview.missingColumns.join(", ")}. Download the template to see the column names.`} /></div>}
      {preview && !blocked && (
        <div style={{ marginTop: 14 }}>
          <p style={{ margin: "0 0 8px", fontSize: 13.5, color: INK, fontWeight: 600 }}>
            {preview.committed
              ? `${preview.imported} employee${preview.imported === 1 ? "" : "s"} imported. ${preview.duplicates} skipped as duplicates, ${preview.errors} skipped with problems.`
              : `${preview.total} row${preview.total === 1 ? "" : "s"}: ${preview.valid} ready, ${preview.duplicates} duplicate${preview.duplicates === 1 ? "" : "s"}, ${preview.errors} with problems.`}
          </p>
          {preview.ignoredColumns.length > 0 && <p style={{ margin: "0 0 8px", fontSize: 12.5, color: MUTED }}>Ignored columns: {preview.ignoredColumns.join(", ")}.</p>}
          <div style={{ display: "flex", gap: 12, alignItems: "center", marginBottom: 8 }}>
            <label style={{ fontSize: 12.5, color: MUTED }}><input type="checkbox" checked={show === "ALL"} onChange={e => setShow(e.target.checked ? "ALL" : "PROBLEMS")} /> Show every row</label>
          </div>
          {rows.length === 0 ? <Empty text={show === "PROBLEMS" ? "No problems found." : "No rows."} /> : (
            <Table headers={["Row", "Employee", "ID number", "Start", "Salary", "Result"]}>
              {rows.map(r => (
                <tr key={r.rowNumber} style={rowStyle}>
                  <td style={cellStyle}>{r.rowNumber}</td>
                  <td style={cellStyle}>{[r.firstName, r.lastName].filter(Boolean).join(" ") || <span style={{ color: FAINT }}>—</span>}{r.employeeNumber && <div style={{ fontSize: 11.5, color: FAINT }}>{r.employeeNumber}</div>}</td>
                  <td style={cellStyle}>{r.idNumber ?? <span style={{ color: FAINT }}>—</span>}</td>
                  <td style={cellStyle}>{r.startDate ? fmtD(r.startDate) : "—"}</td>
                  <td style={cellStyle}>{r.grossSalary == null ? "—" : fmtR(r.grossSalary)}</td>
                  <td style={cellStyle}>
                    <span style={{ color: STATUS_COLOUR[r.status], fontWeight: 700 }}>{STATUS_TEXT[r.status]}</span>
                    {r.problems.map((p, i) => <div key={`p${i}`} style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>{p}</div>)}
                    {r.warnings.map((w, i) => <div key={`w${i}`} style={{ fontSize: 12, color: FAINT }}>{w}</div>)}
                  </td>
                </tr>
              ))}
            </Table>
          )}
          {!preview.committed && (
            <div style={{ marginTop: 12, display: "flex", gap: 8, alignItems: "center" }}>
              <button style={btnPrimary} disabled={busy || preview.valid === 0} onClick={commit}>
                {preview.valid === 0 ? "Nothing to import" : `Import ${preview.valid} employee${preview.valid === 1 ? "" : "s"}`}
              </button>
              {preview.errors + preview.duplicates > 0 && preview.valid > 0 && <span style={{ fontSize: 12.5, color: MUTED }}>The other {preview.errors + preview.duplicates} will be skipped. Fix the file and import again to add them.</span>}
            </div>
          )}
        </div>
      )}
    </div>
  )
}
