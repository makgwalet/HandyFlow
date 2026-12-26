// src/components/ui/Form.tsx — fields in groups of at most seven, a summary of what is wrong when saving, and a question before unsaved work is lost.
//
//   const form = useForm({ initial, check, save })
//   <Form form={form}>
//     <Fields title="Address"><TextField label="Street" {...form.field('street')} /> …</Fields>
//     <FormActions form={form} save="Save address" />
//   </Form>
import { Children, useEffect, useRef, type ReactNode } from 'react'
import { useNavigate } from 'react-router-dom'
import { errorMessage } from '../../store/toast.store'
import { ask } from './ask'
import { useUnsavedInDialog } from './Dialog'
import type { FormState } from './useForm'
import './ui.css'

/** Asks before the tab is closed, reloaded, or left by a link of the app. The Back button of the browser is not covered: the router we use cannot hold it. */
function useKeepUnsaved(dirty: boolean) {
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

export function Form({ form, children, label }: { form: FormState; children: ReactNode; label?: string }) {
  const summary = useRef<HTMLDivElement>(null)
  useKeepUnsaved(form.dirty && !form.saving)
  useEffect(() => { if (form.refused) summary.current?.focus() }, [form.refused])
  return (
    <form className="hf-form2" noValidate aria-label={label} aria-busy={form.saving} onSubmit={e => { e.preventDefault(); e.stopPropagation(); void form.submit() }}>
      {form.refused > 0 && form.wrongFields.length > 0 && (
        <div ref={summary} tabIndex={-1} role="alert" className="hf-say bad">
          <strong>{form.wrongFields.length === 1 ? 'One thing to put right' : `${form.wrongFields.length} things to put right`}</strong>
          <ul>{form.wrongFields.map(w => <li key={w.id}><a href={`#${w.id}`} onClick={e => { e.preventDefault(); document.getElementById(w.id)?.focus() }}>{w.text}</a></li>)}</ul>
        </div>
      )}
      {children}
    </form>
  )
}

const MOST_FIELDS = 7

export function Fields({ title, hint, children }: { title?: string; hint?: ReactNode; children: ReactNode }) {
  if (import.meta.env.DEV && Children.toArray(children).length > MOST_FIELDS) console.error(`Fields${title ? ` "${title}"` : ''} has more than ${MOST_FIELDS} fields. Split it: people lose their way in a longer group.`)
  return (
    <fieldset className="hf-fields">
      {title && <legend>{title}</legend>}
      {hint && <p className="hint">{hint}</p>}
      <div className="grid">{children}</div>
    </fieldset>
  )
}

/** What went wrong while saving, and the buttons, the main one on the right. */
export function FormActions({ form, save, saving = 'Saving…', cancel, onCancel, saved, always = false }: {
  form: FormState; save: string; saving?: string; cancel?: string; onCancel?: () => void
  /** Said beside the button after it worked. */
  saved?: string
  /** The button also works when nothing was changed, as when something new is made. */
  always?: boolean
}) {
  return (
    <>
      {!!form.failure && <div role="alert" className="hf-say bad">{errorMessage(form.failure)}</div>}
      <div className="hf-form2-actions">
        <span role="status">{saved && form.saved > 0 && !form.dirty && !form.saving ? saved : ''}</span>
        {onCancel && <button type="button" className="hf-btn secondary" disabled={form.saving} onClick={onCancel}>{cancel ?? 'Cancel'}</button>}
        <button type="submit" className="hf-btn primary" disabled={form.saving || (!always && !form.dirty)}>{form.saving ? saving : save}</button>
      </div>
    </>
  )
}
