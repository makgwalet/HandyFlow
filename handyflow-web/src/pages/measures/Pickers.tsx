// src/pages/measures/Pickers.tsx — period and branch, at the top of the home page and of each measure.
import { SelectField } from '../../components/ui/fields'
import type { Period, Place } from './measures.api'

export function Pickers({ periods, period, onPeriod, units, unit, onUnit, showPeriod = true }: { periods: Period[]; period: string; onPeriod: (p: string) => void; units: Place[]; unit: string; onUnit: (u: string) => void; showPeriod?: boolean }) {
  return (
    <div className="hf-pickers" role="group" aria-label="What the figures cover">
      {showPeriod && <SelectField label="Period" value={period} onChange={onPeriod} options={periods.map(p => ({ value: p.key, label: p.label }))} />}
      {(units.length > 1 || unit) && <SelectField label="Branch" value={unit} onChange={onUnit} none="All that I may see" options={units.map(u => ({ value: u.id, label: u.name }))} />}
    </div>
  )
}
