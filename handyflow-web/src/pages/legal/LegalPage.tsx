import { Link } from 'react-router-dom'
import type { LegalText } from './legalText'

/** /terms and /privacy: public, plain text, no sign-in. The words live in legalText.ts. */
export function LegalPage({ text }: { text: LegalText }) {
  const parts = text.body.split(/\n\s*\n/).map(p => p.trim()).filter(Boolean)
  return (
    <main style={{ maxWidth: 760, margin: '0 auto', padding: '40px 20px', color: 'var(--hf-text)', lineHeight: 1.65, fontSize: 15 }}>
      <Link to="/login" style={{ color: 'var(--hf-primary-text)', fontWeight: 700, textDecoration: 'none' }}>HandyFlow</Link>
      <h1 style={{ fontSize: 28, margin: '18px 0 6px' }}>{text.title}</h1>
      {parts.length === 0 ? (
        <p>
          We are finalising this document and have not published it yet. If you have a question about it, or want a copy when it is ready,
          e-mail <a href="mailto:support@handyflow.co.za" style={{ color: 'var(--hf-primary-text)' }}>support@handyflow.co.za</a>.
        </p>
      ) : (
        <>
          {text.updated && <p style={{ color: 'var(--hf-text-muted)', fontSize: 13 }}>Last updated {text.updated}</p>}
          {parts.map((p, i) => p.startsWith('# ')
            ? <h2 key={i} style={{ fontSize: 19, margin: '26px 0 6px' }}>{p.slice(2)}</h2>
            : <p key={i} style={{ whiteSpace: 'pre-line' }}>{p}</p>)}
        </>
      )}
    </main>
  )
}
