// PUBLIC route, no sign-in. Opened from the link a designer shares: /creative/delivery/:token
import { useState } from 'react'
import { useParams } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../../api/client'

interface Delivery { companyName: string; title: string; message: string | null; expiresAt: string; items: { id: string; fileName: string; fileSize: number }[] }

const fmtSize = (n: number) => n >= 1048576 ? `${(n / 1048576).toFixed(1)} MB` : `${Math.max(1, Math.round(n / 1024))} KB`
const fmtDate = (d: string) => new Date(d).toLocaleDateString('en-ZA', { day: 'numeric', month: 'long', year: 'numeric' })

export function CreativeDeliveryPage() {
  const { token } = useParams<{ token: string }>()
  const [error, setError] = useState('')
  const [busy, setBusy] = useState<string | null>(null)

  const { data, isLoading, error: loadError } = useQuery<Delivery>({
    queryKey: ['public-delivery', token], enabled: !!token, retry: false,
    queryFn: async () => (await apiClient.get(`/api/v1/creative/approve/delivery/${token}`)).data?.data,
  })

  const download = async (item: Delivery['items'][number]) => {
    setBusy(item.id); setError('')
    try {
      const res = await apiClient.get(`/api/v1/creative/approve/delivery/${token}/files/${item.id}`, { responseType: 'blob' })
      const url = URL.createObjectURL(res.data)
      const a = document.createElement('a')
      a.href = url; a.download = item.fileName
      document.body.appendChild(a); a.click(); a.remove()
      URL.revokeObjectURL(url)
    } catch {
      setError('That file could not be downloaded. The link may have expired. Please ask for a new one.')
    } finally { setBusy(null) }
  }

  const loadMessage = (loadError as { response?: { data?: { message?: string } } } | null)?.response?.data?.message

  return (
    <div style={{ minHeight: '100vh', background: 'var(--hf-bg, #f6f7f9)', display: 'flex', justifyContent: 'center', padding: '40px 16px' }}>
      <div style={{ width: '100%', maxWidth: 560 }}>
        {isLoading && <div style={{ color: 'var(--hf-text-faint)' }}>Loading…</div>}
        {loadError && (
          <div role="alert" style={{ background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 12, padding: 24 }}>
            <h1 style={{ fontSize: 18, margin: '0 0 8px' }}>This link cannot be used</h1>
            <div style={{ fontSize: 14, color: 'var(--hf-text-secondary)' }}>{loadMessage || 'The link was not found. Please check it, or ask for a new one.'}</div>
          </div>
        )}
        {data && (
          <div style={{ background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 12, padding: 24 }}>
            <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginBottom: 4 }}>{data.companyName}</div>
            <h1 style={{ fontSize: 20, margin: '0 0 8px' }}>{data.title}</h1>
            {data.message && <p style={{ fontSize: 14, color: 'var(--hf-text-secondary)', whiteSpace: 'pre-wrap' }}>{data.message}</p>}
            {error && <div role="alert" style={{ color: 'var(--hf-danger, #b42318)', fontSize: 13, margin: '8px 0' }}>{error}</div>}
            {data.items.map(i => (
              <div key={i.id} style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '10px 0', borderTop: '1px solid var(--hf-border)' }}>
                <div style={{ flex: 1, minWidth: 0 }}>
                  <div style={{ fontSize: 14, wordBreak: 'break-word' }}>{i.fileName}</div>
                  <div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>{fmtSize(i.fileSize)}</div>
                </div>
                <button disabled={busy === i.id} onClick={() => download(i)}
                  style={{ background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 8, padding: '8px 14px', fontSize: 13, fontWeight: 600, cursor: 'pointer' }}>
                  {busy === i.id ? 'Downloading…' : 'Download'}
                </button>
              </div>
            ))}
            <div style={{ fontSize: 11, color: 'var(--hf-text-muted)', marginTop: 12 }}>This link works until {fmtDate(data.expiresAt)}.</div>
          </div>
        )}
      </div>
    </div>
  )
}
