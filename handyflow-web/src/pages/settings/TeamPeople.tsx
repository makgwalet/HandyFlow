// src/pages/settings/TeamPeople.tsx — everyone who can sign in: find, invite, edit, and the rarer actions behind More, away from Edit.
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useMutation } from '@tanstack/react-query'
import { MoreHorizontal, Plus, Upload, Users } from 'lucide-react'
import { apiClient } from '../../api/client'
import Chip from '../../components/ui/Chip'
import { ConfirmDialog } from '../../components/ui/ConfirmDialog'
import { DataGrid, type Column } from '../../components/ui/DataGrid'
import { Dialog } from '../../components/ui/Dialog'
import { Drop } from '../../components/ui/Drop'
import { EmptyState } from '../../components/ui/EmptyState'
import { SelectField, TextField } from '../../components/ui/fields'
import { Fields, Form, FormActions } from '../../components/ui/Form'
import { localPage, useGrid } from '../../components/ui/grid'
import { useForm } from '../../components/ui/useForm'
import { usePermission } from '../../hooks/usePermission'
import { useAuthStore } from '../../store/auth.store'
import { errorMessage, toast } from '../../store/toast.store'
import SiteAccessPanel from '../security/SiteAccessPanel'
import { accessApi, endOf } from './access.api'
import { PersonAccess } from './PersonAccess'
import { fullName, STATUS, useRefreshTeam, useRoles, useUsers, type TeamUser } from './team.shared'

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/
const post = (id: string, what: string) => apiClient.post(`/api/v1/identity/users/${id}/${what}`)

type Open = { what: 'invite' } | { what: 'edit' | 'access' | 'end' | 'sites' | 'deactivate' | 'two-step'; user: TeamUser } | null

