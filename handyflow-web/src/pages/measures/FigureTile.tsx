// src/pages/measures/FigureTile.tsx — one figure of a measure. It opens the records behind it. Nothing recorded, not for a branch and too slow each say so in words; none of them looks like zero.
import StatTile from '../../components/ui/StatTile'
import type { Definition, Figure, Pick } from './measures.api'
import { change, pageOf, say } from './measures.logic'

export function FigureTile({ about, figure, pick }: { about: Definition; figure: Figure; pick: Pick }) {
  const c = change(about, figure), there = figure.state === 'VALUE' && figure.value !== null
  return <StatTile label={`${about.name}${about.period === 'NOW' ? ', now' : ''}`} value={there ? say(about.unit, figure.value!) : null} hint={there ? c?.words : figure.note ?? undefined} tone={c?.tone} to={pageOf(about.key, pick)} />
}
