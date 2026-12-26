import { useState } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { accountApi, type MyCompany } from '../../api/account.api'
import { companiesKey } from '../../api/queryKeys'
import { toast } from '../../store/toast.store'
import Chip from '../ui/Chip'
import { Dialog } from '../ui/Dialog'
import { ErrorState } from '../ui/ErrorState'
import { PasswordField } from '../ui/fields'
import { Fields, Form, FormActions } from '../ui/Form'
import { Skeleton } from '../ui/Skeleton'
import { useForm } from '../ui/useForm'
import { SwitchCompany, useCompanies } from './SwitchCompany'

type Doing = { what: 'link' | 'unlink' | 'switch'; company: MyCompany }

/** The companies of the signed-in person, and linking one that has the same confirmed address. Nothing is linked until the person asks for it here. */
export function CompaniesCard() {
  const q = useCompanies(), [doing, setDoing] = useState<Doing | null>(null), close = () => setDoing(null)
  if (q.isLoading) return <Skeleton shape="rows" count={2} label="Loading your companies" />
  if (q.isError) return <ErrorState title="Your companies could not be loaded" error={q.error} onRetry={() => void q.refetch()} />
  const all = q.data ?? [], offered = all.some(c => c.link === 'OFFERED')
  return (
    <div className="hf-companies">
      {all.length < 2 && <p className="hint">When another company invites you at this address, it shows here, and you can open both with one password.</p>}
      {offered && <p className="hint">You also use this address at another company. Link it to open both with one password.</p>}
      <ul>{all.map(c => (
        <li key={c.membershipId}>
          <span><strong>{c.name}</strong> {c.current ? <Chip tone="ok">Open now</Chip> : !c.open ? <Chip tone="neutral">Closed</Chip> : c.link === 'OFFERED' && <Chip tone="info">Not linked</Chip>}</span>
          {!c.current && c.open && (c.link === 'OFFERED'
            ? <button type="button" className="hf-btn secondary" onClick={() => setDoing({ what: 'link', company: c })}>Link {c.name}</button>
            : <><button type="button" className="hf-btn secondary" onClick={() => setDoing({ what: 'switch', company: c })}>Switch to {c.name}</button>
              <button type="button" className="hf-btn secondary" onClick={() => setDoing({ what: 'unlink', company: c })}>Unlink {c.name}</button></>)}
        </li>
      ))}</ul>
      {doing?.what === 'switch' ? <SwitchCompany company={doing.company} onClose={close} /> : doing && <Prove doing={doing} onClose={close} />}
    </div>
  )
}

function Prove({ doing: { what, company }, onClose }: { doing: Doing; onClose: () => void }) {
  const qc = useQueryClient(), link = what === 'link'
  const form = useForm({
    initial: { password: '' }, check: v => ({ password: !v.password && 'Enter the password.' }),
    save: async v => {
      qc.setQueryData(companiesKey, await (link ? accountApi.linkCompany : accountApi.unlinkCompany)(company.membershipId, v.password))
      onClose()
      toast.success(link ? `${company.name} is linked.` : `${company.name} is not linked any more.`)
    },
  })
  return (
    <Dialog title={link ? `Link ${company.name}` : `Unlink ${company.name}`} onClose={onClose} busy={form.saving}>
      <Form form={form}>
        <Fields hint={link ? `Type the password you use at ${company.name} now. After that, the password of this company opens both, and the other one stops working.` : 'You will sign in to it separately, at first with the password you have now.'}>
          <PasswordField label={link ? `Your password at ${company.name}` : 'Your password'} full autoComplete="current-password" {...form.field('password')} />
        </Fields>
        <FormActions form={form} always save={link ? 'Link' : 'Unlink'} saving="One moment…" onCancel={onClose} />
      </Form>
    </Dialog>
  )
}
