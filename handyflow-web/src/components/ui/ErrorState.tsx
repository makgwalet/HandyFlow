// src/components/ui/ErrorState.tsx — something could not be shown: what to do about it, the reference for support, and Try again.
import { AlertCircle } from 'lucide-react'
import { errorMessage } from '../../store/toast.store'
import './ui.css'

/** The server's reference of a failed request. It is in the server log beside what went wrong. */
function errorReference(error: unknown): string | null {
  const headers = (error as { response?: { headers?: Record<string, unknown> } } | null)?.response?.headers
  const ref = headers?.['x-reference']
  return typeof ref === 'string' && ref ? ref : null
}

export function ErrorState({ title, text, error, onRetry, retrying = false }: {
  title: string
  /** What to do. Left out, it comes from the error. */
  text?: string
  error?: unknown
  onRetry?: () => void
  retrying?: boolean
}) {
  const reference = errorReference(error)
  return (
    <div role="alert" className="hf-state bad">
      <AlertCircle size={22} aria-hidden="true" />
      <strong>{title}</strong>
      <p>{text ?? errorMessage(error)}</p>
      {reference && <p className="ref">Reference for support: <code>{reference}</code></p>}
      {onRetry && <button type="button" className="hf-btn secondary" disabled={retrying} onClick={onRetry}>{retrying ? 'Trying again…' : 'Try again'}</button>}
    </div>
  )
}
