// src/components/ui/EmptyState.tsx
//
// What a list shows when there is nothing in it yet: an icon, a short title, one line of help and an optional action.
import type { ReactNode } from 'react'

export function EmptyState({ icon, title, text, action }: { icon?: ReactNode; title: string; text?: string; action?: ReactNode }) {
  return (
    <div style={{ textAlign: 'center', padding: '36px 16px', border: '1px dashed var(--hf-border)', borderRadius: 12, background: 'var(--hf-surface-muted, transparent)' }}>
      {icon && (
        <div aria-hidden style={{ width: 40, height: 40, margin: '0 auto 10px', borderRadius: 10, display: 'flex', alignItems: 'center', justifyContent: 'center', background: 'var(--hf-surface-sunken)', color: 'var(--hf-text-muted)' }}>{icon}</div>
      )}
      <div style={{ fontSize: 14, fontWeight: 700, color: 'var(--hf-text)' }}>{title}</div>
      {text && <div style={{ fontSize: 13, color: 'var(--hf-text-muted)', margin: '4px auto 0', maxWidth: 380 }}>{text}</div>}
      {action && <div style={{ marginTop: 14 }}>{action}</div>}
    </div>
  )
}