export function TeamPeople() {
  const users = useUsers(), roles = useRoles(), refresh = useRefreshTeam()
  const grid = useGrid({ name: 'people', sort: 'name', filters: ['role', 'status'] })
  const siteAccess = usePermission('SECURITY_ADMIN'), canInvite = usePermission('USER_INVITE'), canUpdate = usePermission('USER_UPDATE'), canStop = usePermission('USER_DEACTIVATE'), canSeeAccess = usePermission('ROLE_READ')
  const me = useAuthStore(s => s.user?.userId)
  const [open, setOpen] = useState<Open>(null)
  const close = () => setOpen(null)

  const unlock = useMutation({
    mutationFn: (id: string) => post(id, 'unlock-signin'),
    onSuccess: r => toast.success(Number(r.data) > 0 ? 'Sign-in unlocked. They can try again now.' : 'They were not paused. Nothing changed.'),
    onError: e => toast.error(errorMessage(e, 'Could not unlock sign-in')),
  })
  const reactivate = useMutation({ mutationFn: (id: string) => post(id, 'reactivate'), onSuccess: () => { refresh(); toast.success('They can sign in again.') }, onError: e => toast.error(errorMessage(e)) })
  const deactivate = useMutation({ mutationFn: (id: string) => post(id, 'deactivate'), onSuccess: () => { refresh(); close() } })
  const resetTwoStep = useMutation({ mutationFn: (id: string) => post(id, 'two-step/reset'), onSuccess: () => { close(); toast.success('Two-step sign-in was reset. They set it up again when they sign in.') } })

  const columns: Column<TeamUser>[] = [
    { key: 'name', title: 'Name', sort: true, text: fullName, cell: u => <>{fullName(u)}<span className="sub">{u.email}</span></> },
    { key: 'email', title: 'Email', extra: true, sort: true, text: u => u.email, cell: u => u.email },
    { key: 'role', title: 'Role', sort: true, text: u => u.roles.join(', '), cell: u => u.roles.join(', ') || '—' },
    { key: 'department', title: 'Department', sort: true, text: u => u.department, cell: u => u.department || '—' },
    { key: 'job', title: 'Job title', extra: true, sort: true, text: u => u.jobTitle, cell: u => u.jobTitle || '—' },
    { key: 'status', title: 'Status', sort: true, text: u => STATUS[u.status]?.[0] ?? u.status, cell: u => <Chip tone={STATUS[u.status]?.[1]}>{STATUS[u.status]?.[0] ?? u.status}</Chip> },
    { key: 'do', title: 'Actions', quiet: true, cell: u => {
      const name = fullName(u), active = u.status === 'ACTIVE'
      const item = (text: string, run: () => void, kind = 'secondary', label?: string) => <button type="button" className={`hf-btn ${kind}`} aria-label={label} onClick={run}>{text}</button>
      return <>
        {canUpdate && <button type="button" className="hf-btn secondary" aria-label={`Edit ${name}`} onClick={() => setOpen({ what: 'edit', user: u })}>Edit</button>}
        {(canSeeAccess || u.id === me) && <button type="button" className="hf-btn secondary" aria-label={`Access of ${name}`} onClick={() => setOpen({ what: 'access', user: u })}>Access</button>}
        {(canUpdate || canStop || (siteAccess && active)) && <Drop name="More" label={`More for ${name}`} icon={<MoreHorizontal size={15} aria-hidden="true" />}>{shut => <>
          {siteAccess && active && item('Site access', () => { shut(); setOpen({ what: 'sites', user: u }) }, 'secondary', `Site access for ${name}`)}
          {canUpdate && active && item('Unlock sign-in', () => { shut(); unlock.mutate(u.id) })}
          {canUpdate && active && u.id !== me && item('Reset two-step sign-in', () => { shut(); resetTwoStep.reset(); setOpen({ what: 'two-step', user: u }) })}
          {canStop && active && u.id !== me && item(`End the access of ${name}`, () => { shut(); setOpen({ what: 'end', user: u }) }, 'danger')}
          {canStop && (active ? item(`Deactivate ${name}`, () => { shut(); deactivate.reset(); setOpen({ what: 'deactivate', user: u }) }, 'danger') : item(`Reactivate ${name}`, () => { shut(); reactivate.mutate(u.id) }))}
        </>}</Drop>}
      </>
    } },
  ]
  const shown = users.data && localPage(users.data, grid, {
    text: u => `${fullName(u)} ${u.email} ${u.department ?? ''} ${u.jobTitle ?? ''} ${u.roles.join(' ')}`,
    by: Object.fromEntries(columns.filter(c => c.text).map(c => [c.key, c.text!])),
    keep: (u, f) => (!f.role || u.roles.includes(f.role)) && (!f.status || u.status === f.status),
  })
  const invite = canInvite && <button type="button" className="hf-btn primary" onClick={() => setOpen({ what: 'invite' })}><Plus size={15} aria-hidden="true" />Invite someone</button>

  return (
    <>
      <DataGrid id="team-people" caption="People" grid={grid} query={{ ...users, data: shown }} columns={columns} rowKey={u => u.id} search="Search people"
        filters={<>
          <SelectField label="Role" none="Every role" options={(roles.data ?? []).map(r => r.name)} value={grid.filters.role} onChange={v => grid.setFilter('role', v)} />
          <SelectField label="Status" none="Every status" options={['ACTIVE', 'INACTIVE', 'LOCKED'].map(s => ({ value: s, label: STATUS[s][0] }))} value={grid.filters.status} onChange={v => grid.setFilter('status', v)} />
        </>}
        exports={{ fileName: 'team', all: () => shown?.matching ?? [] }}
        actions={canInvite && <><Link to="/settings/people-import" className="hf-btn secondary"><Upload size={15} aria-hidden="true" />Import from a file</Link>{invite}</>}
        empty={<EmptyState icon={<Users size={20} />} title="Nobody here yet" text="People you invite appear here when they accept." />} />

      {open?.what === 'invite' && <InviteDialog onClose={close} />}
      {open?.what === 'edit' && <EditDialog user={open.user} onClose={close} />}
      {open?.what === 'access' && <PersonAccess user={open.user} onClose={close} />}
      {open?.what === 'end' && <EndDialog user={open.user} onClose={close} />}
      {open?.what === 'sites' && <Dialog wide title={`Site access: ${fullName(open.user)}`} onClose={close}><SiteAccessPanel userId={open.user.id} userName={fullName(open.user)} actorId={me} onClose={close} /></Dialog>}
      {open?.what === 'deactivate' && (
        <ConfirmDialog danger title={`Deactivate ${fullName(open.user)}?`} yes={`Deactivate ${open.user.firstName}`} busy={deactivate.isPending} error={deactivate.error} onNo={close} onYes={() => deactivate.mutate(open.user.id)}>
          <p>They lose access at once. Their account and history are kept, and you can reactivate them later.</p>
        </ConfirmDialog>
      )}
      {open?.what === 'two-step' && (
        <ConfirmDialog danger title={`Reset two-step sign-in for ${fullName(open.user)}?`} yes="Reset two-step sign-in" busy={resetTwoStep.isPending} error={resetTwoStep.error} onNo={close} onYes={() => resetTwoStep.mutate(open.user.id)}>
          <p>Only do this when {open.user.firstName} lost their phone and their recovery codes. They are signed out everywhere, sign in with their password and set it up again. We tell them by email.</p>
        </ConfirmDialog>
      )}
    </>
  )
}

