// src/components/ui/EmptyState.tsx — a list with nothing in it: why it is empty, and one thing to do about it.
import type { ReactNode } from 'react'
import './ui.css'

export function EmptyState({ icon, title, text, action }: { icon?: ReactNode; title: string; text?: string; /** One action. */ action?: ReactNode }) {
  return (
    <div className="hf-state">
      {icon && <div aria-hidden="true" className="icon">{icon}</div>}
      <strong>{title}</strong>
      {text && <p>{text}</p>}
      {action}
    </div>
  )
}
