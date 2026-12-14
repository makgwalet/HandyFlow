// An in-app "are you sure?" that replaces the browser's confirm(): ask() resolves true or false, and the component
// renders {dialog} once. Only one question can be open at a time.
import { useCallback, useRef, useState, type ReactNode } from 'react'
import { ConfirmModal } from '../tasks/tasks.ui'

export interface ConfirmOptions { title: string; message: string; confirmLabel?: string; danger?: boolean }

export function useConfirm(): { ask: (o: ConfirmOptions) => Promise<boolean>; dialog: ReactNode } {
  const [open, setOpen] = useState<ConfirmOptions | null>(null)
  const resolver = useRef<((yes: boolean) => void) | null>(null)

  const ask = useCallback((o: ConfirmOptions) => new Promise<boolean>(resolve => {
    resolver.current?.(false)              // a second question closes the first as "no"
    resolver.current = resolve
    setOpen(o)
  }), [])

  const done = (yes: boolean) => { resolver.current?.(yes); resolver.current = null; setOpen(null) }

  const dialog = open
    ? <ConfirmModal title={open.title} message={open.message} confirmLabel={open.confirmLabel} danger={open.danger}
        onConfirm={() => done(true)} onCancel={() => done(false)} />
    : null
  return { ask, dialog }
}
