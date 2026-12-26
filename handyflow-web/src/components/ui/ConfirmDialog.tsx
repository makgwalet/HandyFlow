// src/components/ui/ConfirmDialog.tsx — a yes-or-no question. ConfirmDialog stays open while the answer is carried out and shows why it failed; ask() is the short way.
import type { ReactNode } from 'react'
import { errorMessage } from '../../store/toast.store'
import { Dialog } from './Dialog'
import { useAskStore } from './ask'

export function ConfirmDialog({ title, children, yes, no = 'Cancel', danger = false, busy = false, error, onYes, onNo }: {
  title: string; children?: ReactNode; yes: string; no?: string; danger?: boolean; busy?: boolean; error?: unknown; onYes: () => void; onNo: () => void
}) {
  return (
    <Dialog role="alertdialog" title={title} onClose={onNo} busy={busy} actions={<>
      {/* The careful answer has the focus. */}
      <button type="button" className="hf-btn secondary" data-autofocus disabled={busy} onClick={onNo}>{no}</button>
      <button type="button" className={`hf-btn ${danger ? 'danger' : 'primary'}`} disabled={busy} onClick={onYes}>{busy ? 'One moment…' : yes}</button>
    </>}>
      {children}
      {!!error && <div role="alert" className="hf-say bad">{typeof error === 'string' ? error : errorMessage(error)}</div>}
    </Dialog>
  )
}

/** Shows the questions of ask(). Once, in App. */
export function AskHost() {
  const { question: q, answer } = useAskStore()
  if (!q || !answer) return null
  return <ConfirmDialog key={q.title} title={q.title} yes={q.yes} no={q.no} danger={q.danger} onYes={() => answer(true)} onNo={() => answer(false)}>{typeof q.text === 'string' ? <p>{q.text}</p> : q.text}</ConfirmDialog>
}
