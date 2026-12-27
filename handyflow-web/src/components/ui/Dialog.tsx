// src/components/ui/Dialog.tsx — a question or a short form over the page. The focus stays inside, Escape closes, the main action is on the right.
import { createContext, useCallback, useContext, useEffect, useId, useMemo, useRef, useState, type KeyboardEvent, type ReactNode } from 'react'
import { createPortal } from 'react-dom'
import { X } from 'lucide-react'
import './ui.css'

const FOCUSABLE = 'a[href], button:not([disabled]), input:not([disabled]):not([type="hidden"]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])'

/** The dialogs that are open, the last one on top. The page behind them cannot be reached or scrolled. */
const open: string[] = []
let scrollBefore = ''
function holdPage(id: string): () => void {
  const root = document.getElementById('root')
  if (open.length === 0) scrollBefore = document.body.style.overflow
  open.push(id)
  root?.setAttribute('inert', '')
  document.body.style.overflow = 'hidden'
  return () => {
    open.splice(open.indexOf(id), 1)
    if (open.length > 0) return
    root?.removeAttribute('inert')
    document.body.style.overflow = scrollBefore
  }
}

const Unsaved = createContext<((unsaved: boolean) => void) | null>(null)
/** For a form in a dialog: closing then asks first. */
export const useUnsavedInDialog = () => useContext(Unsaved)

export interface DialogProps {
  title: string
  onClose: () => void
  children?: ReactNode
  /** Buttons, the main one last. A form in the dialog brings its own. */
  actions?: ReactNode
  wide?: boolean
  /** At the right side, over the full height, for something to look at beside the page. */
  side?: boolean
  /** Something is being sent: it cannot be closed now. */
  busy?: boolean
  role?: 'dialog' | 'alertdialog'
}

/** Open while it is on the page: `{open && <Dialog …>}`. The focus goes back to where it was. */
export function Dialog({ title, onClose, children, actions, wide = false, side = false, busy = false, role = 'dialog' }: DialogProps) {
  const id = useId(), box = useRef<HTMLDivElement>(null)
  const unsaved = useRef(false)
  const [asking, setAsking] = useState(false)
  const setUnsaved = useCallback((u: boolean) => { unsaved.current = u }, [])

  useEffect(() => {
    const before = document.activeElement as HTMLElement | null, letGo = holdPage(id)
    const el = box.current!
    if (!el.contains(document.activeElement)) (el.querySelector<HTMLElement>('[data-autofocus], .hf-dialog-body input:not([type="hidden"]), .hf-dialog-body select, .hf-dialog-body textarea') ?? el).focus()
    return () => { letGo(); if (before?.isConnected) before.focus() }
  }, [id])

  const close = useMemo(() => () => { if (busy) return; if (unsaved.current) setAsking(true); else onClose() }, [busy, onClose])

  function onKeyDown(e: KeyboardEvent) {
    if (open[open.length - 1] !== id) return
    if (e.key === 'Escape' && !e.defaultPrevented) { e.preventDefault(); e.stopPropagation(); if (asking) setAsking(false); else close(); return }
    if (e.key !== 'Tab') return
    const all = [...box.current!.querySelectorAll<HTMLElement>(FOCUSABLE)]
    if (all.length === 0) { e.preventDefault(); return }
    const first = all[0], last = all[all.length - 1], at = document.activeElement
    if (e.shiftKey && (at === first || at === box.current)) { e.preventDefault(); last.focus() }
    else if (!e.shiftKey && at === last) { e.preventDefault(); first.focus() }
  }

  return createPortal(
    <div className={`hf-dialog-back${side ? ' side' : ''}`}>
      <div ref={box} role={role} aria-modal="true" aria-labelledby={`${id}t`} tabIndex={-1} className={`hf-dialog${wide ? ' wide' : ''}${side ? ' side' : ''}`} onKeyDown={onKeyDown}>
        <header><h2 id={`${id}t`}>{title}</h2><button type="button" className="hf-icon" aria-label="Close" disabled={busy} onClick={close}><X size={18} aria-hidden="true" /></button></header>
        <Unsaved.Provider value={setUnsaved}><div className="hf-dialog-body">{children}</div></Unsaved.Provider>
        {asking ? (
          <footer role="alert"><span>What you typed is not saved.</span><button type="button" className="hf-btn secondary" onClick={onClose}>Close without saving</button><button type="button" className="hf-btn primary" autoFocus onClick={() => setAsking(false)}>Keep editing</button></footer>
        ) : actions && <footer>{actions}</footer>}
      </div>
    </div>, document.body)
}
