// On the customer's "log a request" form: while they type a subject, offer a few matching help articles.
import { useEffect, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { apiClient } from '../../api/client'
import { suggestQuery, type PortalKbItem } from './desk.logic'

export function PortalKbSuggest({ tenantSlug, subject }: { tenantSlug: string; subject: string }) {
  const [typed, setTyped] = useState('')
  useEffect(() => { const t = setTimeout(() => setTyped(subject), 600); return () => clearTimeout(t) }, [subject])
  const query = suggestQuery(typed)
  const slug = encodeURIComponent(tenantSlug)
  const { data = [] } = useQuery<PortalKbItem[]>({
    queryKey: ['desk-portal-kb-suggest', tenantSlug, query], enabled: !!query, retry: false,
    queryFn: async () => { const r = await apiClient.get(`/api/v1/desk/portal/${slug}/kb`, { params: { q: query, limit: 3 } }); return r.data?.data ?? r.data },
  })
  if (!query || data.length === 0) return null
  return (
    <div style={{ marginBottom: 16, padding: '12px 14px', borderRadius: 9, background: 'var(--hf-accent-soft)', border: '1px solid var(--hf-border)' }}>
      <div style={{ fontSize: 13, fontWeight: 700, marginBottom: 6 }}>These articles might already answer your question</div>
      {data.map(a => (
        <div key={a.id} style={{ fontSize: 13, padding: '3px 0' }}>
          <Link to={`/support/kb/${slug}/${a.id}`} target="_blank" rel="noopener noreferrer">{a.title}</Link>
        </div>
      ))}
    </div>
  )
}
