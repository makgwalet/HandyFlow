import { Download } from 'lucide-react'
import { findTable, tableRows } from './htmlTable'
import { csvFileName, saveCsv, tableCsv } from './tableCsv'

/** Saves the table with this aria-label, as it is on the screen now, as a CSV file. */
export function TableExportButton({ tableLabel, fileBase }: { tableLabel: string; fileBase: string }) {
  const click = () => {
    const table = findTable(tableLabel)
    if (!table) return
    const { headers, rows } = tableRows(table)
    saveCsv(tableCsv(headers, rows), csvFileName(fileBase, new Date().toLocaleDateString('en-CA')))
  }
  return (
    <button type="button" onClick={click} aria-label={`Export ${tableLabel} as CSV`}
      style={{ display: 'inline-flex', alignItems: 'center', gap: 5, fontSize: 12.5, background: 'none', border: '1px solid var(--hf-border)', borderRadius: 8, padding: '4px 9px', cursor: 'pointer' }}>
      <Download size={12} /> CSV
    </button>
  )
}
