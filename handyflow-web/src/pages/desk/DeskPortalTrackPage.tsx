// PUBLIC route: /support/:token  (the link in ticket emails)
// Shows the customer's ticket and the public part of the conversation, and takes replies.
// Text is rendered as plain text by React, never as HTML.
import { useState } from 'react'
import { useParams, Link, useLocation } from 'react-router-dom'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { Loader2, XCircle } from 'lucide-react'
import { apiClient } from '../../api/client'
import { DeskPortalShell, inp, lbl, card, primaryBtn } from './DeskPortalShell'
import { statusLabel, canAttach, replyNotice, trackingPath, validateReply, LIMITS, RATING_WORDS, ratingFromQuery, ratingSummary, type ReplyResult } from './portal.logic'
import { PortalFiles } from './PortalFiles'

interface PublicComment { id: string; authorName: string; authorType: string; body: string; createdAt: string }
interface PublicTicket {
  id: string; ticketNumber: string; subject: string; status: string
  createdAt: string; updatedAt: string; comments: PublicComment[]
}

interface PortalRating { rating: number | null; comment: string | null; canRate: boolean }

function RatingCard({ token, preset }: { token: string; preset: number | null }) {
  const qc = useQueryClient()
  const [choice, setChoice] = useState<number | null>(preset)
  const [comment, setComment] = useState('')
  const [err, setErr] = useState('')
  const { data: current } = useQuery<PortalRating>({
    queryKey: ['desk-portal-rating', token],
    queryFn: async () => { const r = await apiClient.get(`/api/v1/desk/portal/tickets/${encodeURIComponent(token)}/rating`); return r.data?.data ?? r.data },
    retry: false,
  })
  const save = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/desk/portal/tickets/${encodeURIComponent(token)}/rating`, { rating: choice, comment: comment.trim() || null }),
    onSuccess: () => { setErr(''); qc.invalidateQueries({ queryKey: ['desk-portal-rating', token] }) },
    onError: (e: any) => setErr(e?.response?.data?.message ?? 'Your rating could not be saved. Please try again.'),
  })
  if (!current?.canRate) return null
  const given = current.rating
  return (
    <div style={card}>
      <h3 style={{ margin: '0 0 6px', fontSize: 15, fontWeight: 800 }}>How did we do?</h3>
      {given ? <p role="status" style={{ margin: '0 0 10px', fontSize: 13, color: 'var(--hf-success-text-strong)' }}>{ratingSummary(given)} Thank you. You can change it below.</p> : null}
      <div role="radiogroup" aria-label="Rating" style={{ display: 'flex', gap: 8, flexWrap: 'wrap', marginBottom: 10 }}>
        {[1, 2, 3, 4, 5].map(n => (
          <button key={n} type="button" role="radio" aria-checked={choice === n} onClick={() => setChoice(n)}
            style={{ padding: '8px 12px', borderRadius: 8, border: `1.5px solid ${choice === n ? 'var(--hf-primary)' : 'var(--hf-border)'}`, background: choice === n ? 'var(--hf-primary)' : 'var(--hf-surface)', color: choice === n ? 'var(--hf-text-on-solid)' : 'inherit', cursor: 'pointer', fontSize: 13 }}>
            {n} · {RATING_WORDS[n]}
          </button>
        ))}
      </div>
      <textarea aria-label="Comment (optional)" style={{ ...inp, minHeight: 70, resize: 'vertical', marginBottom: 10 }} maxLength={1000}
        placeholder="Anything you'd like to add? (optional)" value={comment} onChange={e => setComment(e.target.value)} />
      {err && <div role="alert" style={{ marginBottom: 10, color: 'var(--hf-danger-text)', fontSize: 13 }}>{err}</div>}
      <button type="button" style={{ ...primaryBtn, opacity: choice && !save.isPending ? 1 : 0.5 }} disabled={!choice || save.isPending} onClick={() => save.mutate()}>
        {save.isPending ? 'Saving...' : given ? 'Update my rating' : 'Send my rating'}
      </button>
    </div>
  )
}

const when = (iso: string) => { try { return new Date(iso).toLocaleString() } catch { return iso } }

export function DeskPortalTrackPage() {
  const { token } = useParams<{ token: string }>()
  const location = useLocation()
  const qc = useQueryClient()
  const [body, setBody] = useState('')
  const [name, setName] = useState('')
  const [error, setError] = useState('')
  const [result, setResult] = useState<ReplyResult | null>(null)

  const { data: ticket, isLoading, isError } = useQuery<PublicTicket>({
    queryKey: ['desk-portal-ticket', token],
    queryFn: async () => {
      const r = await apiClient.get(`/api/v1/desk/portal/tickets/${encodeURIComponent(token ?? '')}`)
      return r.data?.data ?? r.data
    },
    retry: false,
    enabled: !!token,
  })

  const reply = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/desk/portal/tickets/${encodeURIComponent(token ?? '')}/comments`, {
      body: body.trim(), internal: false, authorName: name.trim() || null,
    }),
    onSuccess: (r) => {
      setBody(''); setError('')
      setResult((r.data?.data ?? null) as ReplyResult | null)
      qc.invalidateQueries({ queryKey: ['desk-portal-ticket', token] })
    },
    onError: (e: any) => setError(e?.response?.status === 429 ? 'Too many replies from your address. Please try again later.'
      : e?.response?.data?.message ?? 'Your reply could not be sent. Please try again.'),
  })

  if (isLoading) {
    return <DeskPortalShell><div style={{ ...card, textAlign: 'center', color: 'var(--hf-text-muted)' }}><Loader2 size={30} /> <div>Loading your request...</div></div></DeskPortalShell>
  }
  if (isError || !ticket) {
    return (
      <DeskPortalShell>
        <div style={{ ...card, textAlign: 'center', padding: '44px 28px' }}>
          <XCircle size={48} style={{ color: 'var(--hf-danger-text)' }} />
          <h2 style={{ margin: '14px 0 8px', fontSize: 22, fontWeight: 800 }}>We could not find that request</h2>
          <p style={{ margin: 0, fontSize: 14, color: 'var(--hf-text-muted)' }}>Please check the link in your email, or ask the support team to resend it.</p>
        </div>
      </DeskPortalShell>
    )
  }

  const onReply = (e: React.FormEvent) => {
    e.preventDefault()
    const problem = validateReply(body)
    if (problem) { setError(problem); return }
    setError('')
    reply.mutate()
  }

  return (
    <DeskPortalShell title={`Request ${ticket.ticketNumber}`}>
      <div style={card}>
        <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--hf-text-faint)', textTransform: 'uppercase', letterSpacing: '0.06em' }}>{ticket.ticketNumber}</div>
        <h2 style={{ margin: '4px 0 10px', fontSize: 20, fontWeight: 800 }}>{ticket.subject}</h2>
        <div style={{ display: 'flex', gap: 16, flexWrap: 'wrap', fontSize: 13, color: 'var(--hf-text-muted)' }}>
          <span>Status: <strong>{statusLabel(ticket.status)}</strong></span>
          <span>Logged: {when(ticket.createdAt)}</span>
          <span>Last update: {when(ticket.updatedAt)}</span>
        </div>
      </div>

      <div style={card}>
        <h3 style={{ margin: '0 0 14px', fontSize: 15, fontWeight: 800 }}>Conversation</h3>
        {ticket.comments.length === 0 && <div style={{ fontSize: 13, color: 'var(--hf-text-muted)' }}>No messages yet.</div>}
        {ticket.comments.map(c => (
          <div key={c.id} style={{ padding: '10px 0', borderTop: '1px solid var(--hf-border)' }}>
            <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginBottom: 4 }}>
              <strong>{c.authorName}</strong>{c.authorType === 'TEAM' ? ' (support team)' : ''} · {when(c.createdAt)}
            </div>
            <div style={{ fontSize: 14, whiteSpace: 'pre-wrap', wordBreak: 'break-word' }}>{c.body}</div>
          </div>
        ))}
      </div>

      <PortalFiles token={token ?? ''} canAdd={canAttach(ticket.status)} />

      <RatingCard token={token ?? ''} preset={ratingFromQuery(location.search)} />

      {replyNotice(result) && (
        <div role="status" style={{ ...card, background: 'var(--hf-success-soft)', color: 'var(--hf-success-text-strong)', fontSize: 14 }}>
          {replyNotice(result)}{' '}
          {result?.followUpToken && <Link to={trackingPath(result.followUpToken)}>View the follow-up request</Link>}
        </div>
      )}

      {ticket.status === 'CLOSED' && (
        <div style={{ ...card, fontSize: 14, color: 'var(--hf-text-muted)' }}>This request is closed. If you reply below, we will open a new follow-up request linked to it.</div>
      )}

      <form onSubmit={onReply} style={card} noValidate>
          <h3 style={{ margin: '0 0 14px', fontSize: 15, fontWeight: 800 }}>Add a reply</h3>
          <div style={{ marginBottom: 14 }}><label style={lbl} htmlFor="dp-reply-name">Your name (optional)</label>
            <input id="dp-reply-name" style={inp} value={name} onChange={e => setName(e.target.value)} maxLength={LIMITS.name} /></div>
          <div style={{ marginBottom: 14 }}><label style={lbl} htmlFor="dp-reply">Message</label>
            <textarea id="dp-reply" style={{ ...inp, minHeight: 110, resize: 'vertical' }} value={body} onChange={e => setBody(e.target.value)} maxLength={LIMITS.reply} /></div>
          {error && <div role="alert" style={{ marginBottom: 14, padding: '10px 14px', borderRadius: 8, background: 'var(--hf-danger-soft)', color: 'var(--hf-danger-text)', fontSize: 13 }}>{error}</div>}
          <button type="submit" style={{ ...primaryBtn, opacity: reply.isPending ? 0.6 : 1 }} disabled={reply.isPending}>{reply.isPending ? 'Sending...' : 'Send reply'}</button>
        </form>
    </DeskPortalShell>
  )
}
