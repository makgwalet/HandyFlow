import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { legalApi, type LegalDocument } from '../../api/account.api'
import '../auth/auth.css'

/** /terms and /privacy: public, plain text, the version that is current on the server. A blank line starts a paragraph; "# " starts a heading. */
export function LegalPage({ type }: { type: LegalDocument['type'] }) {
  const q = useQuery({ queryKey: ['legal-documents'], queryFn: legalApi.documents, staleTime: 5 * 60 * 1000 })
  const doc = q.data?.find(d => d.type === type)
  const parts = (doc?.body ?? '').split(/\n\s*\n/).map(p => p.trim()).filter(Boolean)
  return (
    <main className="hf-legal">
      <Link to="/login">HandyFlow</Link>
      <h1>{doc?.title ?? (type === 'TERMS' ? 'Terms of Service' : 'Privacy Policy')}</h1>
      {!doc && !q.isError && <p role="status">Loading…</p>}
      {!doc && q.isError && <p role="alert">This page could not be loaded. Please try again, or email <a href="mailto:support@handyflow.co.za">support@handyflow.co.za</a>.</p>}
      {doc && !doc.placeholder && <p style={{ color: 'var(--hf-text-muted)' }}>Version {doc.version}, published {new Date(doc.publishedAt).toLocaleDateString('en-ZA', { day: 'numeric', month: 'long', year: 'numeric' })}</p>}
      {parts.map((p, i) => p.startsWith('# ') ? <h2 key={i}>{p.slice(2)}</h2> : <p key={i} style={{ whiteSpace: 'pre-line' }}>{p}</p>)}
      {doc?.placeholder && <p>Do you have a question? Email <a href="mailto:support@handyflow.co.za">support@handyflow.co.za</a>.</p>}
    </main>
  )
}
