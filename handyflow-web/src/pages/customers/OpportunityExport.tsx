import { useState } from 'react'
import { Download } from 'lucide-react'
import { apiClient } from '../../api/client'
import { errorMessage } from './apiError'
import { opportunityExportPlan } from './opportunityExport.logic'

/** Two buttons: the open deals, or all of them. Shown only to people allowed to export. */
export function OpportunityExport() {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const run = async (openOnly: boolean) => {
    const plan = opportunityExportPlan(openOnly, new Date())
    setBusy(true); setError(null)
    try {
      const res = await apiClient.get(plan.url, { responseType: 'blob' })
      if (String(res.headers['content-type'] ?? '').includes('application/json')) {
        const json = JSON.parse(await (res.data as Blob).text())
        throw new Error(json?.message ?? 'Export failed')
      }
      const url = URL.createObjectURL(new Blob([res.data], { type: 'text/csv;charset=utf-8;' }))
      const a = document.createElement('a')
      a.href = url; a.download = plan.filename
      document.body.appendChild(a); a.click(); document.body.removeChild(a)
      URL.revokeObjectURL(url)
    } catch (e) {
      setError(errorMessage(e) ?? 'Export failed. Check your connection and try again.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <span style={{ display: 'inline-flex', gap: 4, alignItems: 'center' }}>
      <button type="button" disabled={busy} onClick={() => run(true)} style={{ display: 'inline-flex', alignItems: 'center', gap: 5, fontSize: 13, background: 'none', border: '1px solid var(--hf-border)', borderRadius: 8, padding: '5px 10px', cursor: 'pointer' }}>
        <Download size={13} /> {busy ? 'Exporting…' : 'Export open (CSV)'}
      </button>
      <button type="button" disabled={busy} onClick={() => run(false)} style={{ fontSize: 13, background: 'none', border: '1px solid var(--hf-border)', borderRadius: 8, padding: '5px 10px', cursor: 'pointer' }}>
        Export all (CSV)
      </button>
      {error && <span role="alert" style={{ fontSize: 12.5, color: 'var(--hf-danger-text)' }}>{error}</span>}
    </span>
  )
}
