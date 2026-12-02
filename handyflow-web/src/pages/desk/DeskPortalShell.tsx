// Shared layout and styles for the public Desk portal pages (no login).
import type { CSSProperties, ReactNode } from 'react'
import { LifeBuoy } from 'lucide-react'

export const inp: CSSProperties = { width: '100%', padding: '10px 13px', border: '1.5px solid var(--hf-border)', borderRadius: 9, fontSize: 14, boxSizing: 'border-box', background: 'var(--hf-surface)', outline: 'none', fontFamily: 'inherit' }
export const lbl: CSSProperties = { display: 'block', fontSize: 12, fontWeight: 700, color: 'var(--hf-text-muted)', textTransform: 'uppercase', letterSpacing: '0.06em', marginBottom: 7 }
export const card: CSSProperties = { background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 14, padding: '22px 24px', marginBottom: 18 }
export const primaryBtn: CSSProperties = { padding: '11px 20px', borderRadius: 9, border: 'none', background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', fontWeight: 700, fontSize: 14, cursor: 'pointer' }

export function DeskPortalShell({ children, title = 'Support' }: { children: ReactNode; title?: string }) {
  return (
    <div style={{ minHeight: '100vh', background: 'var(--hf-surface-sunken)', fontFamily: "'Inter', system-ui, sans-serif" }}>
      <div style={{ background: 'var(--hf-primary)', padding: '14px 24px', display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
          <LifeBuoy size={20} style={{ color: 'var(--hf-text-on-solid)' }} />
          <span style={{ color: 'var(--hf-text-on-solid)', fontWeight: 700, fontSize: 15 }}>{title}</span>
        </div>
        <span style={{ color: 'rgba(255,255,255,0.5)', fontSize: 12 }}>Powered by HandyFlow</span>
      </div>
      <div style={{ maxWidth: 700, margin: '0 auto', padding: '28px 20px 60px' }}>{children}</div>
    </div>
  )
}
