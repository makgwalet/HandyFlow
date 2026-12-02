// PUBLIC routes: /support/kb/:tenantSlug (search and browse) and /support/kb/:tenantSlug/:articleId (read one).
// Article text is plain text and is rendered as text, never as HTML.
import { useEffect, useState } from 'react'
import { useParams, Link } from 'react-router-dom'
import { useQuery, useMutation } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { DeskPortalShell, inp, card, primaryBtn } from './DeskPortalShell'
import type { PortalKbItem, PortalKbArticle } from './desk.logic'

function useDebounced<T>(value: T, ms = 350): T {
  const [v, setV] = useState(value)
  useEffect(() => { const t = setTimeout(() => setV(value), ms); return () => clearTimeout(t) }, [value, ms])
  return v
}

export function DeskPortalKbPage() {
  const { tenantSlug } = useParams<{ tenantSlug: string }>()
  const slug = encodeURIComponent(tenantSlug ?? '')
  const [q, setQ] = useState('')
  const term = useDebounced(q.trim())
  const { data, isLoading, isError } = useQuery<PortalKbItem[]>({
    queryKey: ['desk-portal-kb', tenantSlug, term], retry: false,
    queryFn: async () => { const r = await apiClient.get(`/api/v1/desk/portal/${slug}/kb`, { params: { q: term || undefined } }); return r.data?.data ?? r.data },
  })
  return (
    <DeskPortalShell title="Help articles">
      <h2 style={{ margin: '0 0 12px', fontSize: 22, fontWeight: 800 }}>How can we help?</h2>
      <input aria-label="Search help articles" placeholder="Search for an answer" style={{ ...inp, marginBottom: 18 }} value={q} maxLength={200} onChange={e => setQ(e.target.value)} />
      {isLoading && <p style={{ fontSize: 13 }}>Loading...</p>}
      {isError && <div style={{ ...card, color: 'var(--hf-danger-text)' }}>We could not find this company. Please check the link you were given.</div>}
      {data && data.length === 0 && <div style={card}>{term ? 'No articles match. Try different words, or log a request below.' : 'There are no help articles yet.'}</div>}
      {data?.map(a => (
        <Link key={a.id} to={`/support/kb/${slug}/${a.id}`} style={{ ...card, display: 'block', textDecoration: 'none', color: 'inherit', marginBottom: 12 }}>
          <div style={{ fontWeight: 700, fontSize: 15 }}>{a.title}</div>
          {a.snippet && <div style={{ fontSize: 13, color: 'var(--hf-text-muted)', marginTop: 4 }}>{a.snippet}</div>}
        </Link>
      ))}
      <p style={{ fontSize: 13, color: 'var(--hf-text-muted)', marginTop: 20 }}>
        Did not find it? <Link to={`/support/new/${slug}`}>Log a support request</Link>.
      </p>
    </DeskPortalShell>
  )
}

export function DeskPortalKbArticlePage() {
  const { tenantSlug, articleId } = useParams<{ tenantSlug: string; articleId: string }>()
  const slug = encodeURIComponent(tenantSlug ?? '')
  const [voted, setVoted] = useState<boolean | null>(null)
  const { data: a, isLoading, isError } = useQuery<PortalKbArticle>({
    queryKey: ['desk-portal-kb-article', tenantSlug, articleId], retry: false, enabled: !!articleId,
    queryFn: async () => { const r = await apiClient.get(`/api/v1/desk/portal/${slug}/kb/${encodeURIComponent(articleId ?? '')}`); return r.data?.data ?? r.data },
  })
  const vote = useMutation({
    mutationFn: (helpful: boolean) => apiClient.post(`/api/v1/desk/portal/${slug}/kb/${encodeURIComponent(articleId ?? '')}/feedback`, { helpful }),
    onSuccess: (_r, helpful) => setVoted(helpful),
  })
  if (isLoading) return <DeskPortalShell title="Help articles"><div style={card}>Loading...</div></DeskPortalShell>
  if (isError || !a) {
    return (
      <DeskPortalShell title="Help articles">
        <div style={{ ...card, textAlign: 'center' }}>
          <h2 style={{ margin: '0 0 8px', fontSize: 20 }}>We could not find that article</h2>
          <Link to={`/support/kb/${slug}`}>Back to help articles</Link>
        </div>
      </DeskPortalShell>
    )
  }
  return (
    <DeskPortalShell title="Help articles">
      <Link to={`/support/kb/${slug}`} style={{ fontSize: 13 }}>Back to help articles</Link>
      <div style={{ ...card, marginTop: 12 }}>
        <h2 style={{ margin: '0 0 8px', fontSize: 22, fontWeight: 800 }}>{a.title}</h2>
        {a.summary && <p style={{ margin: '0 0 14px', fontSize: 14, color: 'var(--hf-text-muted)' }}>{a.summary}</p>}
        <div style={{ fontSize: 14, lineHeight: 1.7, whiteSpace: 'pre-wrap', wordBreak: 'break-word' }}>{a.body}</div>
      </div>
      <div style={{ ...card, textAlign: 'center' }}>
        {voted === null ? (
          <>
            <div style={{ fontSize: 14, marginBottom: 10 }}>Did this answer your question?</div>
            <button style={{ ...primaryBtn, marginRight: 10 }} disabled={vote.isPending} onClick={() => vote.mutate(true)}>Yes</button>
            <button style={{ ...primaryBtn, background: 'var(--hf-surface)', color: 'var(--hf-text-secondary)', border: '1.5px solid var(--hf-border)' }} disabled={vote.isPending} onClick={() => vote.mutate(false)}>No</button>
          </>
        ) : voted ? <div style={{ fontSize: 14 }}>Thank you.</div>
          : <div style={{ fontSize: 14 }}>Sorry about that. <Link to={`/support/new/${slug}`}>Log a support request</Link> and we will help.</div>}
      </div>
    </DeskPortalShell>
  )
}
