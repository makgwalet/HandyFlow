// Small shared pieces for the Desk screens: buttons, fields, cards, empty and loading states, and a confirm dialog.
// Colours and spacing come from the theme tokens in desk.css, so light and dark mode follow the app.
import { useEffect, useRef, type ButtonHTMLAttributes, type ReactNode } from 'react'
import { Loader2 } from 'lucide-react'
import Chip, { type ChipTone } from '../../components/ui/Chip'
import './desk.css'

type Variant = 'primary' | 'secondary' | 'danger' | 'solid-danger' | 'ghost'

export function DButton({ variant = 'secondary', size, loading, children, disabled, className, ...rest }:
  ButtonHTMLAttributes<HTMLButtonElement> & { variant?: Variant; size?: 'sm'; loading?: boolean }) {
  return (
    <button {...rest} disabled={disabled || loading}
      className={`hf-dk-btn hf-dk-btn--${variant}${size === 'sm' ? ' hf-dk-btn--sm' : ''}${className ? ' ' + className : ''}`}>
      {loading && <Loader2 size={14} className="hf-spin" aria-hidden />}{children}
    </button>
  )
}

/** A label above a control, with an optional hint underneath. The control gets the label through htmlFor/id. */
export function Field({ label, htmlFor, hint, wide, children }: { label: string; htmlFor: string; hint?: string; wide?: boolean; children: ReactNode }) {
  return (
    <div className={wide ? 'hf-dk-span' : undefined}>
      <label className="hf-dk-label" htmlFor={htmlFor}>{label}</label>
      {children}
      {hint && <div className="hf-dk-hint">{hint}</div>}
    </div>
  )
}

export function Card({ children, title, action }: { children: ReactNode; title?: string; action?: ReactNode }) {
  return (
    <div className="hf-dk-card">
      {(title || action) && (
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 10, marginBottom: 10 }}>
          {title ? <h3 className="hf-dk-section" style={{ margin: 0 }}>{title}</h3> : <span />}{action}
        </div>
      )}
      {children}
    </div>
  )
}

export function EmptyState({ icon, title, text, action }: { icon?: ReactNode; title: string; text?: string; action?: ReactNode }) {
  return (
    <div className="hf-dk-card" style={{ textAlign: 'center', padding: '32px 20px' }}>
      {icon && <div aria-hidden style={{ display: 'inline-flex', width: 44, height: 44, borderRadius: 12, alignItems: 'center', justifyContent: 'center',
        background: 'var(--hf-surface-sunken)', color: 'var(--hf-text-muted)', marginBottom: 10 }}>{icon}</div>}
      <div style={{ fontWeight: 700, fontSize: 14 }}>{title}</div>
      {text && <div style={{ fontSize: 13, color: 'var(--hf-text-muted)', margin: '4px auto 0', maxWidth: 420 }}>{text}</div>}
      {action && <div style={{ marginTop: 14 }}>{action}</div>}
    </div>
  )
}

export function SkeletonRows({ rows = 3, height = 58 }: { rows?: number; height?: number }) {
  return (
    <div role="status" aria-label="Loading" className="hf-dk-stack">
      {Array.from({ length: rows }, (_, i) => <div key={i} className="hf-dk-skel" style={{ height }} />)}
    </div>
  )
}

/** A short inline explanation under a panel's heading. */
export function Intro({ children }: { children: ReactNode }) {
  return <p style={{ fontSize: 13, color: 'var(--hf-text-muted)', margin: '0 0 16px', maxWidth: 680, lineHeight: 1.5 }}>{children}</p>
}

/** A confirmation that must be answered. Escape cancels; focus starts on the safe button. */
export function ConfirmDialog({ title, message, confirmLabel, danger, busy, onConfirm, onCancel }:
  { title: string; message: string; confirmLabel: string; danger?: boolean; busy?: boolean; onConfirm: () => void; onCancel: () => void }) {
  const cancelRef = useRef<HTMLButtonElement>(null)
  useEffect(() => {
    cancelRef.current?.focus()
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') onCancel() }
    document.addEventListener('keydown', onKey)
    return () => document.removeEventListener('keydown', onKey)
  }, [onCancel])
  return (
    <div className="hf-dk-overlay" onMouseDown={e => { if (e.target === e.currentTarget) onCancel() }}>
      <div className="hf-dk-dialog" role="alertdialog" aria-modal="true" aria-labelledby="dk-confirm-title" aria-describedby="dk-confirm-text">
        <h2 id="dk-confirm-title" style={{ fontSize: 16, fontWeight: 700, margin: 0 }}>{title}</h2>
        <p id="dk-confirm-text" style={{ fontSize: 13, color: 'var(--hf-text-muted)', margin: '8px 0 18px', lineHeight: 1.5 }}>{message}</p>
        <div className="hf-dk-actions" style={{ justifyContent: 'flex-end' }}>
          <button ref={cancelRef} className="hf-dk-btn hf-dk-btn--secondary" onClick={onCancel}>Cancel</button>
          <DButton variant={danger ? 'solid-danger' : 'primary'} loading={busy} onClick={onConfirm}>{confirmLabel}</DButton>
        </div>
      </div>
    </div>
  )
}

/** Colour for a record, ticket or run status. Unknown words stay neutral. */
export function statusTone(status: string): ChipTone {
  switch (status) {
    case 'RESOLVED': case 'CLOSED': case 'COMPLETED': case 'APPROVED': case 'OK': case 'KNOWN_ERROR': return 'ok'
    case 'REJECTED': case 'FAILED': case 'CANCELLED': return 'bad'
    case 'DECLARED': case 'INVESTIGATING': case 'IMPLEMENTING': case 'PARTIAL': return 'warn'
    case 'SUBMITTED': case 'SCHEDULED': case 'MITIGATED': return 'info'
    default: return 'neutral'
  }
}

export function StatusChip({ status, label }: { status: string; label: string }) {
  return <Chip tone={statusTone(status)}>{label}</Chip>
}
