// src/pages/portal/PortalTable.tsx — a list that is read from the server: waiting, failed, empty, or a table that a phone can scroll sideways.
import type { ReactNode } from 'react'
import type { UseQueryResult } from '@tanstack/react-query'
import { portalError } from '../../api/portalClient'
import { EmptyState } from '../../components/ui/EmptyState'
import { ErrorState } from '../../components/ui/ErrorState'
import { Skeleton } from '../../components/ui/Skeleton'

type Query = Pick<UseQueryResult<unknown>, 'isLoading' | 'isError' | 'error' | 'refetch'>

/** The data when it is there; until then what to show in its place. */
export function PortalWait({ query: q, what, children }: { query: Query; what: string; children: () => ReactNode }) {
  if (q.isLoading) return <Skeleton shape="rows" />
  if (q.isError) return <ErrorState title={`${what} could not be loaded`} text={portalError(q.error)} onRetry={() => void q.refetch()} />
  return <>{children()}</>
}

export function PortalTable<T>({ query, rows, what, empty, emptyText, head, numbers = [], id, cells }: {
  query: Query; rows: T[] | undefined
  /** For the message when it fails: "Your invoices". */
  what: string
  empty: string; emptyText?: string; head: string[]
  /** The columns with amounts, counted from 0. */
  numbers?: number[]
  id: (row: T) => string; cells: (row: T) => ReactNode[]
}) {
  const right = (i: number) => numbers.includes(i) ? 'num' : undefined
  return (
    <PortalWait query={query} what={what}>{() => !rows?.length ? <div className="hf-portal-card"><EmptyState title={empty} text={emptyText} /></div> : (
      <div className="hf-portal-card flush"><div className="hf-portal-scroll"><table className="hf-portal-table">
        <thead><tr>{head.map((h, i) => <th key={h} scope="col" className={right(i)}>{h}</th>)}</tr></thead>
        <tbody>{rows.map(r => <tr key={id(r)}>{cells(r).map((c, i) => <td key={i} className={right(i)}>{c}</td>)}</tr>)}</tbody>
      </table></div></div>
    )}</PortalWait>
  )
}
