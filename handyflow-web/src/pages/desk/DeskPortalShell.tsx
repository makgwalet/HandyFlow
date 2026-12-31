// Shared layout and styles for the public Desk portal pages (no login).
import type { CSSProperties, ReactNode } from 'react'
import { LifeBuoy } from 'lucide-react'
import { LinkFrame } from '../portal/LinkFrame'

export const inp: CSSProperties = { width: '100%', padding: '10px 13px', border: '1.5px solid var(--hf-border)', borderRadius: 9, fontSize: 14, boxSizing: 'border-box', background: 'var(--hf-surface)', outline: 'none', fontFamily: 'inherit' }
export const lbl: CSSProperties = { display: 'block', fontSize: 12, fontWeight: 700, color: 'var(--hf-text-muted)', textTransform: 'uppercase', letterSpacing: '0.06em', marginBottom: 7 }
export const card: CSSProperties = { background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 14, padding: '22px 24px', marginBottom: 18 }
export const primaryBtn: CSSProperties = { padding: '11px 20px', borderRadius: 9, border: 'none', background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', fontWeight: 700, fontSize: 14, cursor: 'pointer' }

export function DeskPortalShell({ children, title = 'Support' }: { children: ReactNode; title?: string }) {
  return <LinkFrame Icon={LifeBuoy} title={title} width={760}>{children}</LinkFrame>
}
