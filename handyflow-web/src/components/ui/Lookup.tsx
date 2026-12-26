// src/components/ui/Lookup.tsx — finds one record: a customer, an employee, a vehicle. A combobox after the WAI-ARIA pattern; the search runs on the server.
//
//   <Lookup label="Customer" kind="customers" value={customer} onChange={setCustomer} search={searchCustomers} />
//
// Opens with the last five picks and then the common ones. Searches after 250 ms, from two characters (one with `code`), twenty at a time and more on scroll.
// Answers are kept for a minute, per company and person. A fixed list of about thirty or fewer is a SelectField instead.
import { useEffect, useId, useRef, useState, type KeyboardEvent, type ReactNode } from 'react'
import { useInfiniteQuery, useQuery } from '@tanstack/react-query'
import { ChevronDown, X } from 'lucide-react'
import { useAuthStore } from '../../store/auth.store'
import { errorMessage } from '../../store/toast.store'
import Chip from './Chip'
import { Field } from './fields'
import './ui.css'

export interface LookupItem {
  id: string
  name: string
  /** One line that tells twins apart: a number, a town, a date of birth. */
  detail?: string | null
  /** Shown beside the name, for example "On leave". */
  status?: string | null
  /** Cannot be chosen any more. One that was chosen earlier is still shown, marked. */
  inactive?: boolean
}

export interface LookupProps {
  label: string
  /** What is looked for, in the plural: it names the recent picks and the answers that are kept, so it is the same everywhere: "customers". */
  kind: string
  value: LookupItem | null
  onChange: (item: LookupItem | null) => void
  search: (text: string, page: number) => Promise<{ items: LookupItem[]; more: boolean }>
  /** Shown under the recent picks before anything is typed. */
  common?: () => Promise<LookupItem[]>
  /** Also search from one character: for short codes. */
  code?: boolean
  /** Offered when nothing was found, to someone who may. */
  onCreate?: (text: string) => void
  hint?: ReactNode
  problem?: string | null
  id?: string
  placeholder?: string
  disabled?: boolean
  required?: boolean
  full?: boolean
  onBlur?: () => void
}

const WAIT_MS = 250, KEEP_MS = 60_000, RECENT = 5, COMMON = 5

const recentKey = (kind: string, who: string) => `hf-recent:${kind}:${who}`
function readRecent(key: string): LookupItem[] {
  try { const v: unknown = JSON.parse(localStorage.getItem(key) ?? '[]'); return Array.isArray(v) ? v.filter(i => typeof i?.id === 'string' && typeof i?.name === 'string').slice(0, RECENT) : [] } catch { return [] }
}
function addRecent(key: string, item: LookupItem) {
  try { localStorage.setItem(key, JSON.stringify([item, ...readRecent(key).filter(i => i.id !== item.id)].slice(0, RECENT))) } catch { /* the list then starts with the common ones */ }
}

