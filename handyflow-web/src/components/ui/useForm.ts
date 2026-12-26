// src/components/ui/useForm.ts — what a form holds: a field is checked when the person leaves it, its problem goes while they type, and saving checks everything.
import { useCallback, useId, useMemo, useRef, useState } from 'react'

export type Values = Record<string, string | boolean>
export type Problems<V> = Partial<Record<keyof V, string | null | undefined | false>>

const same = (a: Values, b: Values) => JSON.stringify(a) === JSON.stringify(b)

const words = (p: unknown) => typeof p === 'string' && p ? p : null

export interface FormOptions<V extends Values> {
  /** What is there now. When the server's answer changes it, an untouched form follows; one with unsaved changes is left alone. */
  initial: V
  /** Problem per field, in words. Only the ones that are wrong. */
  check?: (values: V) => Problems<V>
  /** Saves. A rejection is shown above the buttons, and nothing that was typed is lost. */
  save: (values: V) => Promise<unknown>
}

export function useForm<V extends Values>({ initial, check, save }: FormOptions<V>) {
  const formId = useId()
  const [base, setBase] = useState(initial)
  const [values, setValues] = useState(initial)
  const [problems, setProblems] = useState<Problems<V>>({})
  const [saving, setSaving] = useState(false)
  const [failure, setFailure] = useState<unknown>(null)
  const [saved, setSaved] = useState(0)
  /** Goes up at every refused save, so that the summary takes the focus again. */
  const [refused, setRefused] = useState(0)
  const running = useRef(false)

  const dirty = !same(values, base)
  // Compared by content, because most callers make the object anew at every render.
  const key = JSON.stringify(initial), [seen, setSeen] = useState(key)
  if (seen !== key) {
    setSeen(key)
    if (!dirty) { setBase(initial); setValues(initial) }
  }

  const set = useCallback(<K extends keyof V>(name: K, value: V[K]) => {
    setValues(v => ({ ...v, [name]: value }))
    setProblems(p => p[name] ? { ...p, [name]: undefined } : p)
  }, [])
  const leave = (name: keyof V) => { if (check) setProblems(p => ({ ...p, [name]: check(values)[name] })) }

  const submit = async () => {
    if (running.current) return false
    const wrong = check?.(values) ?? {}
    setProblems(wrong)
    setFailure(null)
    if (Object.values(wrong).some(Boolean)) { setRefused(n => n + 1); return false }
    running.current = true
    setSaving(true)
    try {
      await save(values)
      setBase(values)
      setSaved(n => n + 1)
      return true
    } catch (e) { setFailure(e); return false } finally { running.current = false; setSaving(false) }
  }

  const idOf = (name: keyof V) => `${formId}-${String(name)}`
  const wrongFields = useMemo(() => (Object.keys(problems) as (keyof V)[]).filter(n => problems[n]).map(n => ({ id: `${formId}-${String(n)}`, text: String(problems[n]) })), [problems, formId])

  return {
    values, set, submit, dirty, saving, saved, failure, refused, wrongFields,
    /** Back to what was saved last. */
    reset: () => { setValues(base); setProblems({}); setFailure(null) },
    /** Everything a text, select or textarea field needs. */
    field: (name: { [K in keyof V]: V[K] extends string ? K : never }[keyof V] & keyof V) => ({
      id: idOf(name), value: values[name] as string, problem: words(problems[name]),
      onChange: (v: string) => set(name, v as V[typeof name]), onBlur: () => leave(name),
    }),
    /** The same for a tick box. */
    tick: (name: { [K in keyof V]: V[K] extends boolean ? K : never }[keyof V] & keyof V) => ({
      id: idOf(name), checked: values[name] as boolean, problem: words(problems[name]), onChange: (v: boolean) => set(name, v as V[typeof name]),
    }),
  }
}

export type FormState = Pick<ReturnType<typeof useForm<Values>>, 'submit' | 'dirty' | 'saving' | 'saved' | 'failure' | 'refused' | 'wrongFields'>
