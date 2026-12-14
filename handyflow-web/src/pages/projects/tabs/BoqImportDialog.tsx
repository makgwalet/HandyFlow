// src/pages/projects/tabs/BoqImportDialog.tsx
// Import a bill of quantities as contract lines: paste from Excel or choose a CSV file, check what was read, then import.
import { useState } from 'react'
import { apiClient } from '../../../api/client'
import { toast } from '../../../store/toast.store'
import { Btn, Dialog, ErrorLine, money, muted, one, td, th, fail, inp } from './pmKit'

interface Row { sourceLine: number; description: string; amount: number }
interface Result { rows: Row[]; problems: string[]; skippedHeadings: number; total: number; imported: boolean }

export function BoqImportDialog({ projectId, onClose, onImported }: { projectId: string; onClose: () => void; onImported: () => void }) {
  const [text, setText] = useState('')
  const [res, setRes] = useState<Result | null>(null)
  const [err, setErr] = useState('')
  const [busy, setBusy] = useState(false)
  const url = `/api/v1/projects/${projectId}/contract-lines/import`

  const send = async (commit: boolean) => {
    if (!text.trim()) { setErr('Paste the bill of quantities or choose a file first'); return }
    setBusy(true); setErr('')
    try {
      const r = one<Result>(await apiClient.post(url, { text, commit }))
      setRes(r)
      if (r.imported) { toast.success(`${r.rows.length} lines added`); onImported(); onClose() }
    } catch (e) { setErr(await fail(e, 'Could not read the bill of quantities')) } finally { setBusy(false) }
  }
  const pick = async (f: File | undefined) => {
    if (!f) return
    if (f.size > 400000) { setErr('That file is too large: import it in parts'); return }
    setText(await f.text()); setRes(null); setErr('')
  }
  const canImport = !!res && res.problems.length === 0 && res.rows.length > 0

  return (
    <Dialog title="Import a bill of quantities" width={760} onClose={onClose}
      footer={<>
        <Btn onClick={onClose}>Cancel</Btn>
        <Btn onClick={() => send(false)} disabled={busy}>Check</Btn>
        <Btn kind="primary" onClick={() => send(true)} disabled={busy || !canImport}>Import {canImport ? `${res!.rows.length} lines` : ''}</Btn>
      </>}>
      <div style={{ ...muted, marginBottom: 8, lineHeight: 1.5 }}>
        Copy the rows from Excel (or choose a .csv file). A header row with Item, Description, Qty, Rate and Amount is recognised; without one,
        use two columns: description and amount. Rows without an amount are treated as headings and skipped. Lines are added after the existing ones.
      </div>
      <input type="file" accept=".csv,.txt,.tsv" aria-label="Choose a file" onChange={e => pick(e.target.files?.[0])} style={{ marginBottom: 8 }} />
      <textarea aria-label="Bill of quantities" rows={7} style={{ ...inp, width: '100%', fontFamily: 'monospace', fontSize: 12 }}
        placeholder={'Item\tDescription\tAmount\n1\tSite establishment\t25000\n2\tFoundations\t180000'} value={text} onChange={e => { setText(e.target.value); setRes(null) }} />
      {res && (
        <div style={{ marginTop: 10 }}>
          {res.problems.length > 0 && <ErrorLine text={res.problems.join(' · ')} />}
          {res.rows.length > 0 && (
            <>
              <div style={{ ...muted, margin: '6px 0' }}>{res.rows.length} lines read, total {money(res.total, 2)}{res.skippedHeadings > 0 ? `, ${res.skippedHeadings} headings skipped` : ''}.</div>
              <div style={{ maxHeight: 220, overflow: 'auto' }}>
                <table style={{ width: '100%', borderCollapse: 'collapse' }}>
                  <thead><tr><th style={th}>Row</th><th style={th}>Description</th><th style={{ ...th, textAlign: 'right' }}>Amount</th></tr></thead>
                  <tbody>{res.rows.map(r => <tr key={r.sourceLine}><td style={td}>{r.sourceLine}</td><td style={td}>{r.description}</td><td style={{ ...td, textAlign: 'right' }}>{money(r.amount, 2)}</td></tr>)}</tbody>
                </table>
              </div>
            </>
          )}
        </div>
      )}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}
