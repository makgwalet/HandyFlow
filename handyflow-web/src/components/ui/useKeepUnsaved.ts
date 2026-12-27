// src/components/ui/useKeepUnsaved.ts — a question before unsaved work is lost.
import { useEffect } from 'react'
import { useNavigate } from 'react-router-dom'
import { ask } from './ask'
import { useUnsavedInDialog } from './Dialog'

/** Asks before the tab is closed, reloaded, or left by a link of the app. The Back button of the browser is not covered: the router we use cannot hold it. */
export function useKeepUnsaved(dirty: boolean) {
  const navigate = useNavigate(), inDialog = useUnsavedInDialog()
  useEffect(() => { inDialog?.(dirty) }, [dirty, inDialog])
  useEffect(() => {
    if (!dirty) return
    const onLeave = (e: BeforeUnloadEvent) => { e.preventDefault() }
    const onClick = (e: MouseEvent) => {
      const a = (e.target as Element | null)?.closest?.('a[href]') as HTMLAnchorElement | null
      if (!a || a.target === '_blank' || a.hasAttribute('download') || a.origin !== location.origin || e.button !== 0 || e.metaKey || e.ctrlKey || e.shiftKey || e.altKey) return
      if (a.pathname === location.pathname && a.search === location.search) return
      e.preventDefault()
      e.stopPropagation()
      void ask({ title: 'Leave without saving?', text: 'What you changed on this page is not saved.', yes: 'Leave without saving', no: 'Stay here', danger: true })
        .then(yes => { if (yes) navigate(a.pathname + a.search + a.hash) })
    }
    window.addEventListener('beforeunload', onLeave)
    document.addEventListener('click', onClick, true)
    return () => { window.removeEventListener('beforeunload', onLeave); document.removeEventListener('click', onClick, true) }
  }, [dirty, navigate])
}
