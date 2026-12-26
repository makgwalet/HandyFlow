// src/components/ui/Toaster.tsx — a short word that something is done: toast.success('Saved'). Something to act on belongs on the page, not here.
import { useEffect, useRef } from 'react'
import { createPortal } from 'react-dom'
import { AlertCircle, CheckCircle2, Info, X } from 'lucide-react'
import { useToastStore, type Toast, type ToastKind } from '../../store/toast.store'
import './ui.css'

const ICON: Record<ToastKind, typeof Info> = { success: CheckCircle2, error: AlertCircle, info: Info }
/** Errors stay longer: they are the ones people need time to read. */
const STAYS_MS: Record<ToastKind, number> = { success: 4000, info: 5000, error: 9000 }

function One({ t }: { t: Toast }) {
  const dismiss = useToastStore(s => s.dismiss), Icon = ICON[t.kind]
  const timer = useRef<number | undefined>(undefined)
  const go = () => { window.clearTimeout(timer.current); timer.current = window.setTimeout(() => dismiss(t.id), STAYS_MS[t.kind]) }
  const hold = () => window.clearTimeout(timer.current)
  useEffect(() => { go(); return hold })
  return (
    <div className={`hf-toast ${t.kind}`} onMouseEnter={hold} onMouseLeave={go} onFocus={hold} onBlur={go}>
      <Icon size={17} aria-hidden="true" /><span>{t.message}</span>
      <button type="button" className="hf-icon" aria-label="Dismiss" onClick={() => dismiss(t.id)}><X size={15} aria-hidden="true" /></button>
    </div>
  )
}

/** Once, in App. The two live regions are always on the page: a screen reader only speaks what is added to a region that was there before. */
export function Toaster() {
  const toasts = useToastStore(s => s.toasts)
  const urgent = toasts.filter(t => t.kind === 'error'), calm = toasts.filter(t => t.kind !== 'error')
  return createPortal(
    <div className="hf-toasts">
      <div role="alert">{urgent.map(t => <One key={t.id} t={t} />)}</div>
      <div role="status">{calm.map(t => <One key={t.id} t={t} />)}</div>
    </div>, document.body)
}
