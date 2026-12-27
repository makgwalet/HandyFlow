// src/pages/settings/useSettingChanges.ts — the changes of one place that are not saved yet, and saving them together.
import { useState } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { errorMessage, toast } from '../../store/toast.store'
import { settingsApi, useValues, type Problem, type Raw, type Setting, type Value, type Values } from './registry.api'
import { inWords, isChange, problemOf, toChange, type Draft, type Drafts, type Input } from './registry.logic'

interface Refusal { response?: { status?: number; data?: { errorCode?: string; data?: unknown } } }

export function useSettingChanges(scope: string, settings: Setting[]) {
  const qc = useQueryClient(), values = useValues(scope)
  const [drafts, setDrafts] = useState<Drafts>({}), [problems, setProblems] = useState<Record<string, string | null>>({})
  const [saving, setSaving] = useState(false), [failure, setFailure] = useState<string | null>(null)
  // Another place has other values: what was typed for the one before is not for this one. The screen asks before it gets here.
  const [seen, setSeen] = useState(scope)
  if (seen !== scope) { setSeen(scope); setDrafts({}); setProblems({}); setFailure(null) }

  const byKey = new Map(settings.map(s => [s.key, s])), current = new Map((values.data?.values ?? []).map(v => [v.key, v]))
  const list = Object.entries(drafts).flatMap(([key, draft]) => { const setting = byKey.get(key), value = current.get(key); return setting && value && !('input' in draft && !isChange(setting, value, draft.input)) ? [{ setting, value, draft }] : [] })
  const without = <T,>(all: Record<string, T>, key: string) => { const next = { ...all }; delete next[key]; return next }
  const clear = (key: string) => { setDrafts(d => without(d, key)); setProblems(p => without(p, key)) }

  return {
    values, drafts, problems, saving, failure, list,
    /** What is typed but not saved, when it is different from what is there. */
    changed: (key: string): Draft | undefined => list.find(c => c.setting.key === key)?.draft,
    value: (key: string): Value | undefined => current.get(key),
    needReason: list.some(c => c.setting.reason),
    type: (s: Setting, input: Input) => {
      // Also when it equals what is there: somebody may be in the middle of "2, 9, 20".
      setDrafts(d => ({ ...d, [s.key]: { input } }))
      setProblems(p => p[s.key] ? without(p, s.key) : p)
    },
    leave: (s: Setting) => { const d = drafts[s.key], v = current.get(s.key); if (d && 'input' in d) { if (v && !isChange(s, v, d.input)) clear(s.key); else setProblems(p => ({ ...p, [s.key]: problemOf(s, d.input) })) } },
    reset: (s: Setting) => { setDrafts(d => ({ ...d, [s.key]: { reset: true } })); setProblems(p => without(p, s.key)) },
    restore: (s: Setting, version: number, restored: Raw) => { setDrafts(d => ({ ...d, [s.key]: { restore: version, restored } })); setProblems(p => without(p, s.key)) },
    undo: clear,
    discard: () => { setDrafts({}); setProblems({}); setFailure(null) },
    /** @returns the first setting that is wrong, true when all was saved, false when it was refused for another reason */
    save: async (reason: string, startsOn: string | null): Promise<boolean | string> => {
      const wrong = Object.fromEntries(list.flatMap(c => { const p = 'input' in c.draft ? problemOf(c.setting, c.draft.input) : null; return p ? [[c.setting.key, p]] : [] }))
      setProblems(wrong); setFailure(null)
      if (Object.keys(wrong).length) return Object.keys(wrong)[0]
      setSaving(true)
      try {
        const now = await settingsApi.save(scope, { changes: list.map(c => toChange(c.setting, c.value, c.draft)), reason: reason.trim() || null, startsOn })
        if (Array.isArray(now?.values)) qc.setQueryData(['settings', 'values', scope], now)
        setDrafts({}); setProblems({})
        toast.success(startsOn ? 'Saved. It starts on the day you chose.' : 'Settings saved.')
        // The screens of the modules read the same values under names of their own.
        void qc.invalidateQueries()
        return true
      } catch (e) {
        const r = (e as Refusal).response, data = r?.data?.data
        if (r?.data?.errorCode === 'VERSION_CONFLICT' && Array.isArray(data)) {
          const now = data as Value[]
          qc.setQueryData<Values>(['settings', 'values', scope], old => old && { ...old, values: old.values.map(v => now.find(n => n.key === v.key) ?? v) })
          setFailure(`Somebody else changed this in the meantime: ${now.map(n => { const s = byKey.get(n.key); return s ? `${s.label} is now “${inWords(s, n.value)}”` : n.key }).join('; ')}. What you typed is still here. Save again to replace it, or undo yours.`)
          return false
        }
        if (r?.status === 422 && Array.isArray(data)) {
          const all = data as Problem[], known = all.filter(p => byKey.has(p.field))
          setProblems(Object.fromEntries(known.map(p => [p.field, p.message])))
          const rest = all.filter(p => !byKey.has(p.field))
          if (rest.length) setFailure(rest.map(p => p.message).join(' '))
          return known[0]?.field ?? false
        }
        setFailure(errorMessage(e, 'The settings were not saved.'))
        return false
      } finally { setSaving(false) }
    },
  }
}
export type SettingChanges = ReturnType<typeof useSettingChanges>
