// src/components/ui/Drop.tsx — a button that opens a small panel under it. Escape, a click elsewhere or tabbing away closes it.
import { useEffect, useId, useRef, useState, type ReactNode } from 'react'
import './ui.css'

export function Drop({ name, label, icon, children }: { name: string; /** When the name alone does not say of what: "More for Thandi". */ label?: string; icon?: ReactNode; children: ReactNode | ((close: () => void) => ReactNode) }) {
  const [open, setOpen] = useState(false), id = useId(), box = useRef<HTMLDivElement>(null), button = useRef<HTMLButtonElement>(null)
  useEffect(() => {
    if (!open) return
    const away = (e: PointerEvent) => { if (!box.current?.contains(e.target as Node)) setOpen(false) }
    document.addEventListener('pointerdown', away)
    return () => document.removeEventListener('pointerdown', away)
  }, [open])
  const close = () => { setOpen(false); button.current?.focus() }
  // eslint-disable-next-line react-hooks/refs -- close() runs when something in the panel is pressed, not while it is drawn
  const inside = open && (typeof children === 'function' ? children(close) : children)
  return (
    <div ref={box} className="hf-drop" onBlur={e => { if (e.relatedTarget && !e.currentTarget.contains(e.relatedTarget)) setOpen(false) }}
      onKeyDown={e => { if (open && e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); close() } }}>
      <button ref={button} type="button" className="hf-btn secondary" aria-label={label} aria-expanded={open} aria-controls={open ? id : undefined} onClick={() => setOpen(o => !o)}>{icon}{name}</button>
      {open && <div id={id} className="panel" role="group" aria-label={label ?? name}>{inside}</div>}
    </div>
  )
}
