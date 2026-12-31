// src/pages/billing/parts.tsx — the pieces that the Billing and Marketplace screens share.
import { createElement, useEffect, useRef, type ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { useQueryClient, type UseQueryResult } from '@tanstack/react-query'
import Chip from '../../components/ui/Chip'
import { ErrorState } from '../../components/ui/ErrorState'
import { FactTable } from '../../components/ui/FactTable'
import { Skeleton } from '../../components/ui/Skeleton'
import { moduleIcon, moduleTone } from '../../navigation/moduleCatalogue'
import { errorMessage } from '../../store/toast.store'
import type { ChangeResult, Money, ModuleState, SoldModule } from './billing.api'
import { STATES, rand } from './billing.format'

/** Loading, failed or there. What was loaded before stays on the screen while it is read again. Try again reads everything on the page that failed. */
export function Loaded<T>({ query, what, children }: { query: Pick<UseQueryResult<T>, 'data' | 'isError' | 'error' | 'refetch' | 'isFetching'>; what: string; children: (data: T) => ReactNode }) {
  const qc = useQueryClient()
  if (query.data !== undefined && query.data !== null) return <>{children(query.data)}</>
  if (query.isError && !query.isFetching) return <ErrorState title={`We could not load ${what}`} error={query.error} onRetry={() => { void qc.refetchQueries({ type: 'active', predicate: q => q.state.status === 'error' }) }} />
  return <Skeleton shape="rows" count={3} label={`Loading ${what}`} />
}

export function Notice({ tone, children, role }: { tone: 'warn' | 'bad' | 'info' | 'ok'; children: ReactNode; role?: 'alert' | 'status' }) {
  return <div className={`hf-bill-notice ${tone}`} role={role}>{children}</div>
}

/** What went wrong with something the person just did. It stays until they try again; nothing pops up over the page. */
export const Failure = ({ error }: { error: unknown }) => error ? <Notice tone="bad" role="alert"><span>{errorMessage(error)}</span></Notice> : null

export function ModuleIcon({ module }: { module: Pick<SoldModule, 'icon' | 'colour'> | undefined }) {
  const tone = moduleTone(module?.colour)
  return <span className="hf-bill-icon" aria-hidden="true" style={{ background: tone.bg, color: tone.color }}>{createElement(moduleIcon(module?.icon), { size: 19 })}</span>
}

export const StateChip = ({ state }: { state: ModuleState }) => <Chip tone={STATES[state][1]}>{STATES[state][0]}</Chip>

/** Both amounts, the one with VAT at least as large. */
export function Price({ money, from = false, per = 'month', free = false }: { money: Money | null; from?: boolean; per?: string; free?: boolean }) {
  if (free) return <span className="hf-bill-price">Free</span>
  if (!money) return <span className="hf-bill-muted">Price not set yet</span>
  return (
    <span>
      <span className="hf-bill-price">{from ? 'From ' : ''}{rand(money.incVat)}</span> <span>a {per} incl. VAT</span>
      <span className="hf-bill-muted" style={{ display: 'block' }}>{rand(money.exVat)} excl. VAT</span>
    </span>
  )
}

/** The effect on the money, as the server worked it out. */
export function MoneyTable({ result, vatPercent }: { result: ChangeResult; vatPercent: string | undefined }) {
  const row = (label: string, m: Money, strong = false) => ({ key: label, strong, cells: [label, rand(m.exVat), rand(m.vat), rand(m.incVat)] })
  const less = Number(result.difference.exVat) < 0
  return (
    <FactTable caption="What it does to the price" columns={[{ title: 'Amount', quiet: true }, { title: 'Excl. VAT', number: true }, { title: `VAT${vatPercent ? ` ${vatPercent}%` : ''}`, number: true }, { title: 'Incl. VAT', number: true }]}
      rows={[
        row('Next month, as it is', result.current), row(less ? 'Less' : 'Added', result.difference), row('Next month, with this change', result.next, true),
        row(result.chargeNow.reason ? `Charged today, ${result.chargeNow.reason}` : 'Charged today', result.chargeNow),
      ]} />
  )
}

/** A heading that takes the focus when a step or a result replaces what was there, so that a keyboard or screen reader follows. */
export function StepHeading({ children }: { children: ReactNode }) {
  const ref = useRef<HTMLHeadingElement>(null)
  useEffect(() => { ref.current?.focus() }, [])
  return <h2 ref={ref} tabIndex={-1}>{children}</h2>
}

export const NoRight = ({ what }: { what: string }) => <p className="hf-bill-muted">You can look, but not change this. Ask the person who manages billing to {what}.</p>

export const ButtonLink = ({ to, kind = 'secondary', children, label }: { to: string; kind?: 'primary' | 'secondary'; children: ReactNode; label?: string }) =>
  <Link to={to} className={`hf-btn ${kind}`} aria-label={label}>{children}</Link>
