// src/pages/measures/ScheduleDialog.tsx — a report that comes by itself: for me, or, for who manages the settings, for others. The server asks for each person's rights again every time it is sent.
import { useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Dialog } from '../../components/ui/Dialog'
import { SelectField, TextField, TickField } from '../../components/ui/fields'
import { usePermission } from '../../hooks/usePermission'
import { useAuthStore } from '../../store/auth.store'
import { Failure, Loaded } from '../billing/parts'
import { MEASURES, measuresApi, SCHEDULES, type Frequency, type Schedule } from './measures.api'
import { PERIODS } from './periods'
import { DAYS, MODULES } from './measures.logic'

export function ScheduleDialog({ start, old, onClose }: { start?: { measure: string; name: string; period?: string; unit?: string }; old?: Schedule; onClose: () => void }) {
  const manages = usePermission('SETTINGS_MANAGE'), me = useAuthStore(s => s.user?.userId), qc = useQueryClient()
  const all = useQuery({ queryKey: [MEASURES, 'all'], queryFn: measuresApi.all }), units = useQuery({ queryKey: [MEASURES, 'units'], queryFn: measuresApi.units })
  const [name, setName] = useState(old?.name ?? start?.name ?? ''), [measure, setMeasure] = useState(old?.measure ?? start?.measure ?? '')
  const [period, setPeriod] = useState(old?.period ?? start?.period ?? 'LAST_MONTH'), [unit, setUnit] = useState(old?.unitId ?? start?.unit ?? '')
  const [frequency, setFrequency] = useState<Frequency>(old?.frequency ?? 'MONTHLY'), [day, setDay] = useState(String(old?.day ?? 1)), [active, setActive] = useState(old?.active ?? true)
  const [people, setPeople] = useState<string[]>(old ? old.people.map(p => p.id) : me ? [me] : [])
  const who = useQuery({ queryKey: [SCHEDULES, 'people', measure], queryFn: () => measuresApi.people(measure), enabled: manages && !!measure })
  const about = all.data?.find(m => m.key === measure), wholeOnly = about?.scope === 'WHOLE_COMPANY'
  const save = useMutation({
    mutationFn: () => { const s = { name, measure, period, unit: wholeOnly ? null : unit || null, frequency, day: Number(day), active, people }; return old ? measuresApi.changeSchedule(old.id, s) : measuresApi.addSchedule(s) },
    onSuccess: () => { void qc.invalidateQueries({ queryKey: [SCHEDULES] }); onClose() },
  })
  const send = (e: FormEvent) => { e.preventDefault(); save.mutate() }
  // Somebody who lost the right is not among the candidates any more, but is still on the list, and can be taken off it here.
  const choices = [...(who.data ?? []), ...(old?.people ?? []).filter(p => !who.data?.some(w => w.id === p.id))]
  return (
    <Dialog title={old ? 'Change this schedule' : 'A report that comes by itself'} onClose={onClose} busy={save.isPending}>
      <Loaded query={all} what="the figures">{list => (
        <form className="hf-arrange" onSubmit={send}>
          <TextField label="Name" value={name} onChange={setName} required maxLength={150} />
          <SelectField label="Figure" value={measure} onChange={setMeasure} required none="Choose one" options={list.map(m => ({ value: m.key, label: `${MODULES[m.module] ?? m.module}: ${m.name}` }))} />
          {about?.period !== 'NOW' && <SelectField label="Period in the report" value={period} onChange={setPeriod} options={PERIODS.map(p => ({ value: p.key, label: p.label }))} />}
          {!wholeOnly && (units.data?.length ?? 0) > 1 && <SelectField label="Branch" value={unit} onChange={setUnit} none="All that each person may see" options={units.data!.map(u => ({ value: u.id, label: u.name }))} />}
          <SelectField label="How often" value={frequency} onChange={f => { setFrequency(f as Frequency); setDay('1') }} options={[{ value: 'DAILY', label: 'Every day' }, { value: 'WEEKLY', label: 'Every week' }, { value: 'MONTHLY', label: 'Every month' }]} />
          {frequency === 'WEEKLY' && <SelectField label="On" value={day} onChange={setDay} options={DAYS.map((d, i) => ({ value: String(i + 1), label: d }))} />}
          {frequency === 'MONTHLY' && <SelectField label="On day" value={day} onChange={setDay} options={Array.from({ length: 28 }, (_, i) => String(i + 1))} />}
          {manages && measure && <fieldset><legend>Who gets it</legend><p className="note">Each person gets a file of their own, with the branches that they may see on that day.</p>
            <Loaded query={who} what="the people">{() => <div className="people">{choices.map(p => <TickField key={p.id} label={p.id === me ? `${p.name} (you)` : p.name} checked={people.includes(p.id)} onChange={on => setPeople(on ? [...people, p.id] : people.filter(x => x !== p.id))} />)}</div>}</Loaded></fieldset>}
          <TickField label="Send it" checked={active} onChange={setActive} hint="It is made after five in the morning. You get a notice and an email with a link; the figures are not in the email." />
          <Failure error={save.error} />
          <div className="buttons"><button type="submit" className="hf-btn primary" disabled={save.isPending || !measure || (manages && people.length === 0)}>{save.isPending ? 'One moment…' : 'Save'}</button></div>
        </form>
      )}</Loaded>
    </Dialog>
  )
}
