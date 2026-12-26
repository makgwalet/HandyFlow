// src/pages/settings/TeamPlaces.tsx — Settings, Team, Branches and sites: the tree; and the choice of places for a role.
import { useId, useState } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import Chip from '../../components/ui/Chip'
import { Dialog } from '../../components/ui/Dialog'
import { EmptyState } from '../../components/ui/EmptyState'
import { ErrorState } from '../../components/ui/ErrorState'
import { SelectField, TextField, TickField } from '../../components/ui/fields'
import { Fields, Form, FormActions } from '../../components/ui/Form'
import { Skeleton } from '../../components/ui/Skeleton'
import { useForm } from '../../components/ui/useForm'
import { usePermission } from '../../hooks/usePermission'
import { toast } from '../../store/toast.store'
import { asLines, orgUnitsApi, orgUnitsKey, packPlaces, unpackPlaces, UNIT_SOURCE, UNIT_TYPE, useOrgUnits, withBelow, type OrgUnit, type UnitType } from './orgUnits.api'

export function TeamPlaces() {
  const q = useOrgUnits(), may = usePermission('SETTINGS_MANAGE'), [open, setOpen] = useState<OrgUnit | 'new' | null>(null)
  if (q.isLoading) return <Skeleton shape="rows" count={4} label="Loading branches and sites" />
  if (q.isError) return <ErrorState title="The branches and sites could not be loaded" error={q.error} onRetry={() => void q.refetch()} />
  const units = q.data ?? []
  return (
    <>
      <p className="hint">A role can count only in some of these, for example a dispatcher only at the Durban depot. A role for a branch also counts in everything under it. Branches of Security, Invoicing and Accountant and depots of Fuel appear here by themselves.</p>
      {may && <div className="hf-line-actions"><button type="button" className="hf-btn primary" onClick={() => setOpen('new')}><Plus size={15} aria-hidden="true" />Add a branch or site</button></div>}
      {!units.length ? <EmptyState title="No branches or sites yet" text="Every role covers the whole company until there are some." /> : (
        <ul className="hf-lines">{asLines(units).map(({ unit: u, depth }) => (
          <li key={u.id} style={{ paddingInlineStart: Math.min(depth, 6) * 22 }}>
            <span><strong>{u.name}</strong> <Chip tone="neutral">{UNIT_TYPE[u.type]}</Chip>{!u.active && <> <Chip tone="warn">Closed</Chip></>}
              <span className="sub">{[depth > 0 && `Under ${units.find(p => p.id === u.parentId)?.name}`, ...u.sources.map(s => UNIT_SOURCE[s] ?? s), u.people > 0 && `${u.people} ${u.people === 1 ? 'role is' : 'roles are'} limited to it`].filter(Boolean).join(' · ')}</span></span>
            {may && <button type="button" className="hf-btn secondary" aria-label={`Change ${u.name}`} onClick={() => setOpen(u)}>Change</button>}
          </li>
        ))}</ul>
      )}
      {open && <Edit unit={open === 'new' ? null : open} units={units} onClose={() => setOpen(null)} />}
    </>
  )
}

