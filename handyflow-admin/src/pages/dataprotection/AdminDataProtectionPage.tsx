// src/pages/dataprotection/AdminDataProtectionPage.tsx
// Encrypt the HR details that were saved in plain text before encryption was switched on. Nothing runs until the button is pressed.
import { useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { adminApi } from '../../api/client'
import { columnLabel, issuedCertificatesInPlainText, leftToEncrypt, resultLine, type Result, type Status } from './dataProtection.logic'

const unwrap = (r: any) => r.data?.data ?? r.data
const card: React.CSSProperties = { background: '#1A202C', border: '1px solid #2D3748', borderRadius: 10, padding: 16, marginBottom: 14, color: '#E2E8F0' }
const btn: React.CSSProperties = { padding: '8px 14px', border: 'none', borderRadius: 8, background: '#2563EB', color: '#fff', fontSize: 13, fontWeight: 600, cursor: 'pointer' }

export function AdminDataProtectionPage() {
  const qc = useQueryClient()
  const [backedUp, setBackedUp] = useState(false)
  const [last, setLast] = useState<Result | null>(null)
  const [error, setError] = useState('')
  const q = useQuery<Status>({ queryKey: ['hr-data-protection'], queryFn: async () => unwrap(await adminApi.get('/hr/data-protection')) })
  const run = useMutation({
    mutationFn: async () => unwrap(await adminApi.post('/hr/data-protection/encrypt-existing')) as Result,
    onSuccess: (r) => { setError(''); setLast(r); qc.invalidateQueries({ queryKey: ['hr-data-protection'] }) },
    onError: (e: any) => setError(e?.response?.data?.message ?? 'The run failed. Nothing is lost: run it again.'),
  })
  const status = q.data && Array.isArray(q.data.columns) ? q.data : null
  const left = leftToEncrypt(status)
  const certs = issuedCertificatesInPlainText(status)
  return (
    <div>
      <h2 style={{ margin: '0 0 6px', color: '#F7FAFC' }}>HR data protection</h2>
      <p style={{ margin: '0 0 14px', fontSize: 13, color: '#A0AEC0' }}>
        ID, tax, passport and bank numbers, race, disability and relatives' contact details are now saved encrypted. Records saved earlier stay readable in plain text until you encrypt them here.
        The numbers below are counts only. Take a database backup first, and keep the encryption key safe: without it encrypted details cannot be read.
      </p>
      {q.isError && <div role="alert" style={{ ...card, color: '#FC8181' }}>The status could not be loaded.</div>}
      {status && (
        <div style={card}>
          <table style={{ width: '100%', fontSize: 13, borderCollapse: 'collapse' }}>
            <thead><tr><th style={{ textAlign: 'left', padding: '4px 0' }}>Detail</th><th style={{ textAlign: 'right' }}>Still in plain text</th></tr></thead>
            <tbody>
              {status.columns.map(c => (
                <tr key={c.column} style={{ borderTop: '1px solid #2D3748' }}>
                  <td style={{ padding: '5px 0' }}>{columnLabel(c.column)}{!c.editable && <span style={{ color: '#A0AEC0' }}> (issued, never edited)</span>}</td>
                  <td style={{ textAlign: 'right' }}>{c.plain}</td>
                </tr>
              ))}
              <tr style={{ borderTop: '1px solid #2D3748' }}><td style={{ padding: '5px 0' }}>Employees without an ID hash</td><td style={{ textAlign: 'right' }}>{status.employeesWithoutHash}</td></tr>
            </tbody>
          </table>
          {certs > 0 && <p style={{ margin: '10px 0 0', fontSize: 12, color: '#A0AEC0' }}>
            Tax certificates already issued keep their details as issued: an issued certificate is never edited. Certificates issued from now on are encrypted.</p>}
        </div>
      )}
      <div style={card}>
        <label style={{ display: 'flex', gap: 8, alignItems: 'center', fontSize: 13, marginBottom: 10 }}>
          <input type="checkbox" checked={backedUp} onChange={e => setBackedUp(e.target.checked)} /> I have taken a database backup
        </label>
        <button type="button" style={{ ...btn, opacity: backedUp && left > 0 && !run.isPending ? 1 : 0.5 }} disabled={!backedUp || left === 0 || run.isPending} onClick={() => run.mutate()}>
          {run.isPending ? 'Encrypting…' : 'Encrypt existing records'}
        </button>
        {status && left === 0 && <span style={{ marginLeft: 10, fontSize: 13, color: '#68D391' }}>Everything that can be encrypted is.</span>}
        {last && <p role="status" style={{ margin: '10px 0 0', fontSize: 13 }}>{resultLine(last)}</p>}
        {error && <p role="alert" style={{ margin: '10px 0 0', fontSize: 13, color: '#FC8181' }}>{error}</p>}
      </div>
    </div>
  )
}
