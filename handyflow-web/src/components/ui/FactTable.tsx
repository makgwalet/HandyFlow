// src/components/ui/FactTable.tsx — a few lines that are read, not worked with: a sum, a comparison. A list that grows is a DataGrid.
import type { ReactNode } from 'react'
import './ui.css'

export interface FactColumn { title: string; number?: boolean; /** Only read out. */ quiet?: boolean }

/** The first cell of a line is its heading. `strong` is for a total. */
export function FactTable({ caption, showCaption = true, columns, rows }: { caption: string; showCaption?: boolean; columns: FactColumn[]; rows: { key: string; cells: ReactNode[]; strong?: boolean }[] }) {
  return (
    <div className="hf-facts">
      <table>
        <caption className={showCaption ? undefined : 'hf-sr-only'}>{caption}</caption>
        <thead><tr>{columns.map(c => <th key={c.title} scope="col" className={c.number ? 'num' : undefined}>{c.quiet ? <span className="hf-sr-only">{c.title}</span> : c.title}</th>)}</tr></thead>
        <tbody>{rows.map(r => <tr key={r.key} className={r.strong ? 'strong' : undefined}>{r.cells.map((cell, i) => i === 0 ? <th key={i} scope="row">{cell}</th> : <td key={i} className={columns[i]?.number ? 'num' : undefined}>{cell}</td>)}</tr>)}</tbody>
      </table>
    </div>
  )
}
