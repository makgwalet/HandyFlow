// src/pages/measures/ArrangeHome.tsx — which figures are on a home page, and in which order. Everybody arranges their own; who manages the settings also sets the page of a role.
// Buttons and not dragging, so that it works with a keyboard and on a phone.
import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowDown, ArrowUp, X } from 'lucide-react'
import { Dialog } from '../../components/ui/Dialog'
import { SelectField } from '../../components/ui/fields'
import { usePermission } from '../../hooks/usePermission'
import { Failure, Loaded } from '../billing/parts'
import { HOME, measuresApi, type Choice, type Home } from './measures.api'
import { MODULES, move } from './measures.logic'

export const MOST = 6

export function ArrangeHome({ home, onClose }: { home: Home; onClose: () => void }) {
  const manages = usePermission('SETTINGS_MANAGE'), qc = useQueryClient()
  const [whose, setWhose] = useState('')
  const roles = useQuery({ queryKey: [HOME, 'roles'], queryFn: measuresApi.roles, enabled: manages })
  const save = useMutation({ mutationFn: (work: () => Promise<unknown>) => work(), onSuccess: () => { void qc.invalidateQueries({ queryKey: [HOME] }); onClose() } })
  const role = roles.data?.find(r => r.roleId === whose)
  const known: Choice[] = whose ? role?.mayShow ?? [] : home.available
  return (
    <Dialog title="Arrange the home page" onClose={onClose} busy={save.isPending}>
      <div className="hf-arrange">
        {manages && <SelectField label="Whose page" value={whose} onChange={setWhose} none="Mine" options={(roles.data ?? []).map(r => ({ value: r.roleId, label: `Everybody with the role ${r.role}` }))} hint={whose ? 'People who arranged their own page keep it.' : undefined} />}
        {whose && !role
          ? <Loaded query={roles} what="the roles">{() => null}</Loaded>
          : <Arrange key={whose} start={whose ? role?.tiles ?? [] : home.tiles.map(t => t.key)} known={known} busy={save.isPending}
              back={whose ? role?.tiles ? 'Remove this page' : null : home.from === 'OWN' ? 'Back to the usual page' : null}
              onBack={() => save.mutate(whose ? () => measuresApi.forgetRole(whose) : measuresApi.forgetHome)}
              onSave={tiles => save.mutate(whose ? () => measuresApi.saveRole(whose, tiles) : () => measuresApi.saveHome(tiles))} />}
        <Failure error={save.error} />
      </div>
    </Dialog>
  )
}

function Arrange({ start, known, busy, back, onBack, onSave }: { start: string[]; known: Choice[]; busy: boolean; back: string | null; onBack: () => void; onSave: (tiles: string[]) => void }) {
  const [tiles, setTiles] = useState(start), [said, setSaid] = useState('')
  const name = (k: string) => known.find(d => d.key === k)?.name ?? k
  const left = known.filter(d => !tiles.includes(d.key))
  const change = (next: string[], words: string) => { setTiles(next); setSaid(words) }
  return <>
    {tiles.length === 0 ? <p>There are no figures on this page.</p> : (
      <ol>{tiles.map((k, i) => (
        <li key={k}>
          <span>{name(k)}</span>
          <button type="button" className="hf-btn secondary" aria-label={`Move ${name(k)} up`} disabled={i === 0} onClick={() => change(move(tiles, i, -1), `${name(k)} is now number ${i}`)}><ArrowUp size={16} aria-hidden="true" /></button>
          <button type="button" className="hf-btn secondary" aria-label={`Move ${name(k)} down`} disabled={i === tiles.length - 1} onClick={() => change(move(tiles, i, 1), `${name(k)} is now number ${i + 2}`)}><ArrowDown size={16} aria-hidden="true" /></button>
          <button type="button" className="hf-btn secondary" aria-label={`Remove ${name(k)}`} onClick={() => change(tiles.filter(t => t !== k), `${name(k)} was removed`)}><X size={16} aria-hidden="true" /></button>
        </li>))}</ol>
    )}
    <p className="hf-sr-only" role="status">{said}</p>
    {tiles.length < MOST ? left.length > 0 && <SelectField label="Add a figure" value="" none="Choose one" onChange={k => { if (k) change([...tiles, k], `${name(k)} was added`) }} options={left.map(d => ({ value: d.key, label: `${MODULES[d.module] ?? d.module}: ${d.name}` }))} />
      : <p className="note">Six figures is the most. Remove one to add another.</p>}
    <div className="buttons">
      <button type="button" className="hf-btn primary" disabled={busy} onClick={() => onSave(tiles)}>{busy ? 'One moment…' : 'Save'}</button>
      {back && <button type="button" className="hf-btn secondary" disabled={busy} onClick={onBack}>{back}</button>}
    </div>
  </>
}