const names = (v: { firstName: string; lastName: string }) => ({ firstName: !v.firstName.trim() && 'Enter a first name.', lastName: !v.lastName.trim() && 'Enter a last name.' })

function InviteDialog({ onClose }: { onClose: () => void }) {
  const roles = useRoles(), refresh = useRefreshTeam()
  const form = useForm({
    initial: { firstName: '', lastName: '', email: '', jobTitle: '', department: '', roleId: '' },
    check: v => ({ ...names(v), email: !EMAIL.test(v.email.trim()) && 'Enter an email address, for example jane@company.co.za.' }),
    save: async v => {
      const r = await apiClient.post('/api/v1/identity/users/invite', { firstName: v.firstName.trim(), lastName: v.lastName.trim(), email: v.email.trim(), jobTitle: v.jobTitle.trim() || null, department: v.department.trim() || null, roleId: v.roleId || null })
      refresh()
      onClose()
      if (r.data?.emailSent === false) toast.error('The invitation was saved but the email could not be sent. Use Resend under Invitations.')
      else toast.success(`${v.firstName.trim()} was invited.`)
    },
  })
  return (
    <Dialog wide title="Invite someone" onClose={onClose} busy={form.saving}>
      <Form form={form}>
        <Fields hint="They get an email with a link that works for 72 hours, and choose their own password.">
          <TextField label="First name" required {...form.field('firstName')} />
          <TextField label="Last name" required {...form.field('lastName')} />
          <TextField label="Work email" type="email" required full {...form.field('email')} />
          <TextField label="Job title (optional)" {...form.field('jobTitle')} />
          <TextField label="Department (optional)" {...form.field('department')} />
          <SelectField label="Role" full none="Employee, until you choose a role" options={(roles.data ?? []).map(r => ({ value: r.id, label: r.description ? `${r.name}: ${r.description}` : r.name }))} {...form.field('roleId')} />
        </Fields>
        <FormActions form={form} always save="Send invitation" saving="Sending…" onCancel={onClose} />
      </Form>
    </Dialog>
  )
}

/** For somebody who leaves. Deactivate is for a while: their roles wait for them. */
function EndDialog({ user, onClose }: { user: TeamUser; onClose: () => void }) {
  const refresh = useRefreshTeam()
  const form = useForm({
    initial: { lastDay: '', reason: '' }, check: v => ({ reason: !v.reason.trim() && 'Say why, in a few words.' }),
    save: async v => { await accessApi.end(user.id, v.reason.trim(), endOf(v.lastDay)); refresh(); onClose(); toast.success(v.lastDay ? `${user.firstName} has access until the end of that day.` : `${user.firstName} has no access any more.`) },
  })
  return (
    <Dialog title={`End the access of ${fullName(user)}`} onClose={onClose} busy={form.saving}>
      <Form form={form}>
        <Fields hint="For somebody who leaves. All their roles are closed and they are signed out. Their history stays, and so does their access to other companies. Use Deactivate for somebody who is only away.">
          <TextField label="Last day (empty: now)" type="date" full {...form.field('lastDay')} />
          <TextField label="Why" full required {...form.field('reason')} />
        </Fields>
        <FormActions form={form} always save="End access" saving="One moment…" onCancel={onClose} />
      </Form>
    </Dialog>
  )
}

function EditDialog({ user, onClose }: { user: TeamUser; onClose: () => void }) {
  const refresh = useRefreshTeam()
  const form = useForm({
    initial: { firstName: user.firstName, lastName: user.lastName, jobTitle: user.jobTitle ?? '', department: user.department ?? '' },
    check: names,
    save: async v => {
      await apiClient.put(`/api/v1/identity/users/${user.id}`, { firstName: v.firstName.trim(), lastName: v.lastName.trim(), jobTitle: v.jobTitle.trim() || null, department: v.department.trim() || null })
      refresh()
      onClose()
      toast.success('Saved.')
    },
  })
  return (
    <Dialog wide title={`Edit ${fullName(user)}`} onClose={onClose} busy={form.saving}>
      <Form form={form}>
        <Fields hint="Roles are under Access, beside the name.">
          <TextField label="First name" required {...form.field('firstName')} />
          <TextField label="Last name" required {...form.field('lastName')} />
          <TextField label="Job title (optional)" {...form.field('jobTitle')} />
          <TextField label="Department (optional)" {...form.field('department')} />
        </Fields>
        <FormActions form={form} save="Save changes" onCancel={onClose} />
      </Form>
    </Dialog>
  )
}
