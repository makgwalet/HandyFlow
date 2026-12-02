// "Suggested articles" strip above the reply box. Clicking one adds its title (and customer link, when it has one) to the reply.
import { useQuery } from '@tanstack/react-query'
import { Lightbulb } from 'lucide-react'
import { apiClient } from '../../api/client'
import { kbArticleUrl, type KbListItem } from './desk.logic'

export function KbSuggestions({ ticketId, onInsert }: { ticketId: string; onInsert: (text: string) => void }) {
  const { data: items = [] } = useQuery<KbListItem[]>({
    queryKey: ['desk-kb-suggest', ticketId], retry: false,
    queryFn: async () => { const r = await apiClient.get(`/api/v1/desk/tickets/${ticketId}/kb-suggestions`); return r.data?.data ?? r.data },
  })
  const { data: settings } = useQuery<{ portalSlug: string | null }>({
    queryKey: ['desk-settings'], retry: false,
    queryFn: async () => { const r = await apiClient.get('/api/v1/desk/settings'); return r.data?.data ?? r.data },
  })
  if (items.length === 0) return null
  const insert = (a: KbListItem) => {
    const link = a.audience === 'PUBLIC' ? kbArticleUrl(window.location.origin, settings?.portalSlug, a.id) : null
    onInsert(link ? `${a.title}: ${link}` : a.title)
  }
  return (
    <div style={{ marginTop: 16, padding: '10px 12px', background: 'var(--hf-surface-muted)', border: '1px solid var(--hf-border)', borderRadius: 10 }}>
      <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--hf-text-muted)', textTransform: 'uppercase', letterSpacing: '0.06em', marginBottom: 6 }}>
        <Lightbulb size={11} style={{ verticalAlign: -1 }} /> Suggested articles
      </div>
      {items.map(a => (
        <button key={a.id} onClick={() => insert(a)} title="Add to reply"
          style={{ display: 'block', width: '100%', textAlign: 'left', background: 'none', border: 'none', padding: '4px 0', cursor: 'pointer', fontSize: 13, color: 'var(--hf-accent-text)' }}>
          {a.title}{a.audience !== 'PUBLIC' ? ' (staff only)' : ''}
        </button>
      ))}
    </div>
  )
}