function Edit({ unit, units, onClose }: { unit: OrgUnit | null; units: OrgUnit[]; onClose: () => void }) {
  const qc = useQueryClient(), not = unit ? withBelow(units, unit.id) : new Set<string>()
  const form = useForm({
    initial: { name: unit?.name ?? '', type: unit?.type ?? 'BRANCH' as string, code: unit?.code ?? '', parentId: unit?.parentId ?? '', active: unit?.active ?? true },
    check: v => ({ name: !v.name.trim() && 'Give it a name.' }),
    save: async v => {
      const body = { name: v.name.trim(), code: v.code.trim() || null, parentId: v.parentId || null, entityId: unit?.entityId ?? null, active: v.active }
      await (unit ? orgUnitsApi.update(unit.id, body) : orgUnitsApi.create({ ...body, type: v.type as UnitType }))
      void qc.invalidateQueries({ queryKey: orgUnitsKey }); toast.success('Saved.'); onClose()
    },
  })
  return (
    <Dialog title={unit ? `Change ${unit.name}` : 'Add a branch or site'} onClose={onClose} busy={form.saving}>
      <Form form={form}>
        <Fields hint={unit && unit.people > 0 ? 'Roles are limited to this one. Moving it changes at once what roles for a place above it cover.' : undefined}>
          <TextField label="Name" full required maxLength={150} hint={unit?.sources.length === 1 ? `It follows the name in the application (${UNIT_SOURCE[unit.sources[0]]}) when that changes.` : undefined} {...form.field('name')} />
          {!unit && <SelectField label="What is it?" options={Object.entries(UNIT_TYPE).map(([value, label]) => ({ value, label }))} {...form.field('type')} />}
          <TextField label="Code (optional)" maxLength={20} {...form.field('code')} />
          <SelectField label="Belongs to" full none="Nothing: it stands at the top" options={asLines(units).filter(l => !not.has(l.unit.id)).map(l => ({ value: l.unit.id, label: `${'\u2003'.repeat(l.depth)}${l.unit.name}` }))} {...form.field('parentId')} />
          {unit && <TickField label="It is open" hint="A closed one stays here, because older roles name it." checked={form.values.active} onChange={v => form.set('active', v)} />}
        </Fields>
        <FormActions form={form} always={!unit} save="Save" onCancel={onClose} />
      </Form>
    </Dialog>
  )
}

/** Where a role counts: everywhere, or only in the chosen places. Shows nothing while the company has no places. */
export function PlacesField({ limit: { id, checked: limited, problem, onChange: onLimited }, places, onPlaces }: { /** form.tick(…) */ limit: { id: string; checked: boolean; problem: string | null; onChange: (l: boolean) => void }; places: string; onPlaces: (p: string) => void }) {
  const q = useOrgUnits(), group = useId(), [words, setWords] = useState('')
  const units = q.data ?? [], on = new Set(unpackPlaces(places))
  if (q.isError) return <ErrorState title="The branches and sites could not be loaded" error={q.error} onRetry={() => void q.refetch()} />
  if (!units.length && !limited) return null
  const lines = asLines(units).filter(l => l.unit.active || on.has(l.unit.id)), wanted = words.trim().toLowerCase()
  const toggle = (u: string) => { const next = new Set(on); if (next.has(u)) next.delete(u); else next.add(u); onPlaces(packPlaces(next)) }
  return (
    <fieldset className="hf-fields">
      <legend>Where does it count?</legend>
      <div className="hf-places">
        <label className="hf-tick"><input type="radio" name={group} checked={!limited} onChange={() => onLimited(false)} /><span>In the whole company</span></label>
        <label className="hf-tick"><input type="radio" name={group} id={id} checked={limited} onChange={() => onLimited(true)} aria-describedby={problem ? `${id}p` : undefined} /><span>Only in some branches or sites</span></label>
        {limited && <>
          <p className="hint">What is under a chosen one counts too. Fuel, Invoicing and Security keep to this; the other applications do not yet, so there the role still covers everything.</p>
          {lines.length > 12 && <TextField label="Find a branch or site" type="search" value={words} onChange={setWords} />}
          <div className="list">{lines.filter(l => !wanted || l.unit.name.toLowerCase().includes(wanted)).map(({ unit: u, depth }) => (
            <label key={u.id} className="hf-tick" style={{ paddingInlineStart: wanted ? 0 : Math.min(depth, 6) * 22 }}><input type="checkbox" checked={on.has(u.id)} onChange={() => toggle(u.id)} /><span>{u.name}</span></label>
          ))}</div>
        </>}
        {problem && <span className="problem" id={`${id}p`}>{problem}</span>}
      </div>
    </fieldset>
  )
}
