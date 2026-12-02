// Desk > Knowledge base: write, search, publish and retire help articles.
import { useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { Plus, Search, X } from 'lucide-react'
import { apiClient } from '../../api/client'
import { usePermission } from '../../hooks/usePermission'
import {
  KB_STATUS_LABELS, KB_AUDIENCE_LABELS, KB_MOVE_LABELS, kbNextStatuses, validateArticle, helpfulLabel,
  type KbListItem, type KbArticle,
} from './desk.logic'

const box: React.CSSProperties = { background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 12, padding: '14px 18px', marginBottom: 12 }
const inp: React.CSSProperties = { width: '100%', padding: '8px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, boxSizing: 'border-box', background: 'var(--hf-surface)', fontFamily: 'inherit' }
const lbl: React.CSSProperties = { display: 'block', fontSize: 11, fontWeight: 700, color: 'var(--hf-text-muted)', textTransform: 'uppercase', letterSpacing: '0.06em', marginBottom: 5 }
const btnP: React.CSSProperties = { padding: '9px 16px', borderRadius: 8, border: 'none', background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', fontWeight: 600, fontSize: 13, cursor: 'pointer' }
const btnS: React.CSSProperties = { padding: '7px 12px', borderRadius: 8, border: '1.5px solid var(--hf-border)', background: 'var(--hf-surface)', fontSize: 12, cursor: 'pointer', color: 'var(--hf-text-secondary)' }
const chip: React.CSSProperties = { fontSize: 11, fontWeight: 600, padding: '2px 8px', borderRadius: 10, background: 'var(--hf-surface-muted)', color: 'var(--hf-text-muted)' }

interface Draft { id: string | null; title: string; summary: string; body: string; audience: string }
const blank = (): Draft => ({ id: null, title: '', summary: '', body: '', audience: 'INTERNAL' })

export function KnowledgeBasePanel() {
  const qc = useQueryClient()
  const mayManage = usePermission('DESK_MANAGE')
  const [q, setQ] = useState('')
  const [status, setStatus] = useState('')
  const [draft, setDraft] = useState<Draft | null>(null)
  const [err, setErr] = useState('')
  const [note, setNote] = useState('')

  const { data: items = [] } = useQuery<KbListItem[]>({
    queryKey: ['desk-kb', q, status],
    queryFn: async () => { const r = await apiClient.get('/api/v1/desk/kb', { params: { q: q || undefined, status: status || undefined } }); return r.data?.data ?? r.data },
  })
  const refresh = () => qc.invalidateQueries({ queryKey: ['desk-kb'] })
  const fail = (e: any) => setErr(e?.response?.data?.message ?? 'That did not work. Please try again.')

  const open = async (id: string) => {
    try {
      const r = await apiClient.get(`/api/v1/desk/kb/${id}`)
      const a = (r.data?.data ?? r.data) as KbArticle
      setDraft({ id: a.id, title: a.title, summary: a.summary ?? '', body: a.body, audience: a.audience })
      setErr(''); setNote('')
    } catch (e) { fail(e) }
  }

  const save = useMutation({
    mutationFn: (d: Draft) => {
      const body = { title: d.title.trim(), summary: d.summary.trim() || null, body: d.body, audience: d.audience, categoryId: null }
      return d.id ? apiClient.put(`/api/v1/desk/kb/${d.id}`, body) : apiClient.post('/api/v1/desk/kb', body)
    },
    onSuccess: () => { setDraft(null); setErr(''); refresh() },
    onError: fail,
  })
  const move = useMutation({
    mutationFn: (v: { id: string; status: string }) => apiClient.post(`/api/v1/desk/kb/${v.id}/status`, { status: v.status }),
    onSuccess: () => { setErr(''); setNote('Saved.'); refresh() },
    onError: fail,
  })

  const trySave = () => {
    if (!draft) return
    const problem = validateArticle(draft)
    if (problem) { setErr(problem); return }
    setErr(''); save.mutate(draft)
  }

  return (
    <div style={{ maxWidth: 820 }}>
      <div style={{ display: 'flex', gap: 10, marginBottom: 14, flexWrap: 'wrap' }}>
        <div style={{ position: 'relative', flex: 1, minWidth: 200 }}>
          <Search size={14} style={{ position: 'absolute', left: 10, top: 10, color: 'var(--hf-text-faint)' }} />
          <input aria-label="Search articles" placeholder="Search articles" value={q} onChange={e => setQ(e.target.value)} style={{ ...inp, paddingLeft: 30 }} />
        </div>
        <select aria-label="Status" value={status} onChange={e => setStatus(e.target.value)} style={{ ...inp, width: 150 }}>
          <option value="">All statuses</option>
          {Object.entries(KB_STATUS_LABELS).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
        </select>
        {mayManage && <button style={btnP} onClick={() => { setDraft(blank()); setErr(''); setNote('') }}><Plus size={13} style={{ verticalAlign: -2 }} /> New article</button>}
      </div>
      {note && <div role="status" style={{ ...box, background: 'var(--hf-success-soft)', color: 'var(--hf-success-text-strong)', padding: '8px 14px' }}>{note}</div>}
      {err && !draft && <div role="alert" style={{ ...box, background: 'var(--hf-danger-soft)', color: 'var(--hf-danger-text)', padding: '8px 14px' }}>{err}</div>}

      {items.length === 0 && <div style={{ ...box, textAlign: 'center', color: 'var(--hf-text-muted)', fontSize: 14 }}>{q ? 'No articles match.' : 'No articles yet.'}</div>}
      {items.map(a => (
        <div key={a.id} style={box}>
          <div style={{ display: 'flex', justifyContent: 'space-between', gap: 12 }}>
            <div style={{ minWidth: 0 }}>
              <button onClick={() => open(a.id)} style={{ background: 'none', border: 'none', padding: 0, fontWeight: 700, fontSize: 14, cursor: 'pointer', color: 'var(--hf-text)', textAlign: 'left' }}>{a.title}</button>
              <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginTop: 4 }}>{a.snippet}</div>
              <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap', marginTop: 8 }}>
                <span style={chip}>{KB_STATUS_LABELS[a.status] ?? a.status}</span>
                <span style={chip}>{KB_AUDIENCE_LABELS[a.audience] ?? a.audience}</span>
                {helpfulLabel(a.helpfulYes, a.helpfulNo) && <span style={chip}>{helpfulLabel(a.helpfulYes, a.helpfulNo)}</span>}
              </div>
            </div>
            {mayManage && (
              <div style={{ display: 'flex', gap: 6, alignItems: 'flex-start', flexShrink: 0 }}>
                {kbNextStatuses(a.status).map(s => (
                  <button key={s} style={btnS} disabled={move.isPending} onClick={() => move.mutate({ id: a.id, status: s })}>{KB_MOVE_LABELS[s]}</button>
                ))}
              </div>
            )}
          </div>
        </div>
      ))}

      {draft && (
        <div role="dialog" aria-label="Article" style={{ position: 'fixed', inset: 0, background: 'rgba(0,0,0,0.4)', display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 50 }}>
          <div style={{ background: 'var(--hf-surface)', borderRadius: 14, padding: 24, width: 700, maxHeight: '90vh', overflow: 'auto' }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 14 }}>
              <h3 style={{ margin: 0, fontSize: 17 }}>{draft.id ? 'Edit article' : 'New article'}</h3>
              <button aria-label="Close" style={{ ...btnS, padding: 6 }} onClick={() => setDraft(null)}><X size={14} /></button>
            </div>
            <div style={{ marginBottom: 12 }}><label style={lbl} htmlFor="kb-title">Title *</label>
              <input id="kb-title" style={inp} value={draft.title} maxLength={200} disabled={!mayManage} onChange={e => setDraft({ ...draft, title: e.target.value })} /></div>
            <div style={{ marginBottom: 12 }}><label style={lbl} htmlFor="kb-sum">Short summary</label>
              <textarea id="kb-sum" style={{ ...inp, minHeight: 50 }} value={draft.summary} maxLength={500} disabled={!mayManage} onChange={e => setDraft({ ...draft, summary: e.target.value })} /></div>
            <div style={{ marginBottom: 12 }}><label style={lbl} htmlFor="kb-body">Article text *</label>
              <textarea id="kb-body" style={{ ...inp, minHeight: 220 }} value={draft.body} maxLength={20000} disabled={!mayManage} onChange={e => setDraft({ ...draft, body: e.target.value })} />
              <div style={{ fontSize: 11, color: 'var(--hf-text-muted)', marginTop: 4 }}>Plain text. Blank lines start a new paragraph.</div></div>
            <div style={{ marginBottom: 12, width: 260 }}><label style={lbl} htmlFor="kb-aud">Who can read it</label>
              <select id="kb-aud" style={inp} value={draft.audience} disabled={!mayManage} onChange={e => setDraft({ ...draft, audience: e.target.value })}>
                {Object.entries(KB_AUDIENCE_LABELS).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select></div>
            <p style={{ fontSize: 12, color: 'var(--hf-text-muted)', margin: '0 0 12px' }}>An article reaches customers only when it is published and set to "Customers can read".</p>
            {err && <div role="alert" style={{ marginBottom: 12, padding: '8px 12px', borderRadius: 8, background: 'var(--hf-danger-soft)', color: 'var(--hf-danger-text)', fontSize: 13 }}>{err}</div>}
            <div style={{ display: 'flex', gap: 10 }}>
              {mayManage && <button style={{ ...btnP, opacity: save.isPending ? 0.6 : 1 }} disabled={save.isPending} onClick={trySave}>Save article</button>}
              <button style={btnS} onClick={() => setDraft(null)}>Close</button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
