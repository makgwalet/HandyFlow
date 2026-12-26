// src/components/ui/StatTile.tsx — one headline number. It opens the records behind it, and "no data yet" does not look like zero.
import type { ReactNode } from 'react'
import { Link } from 'react-router-dom'
import type { ChipTone } from './Chip'
import { toneColor } from './Chip'
import './ui.css'

export default function StatTile({ label, value, hint, icon, tone = 'neutral', to, loading = false }: {
  label: string
  /** null or undefined: there is nothing to count yet, or it could not be loaded. Zero is a number like any other. */
  value: ReactNode
  hint?: string; icon?: ReactNode; tone?: ChipTone
  /** The list of the records that were counted. */
  to?: string
  loading?: boolean
}) {
  const none = value === null || value === undefined
  const body = <>
    {icon && <span className="icon" aria-hidden="true" style={{ color: tone === 'neutral' ? undefined : toneColor(tone) }}>{icon}</span>}
    <span className="what">
      <span className="value" style={{ color: none || tone === 'neutral' ? undefined : toneColor(tone) }}>{loading ? <span className="wait"><span className="hf-sr-only">Loading</span></span> : none ? <><span aria-hidden="true">–</span><span className="hf-sr-only">No data</span></> : value}</span>
      <span className="label">{label}</span>
      {(hint || (none && !loading)) && <span className="note">{none && !loading ? hint ?? 'No data yet' : hint}</span>}
    </span>
  </>
  return to ? <Link to={to} className="hf-tile">{body}</Link> : <div className="hf-tile">{body}</div>
}