export function Lookup({ label, kind, value, onChange, search, common, code = false, onCreate, hint, problem, id: given, placeholder, disabled, required, full, onBlur }: LookupProps) {
  const own = useId(), id = given ?? own
  const who = useAuthStore(s => s.user ? `${s.user.tenantId}:${s.user.userId}` : '-')
  const [open, setOpen] = useState(false)
  const [text, setText] = useState('')
  const [asked, setAsked] = useState('')
  const [at, setAt] = useState(-1)
  const list = useRef<HTMLUListElement>(null), input = useRef<HTMLInputElement>(null)

  useEffect(() => { const t = window.setTimeout(() => { setAsked(text.trim()); setAt(-1) }, WAIT_MS); return () => window.clearTimeout(t) }, [text])
  const searching = asked.length >= (code ? 1 : 2)
  const found = useInfiniteQuery({
    queryKey: ['lookup', kind, who, asked], enabled: open && searching, staleTime: KEEP_MS, gcTime: KEEP_MS, initialPageParam: 0,
    queryFn: ({ pageParam }) => search(asked, pageParam), getNextPageParam: (last, all) => last.more ? all.length : undefined,
  })
  const usual = useQuery({ queryKey: ['lookup', kind, who, 'common'], enabled: open && !!common, staleTime: KEEP_MS, gcTime: KEEP_MS, queryFn: () => common!() })

  const recent = open && !searching ? readRecent(recentKey(kind, who)) : []
  const often = (usual.data ?? []).filter(c => !recent.some(r => r.id === c.id)).slice(0, COMMON)
  const items = searching ? found.data?.pages.flatMap(p => p.items) ?? [] : [...recent, ...often]
  const waiting = text.trim() !== asked || (searching && found.isPending)
  const create = onCreate && searching && !waiting && !found.isError && items.length === 0
  const count = items.length + (create ? 1 : 0)
  const optionId = (i: number) => `${id}-o${i}`

  useEffect(() => { if (at >= 0) document.getElementById(`${id}-o${at}`)?.scrollIntoView?.({ block: 'nearest' }) }, [at, id])

  const close = () => { setOpen(false); setText(''); setAsked(''); setAt(-1) }
  const choose = (i: number) => {
    if (i === items.length && create) { const t = asked; close(); onCreate(t); return }
    const item = items[i]
    if (!item || item.inactive) return
    addRecent(recentKey(kind, who), item)
    onChange(item)
    close()
  }
  const more = () => { if (searching && found.hasNextPage && !found.isFetchingNextPage) void found.fetchNextPage() }

  function onKeyDown(e: KeyboardEvent) {
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      e.preventDefault()
      if (!open) { setOpen(true); return }
      if (count === 0) return
      const next = e.key === 'ArrowDown' ? Math.min(at + 1, count - 1) : at <= 0 ? count - 1 : at - 1
      setAt(next)
      if (next >= items.length - 3) more()
    } else if (open && at >= 0 && e.key === 'Home') { e.preventDefault(); setAt(0) }
    else if (open && at >= 0 && e.key === 'End') { e.preventDefault(); setAt(count - 1) }
    else if (open && e.key === 'Enter') { e.preventDefault(); if (at >= 0) choose(at); else if (count === 1) choose(0) }
    // Closes the list only, and not the dialog that the field is in.
    else if (open && e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); close() }
  }

  const says = !open ? '' : waiting ? 'Searching' : found.isError && searching ? '' : count === 0 ? (searching ? 'Nothing found' : '') : `${items.length}${found.hasNextPage && searching ? ' or more' : ''} to choose from`
  const heading = (i: number) => searching ? null : i === 0 && recent.length > 0 ? 'Recent' : i === recent.length && often.length > 0 ? 'Common' : null

  return (
    <Field {...{ id, label, hint, problem, full }}>
      <div className="hf-lookup" onBlur={e => { if (!e.currentTarget.contains(e.relatedTarget)) { if (open) close(); onBlur?.() } }}>
        <input ref={input} id={id} type="text" role="combobox" autoComplete="off" disabled={disabled} required={required} placeholder={placeholder ?? 'Type to search'}
          aria-expanded={open} aria-controls={`${id}-list`} aria-autocomplete="list" aria-activedescendant={open && at >= 0 ? optionId(at) : undefined}
          aria-invalid={problem ? true : undefined} aria-describedby={[value && !open && (value.detail || value.inactive) && `${id}v`, hint && `${id}h`, problem && `${id}p`].filter(Boolean).join(' ') || undefined}
          value={open ? text : value?.name ?? ''} onClick={() => setOpen(true)} onChange={e => { setOpen(true); setText(e.target.value) }} onKeyDown={onKeyDown} />
        {value && !disabled && !open
          ? <button type="button" className="hf-icon" aria-label={`Clear ${label}`} onClick={() => { onChange(null); input.current?.focus() }}><X size={16} aria-hidden="true" /></button>
          : <ChevronDown size={16} aria-hidden="true" className="arrow" />}
        {open && (
          <div className="hf-lookup-drop">
            <ul ref={list} id={`${id}-list`} role="listbox" aria-label={label} onScroll={e => { const l = e.currentTarget; if (l.scrollHeight - l.scrollTop - l.clientHeight < 80) more() }}>
              {items.map((item, i) => (
                <li key={item.id} id={optionId(i)} role="option" aria-selected={item.id === value?.id} aria-disabled={item.inactive || undefined} className={i === at ? 'at' : undefined}
                  // The box keeps the focus, so that typing goes on.
                  onMouseDown={e => e.preventDefault()} onMouseMove={() => { if (at !== i) setAt(i) }} onClick={() => choose(i)}>
                  {heading(i) && <span className="group">{heading(i)}</span>}
                  <span className="row"><span><span className="name">{item.name}</span>{item.detail && <span className="detail">{item.detail}</span>}</span>{(item.inactive || item.status) && <Chip>{item.inactive ? 'Inactive' : item.status}</Chip>}</span>
                </li>
              ))}
              {create && <li id={optionId(items.length)} role="option" aria-selected={false} className={at === items.length ? 'at' : undefined} onMouseDown={e => e.preventDefault()} onMouseMove={() => setAt(items.length)} onClick={() => choose(items.length)}>Create “{asked}”</li>}
            </ul>
            {searching && found.isError
              ? <div role="alert" className="note"><span>{errorMessage(found.error)}</span> <button type="button" className="hf-btn secondary" onClick={() => { void found.refetch(); input.current?.focus() }}>Try again</button></div>
              : count === 0 && <div className="note">{waiting ? 'Searching…' : searching ? `Nothing found for “${asked}”.` : `Type ${code ? 'a code or name' : 'at least two letters'}.`}</div>}
          </div>
        )}
        <span role="status" className="hf-sr-only">{says}</span>
      </div>
      {value && !open && (value.detail || value.inactive) && <span className="hint" id={`${id}v`}>{value.detail}{value.inactive && <> <Chip tone="warn">Inactive</Chip></>}</span>}
    </Field>
  )
}
