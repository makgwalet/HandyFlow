// src/pages/legal/AdminLegalPage.tsx — HandyFlow's own terms and privacy policy. Publishing is final, so the words are shown once more before it.
import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { adminApi } from '../../api/client'

interface Version { type: 'TERMS' | 'PRIVACY'; version: number; title: string; body: string; placeholder: boolean; publishedAt: string; accepted: number }

const unwrap = (r: { data: unknown }) => (r.data as { data?: unknown })?.data ?? r.data
const NAMES = { TERMS: 'Terms of Service', PRIVACY: 'Privacy Policy' } as const
const card: React.CSSProperties = { background: '#1A202C', border: '1px solid #2D3748', borderRadius: 10, padding: 16, marginBottom: 14, color: '#E2E8F0', fontSize: 13 }
const box: React.CSSProperties = { width: '100%', boxSizing: 'border-box', background: '#0F141C', color: '#E2E8F0', border: '1px solid #4A5568', borderRadius: 8, padding: 10, font: 'inherit' }
const btn: React.CSSProperties = { padding: '8px 14px', border: 'none', borderRadius: 8, background: '#2563EB', color: '#fff', fontSize: 13, fontWeight: 600, cursor: 'pointer' }

export function AdminLegalPage() {
  const qc = useQueryClient()
  const [type, setType] = useState<Version['type']>('TERMS')
  const [body, setBody] = useState('')
  const [approved, setApproved] = useState(false)
  const [open, setOpen] = useState<string | null>(null)
  const q = useQuery<Version[]>({ queryKey: ['legal-documents'], queryFn: async () => unwrap(await adminApi.get('/legal/documents')) as Version[] })
  const versions = Array.isArray(q.data) ? q.data : []
  const next = Math.max(0, ...versions.filter(v => v.type === type).map(v => v.version)) + 1
  const publish = useMutation({
    mutationFn: async () => unwrap(await adminApi.post('/legal/documents', { type, title: NAMES[type], body })) as Version,
    onSuccess: () => { setBody(''); setApproved(false); qc.invalidateQueries({ queryKey: ['legal-documents'] }) },
  })
  const error = (publish.error as { response?: { data?: { message?: string } } } | null)?.response?.data?.message ?? (publish.isError ? 'It was not published. Please try again.' : '')
  return (
    <div>
      <h2 style={{ margin: '0 0 6px', color: '#F7FAFC' }}>Terms and privacy</h2>
      <p style={{ margin: '0 0 14px', fontSize: 13, color: '#A0AEC0' }}>
        A new version is shown at once on /terms and /privacy and at sign-up, and everyone who uses HandyFlow is asked to accept it. A published version cannot be changed or taken back; a correction is a new version.
      </p>
      <form style={card} onSubmit={e => { e.preventDefault(); publish.mutate() }}>
        <label htmlFor="legal-type">Document</label>
        <select id="legal-type" style={{ ...box, margin: '4px 0 12px' }} value={type} onChange={e => { setType(e.target.value as Version['type']); setApproved(false) }}>
          <option value="TERMS">{NAMES.TERMS}</option><option value="PRIVACY">{NAMES.PRIVACY}</option>
        </select>
        <label htmlFor="legal-body">The whole text. An empty line starts a paragraph; a line that starts with "# " is a heading.</label>
        <textarea id="legal-body" rows={14} style={{ ...box, margin: '4px 0 12px' }} value={body} onChange={e => { setBody(e.target.value); setApproved(false) }} />
        <label style={{ display: 'flex', gap: 8, marginBottom: 12 }}><input type="checkbox" checked={approved} onChange={e => setApproved(e.target.checked)} /> A lawyer approved these words, and I have read them as they stand here</label>
        <button type="submit" style={{ ...btn, opacity: approved && body.trim() && !publish.isPending ? 1 : 0.5 }} disabled={!approved || !body.trim() || publish.isPending}>{publish.isPending ? 'Publishing…' : `Publish version ${next}`}</button>
        {publish.isSuccess && <span role="status" style={{ marginLeft: 10, color: '#68D391' }}>Version {publish.data.version} is published.</span>}
        {error && <p role="alert" style={{ margin: '10px 0 0', color: '#FC8181' }}>{error}</p>}
      </form>
      {q.isError && <div role="alert" style={{ ...card, color: '#FC8181' }}>The versions could not be loaded.</div>}
      {versions.map(v => {
        const key = `${v.type}${v.version}`
        return (
          <div key={key} style={card}>
            <strong>{v.title}, {v.placeholder ? 'placeholder' : `version ${v.version}`}</strong>
            <span style={{ color: '#A0AEC0' }}> · {new Date(v.publishedAt).toLocaleString('en-ZA')} · accepted by {v.accepted} </span>
            <button type="button" aria-expanded={open === key} style={{ ...btn, background: '#2D3748', marginLeft: 8 }} onClick={() => setOpen(open === key ? null : key)}>{open === key ? 'Hide' : 'Read'}</button>
            {open === key && <div style={{ whiteSpace: 'pre-wrap', marginTop: 12, lineHeight: 1.6 }}>{v.body}</div>}
          </div>
        )
      })}
    </div>
  )
}
