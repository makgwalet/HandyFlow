// src/pages/settings/TeamRoles.tsx — the roles of the company and what each may do.
import { useState } from 'react'
import { useMutation } from '@tanstack/react-query'
import { Plus, Shield } from 'lucide-react'
import { apiClient } from '../../api/client'
import Chip from '../../components/ui/Chip'
import { ConfirmDialog } from '../../components/ui/ConfirmDialog'
import { DataGrid, type Column } from '../../components/ui/DataGrid'
import { Dialog } from '../../components/ui/Dialog'
import { Drop } from '../../components/ui/Drop'
import { EmptyState } from '../../components/ui/EmptyState'
import { TextField, TickField } from '../../components/ui/fields'
import { Fields, Form, FormActions } from '../../components/ui/Form'
import { localPage, useGrid } from '../../components/ui/grid'
import { useForm } from '../../components/ui/useForm'
import { usePermission } from '../../hooks/usePermission'
import { errorMessage, toast } from '../../store/toast.store'
import { groupLabel, groupPermissions, usePermissionList, useRefreshTeam, useRoles, type Permission, type Role } from './team.shared'

type Open = { what: 'new' } | { what: 'look' | 'edit' | 'rename' | 'delete'; role: Role } | null
/** Owner and Administrator: their rights are set by HandyFlow. They can be copied. */
const system = (r: Role) => r.systemKey === 'OWNER' || r.systemKey === 'ADMINISTRATOR'
const users = (n: number) => `${n} ${n === 1 ? 'person' : 'people'}`

export function TeamRoles() {
  const roles = useRoles(), refresh = useRefreshTeam(), grid = useGrid({ name: 'roles', sort: 'name' })
  const [open, setOpen] = useState<Open>(null)
  const close = () => setOpen(null), may = usePermission('ROLE_MANAGE')
  const clone = useMutation({ mutationFn: (id: string) => apiClient.post(`/api/v1/identity/roles/${id}/clone`, {}), onSuccess: () => { refresh(); toast.success('The role was copied.') }, onError: e => toast.error(errorMessage(e, 'Failed to clone role')) })
  const remove = useMutation({ mutationFn: (id: string) => apiClient.delete(`/api/v1/identity/roles/${id}`), onSuccess: () => { refresh(); close() } })

  const columns: Column<Role>[] = [
    { key: 'name', title: 'Role', sort: true, cell: r => <>{r.name} {system(r) && <Chip tone="info">System</Chip>}{r.description && <span className="sub">{r.description}</span>}</> },
    { key: 'users', title: 'Held by', sort: true, number: true, cell: r => users(r.userCount) },
    { key: 'permissions', title: 'Permissions', sort: true, number: true, cell: r => r.permissions.length },
    { key: 'do', title: 'Actions', quiet: true, cell: r => <>
      <button type="button" className="hf-btn secondary" aria-label={`See what ${r.name} may do`} onClick={() => setOpen({ what: 'look', role: r })}>See</button>
      {may && !system(r) && <button type="button" className="hf-btn secondary" aria-label={`Edit permissions of ${r.name}`} onClick={() => setOpen({ what: 'edit', role: r })}>Edit permissions</button>}
      {may && system(r) && <button type="button" className="hf-btn secondary" aria-label={`Copy ${r.name}`} disabled={clone.isPending} onClick={() => clone.mutate(r.id)}>Copy</button>}
      {may && !system(r) && <Drop name="More" label={`More for ${r.name}`}>{shut => <>
        {!r.systemKey && <button type="button" className="hf-btn secondary" onClick={() => { shut(); setOpen({ what: 'rename', role: r }) }}>Rename</button>}
        <button type="button" className="hf-btn secondary" disabled={clone.isPending} onClick={() => { shut(); clone.mutate(r.id) }}>Copy</button>
        <button type="button" className="hf-btn danger" onClick={() => { shut(); remove.reset(); setOpen({ what: 'delete', role: r }) }}>Delete {r.name}</button>
      </>}</Drop>}
    </> },
  ]
  return (
    <>
      <DataGrid caption="Roles" compact grid={grid} columns={columns} rowKey={r => r.id} search="Search roles"
        query={{ ...roles, data: roles.data && localPage(roles.data, grid, { text: r => `${r.name} ${r.description ?? ''}`, by: { name: r => r.name, users: r => r.userCount, permissions: r => r.permissions.length } }) }}
        actions={may && <button type="button" className="hf-btn primary" onClick={() => setOpen({ what: 'new' })}><Plus size={15} aria-hidden="true" />Create role</button>}
        empty={<EmptyState icon={<Shield size={20} />} title="No roles yet" text="A role says what the people who hold it may see and do." />} />

      {open?.what === 'new' && <NewRole onClose={close} />}
      {open?.what === 'rename' && <Rename role={open.role} onClose={close} />}
      {open?.what === 'edit' && <EditPermissions role={open.role} onClose={close} />}
      {open?.what === 'look' && (
        <Dialog wide title={`What ${open.role.name} may do`} onClose={close} actions={<button type="button" className="hf-btn primary" onClick={close}>Close</button>}>
          <ul className="hf-rights">{[...open.role.permissions].sort().map(p => <li key={p}>{p}</li>)}</ul>
        </Dialog>
      )}
      {open?.what === 'delete' && (
        <ConfirmDialog danger title={`Delete ${open.role.name}?`} yes={`Delete ${open.role.name}`} busy={remove.isPending} error={remove.error} onNo={close} onYes={() => remove.mutate(open.role.id)}>
          <p>{open.role.userCount > 0 ? `${users(open.role.userCount)} ${open.role.userCount === 1 ? 'holds' : 'hold'} this role, so it cannot be deleted until they are moved to another role.` : 'Nobody holds this role.'}</p>
        </ConfirmDialog>
      )}
    </>
  )
}

const named = (v: { name: string }) => ({ name: !v.name.trim() && 'Enter a name for the role.' })

function Rename({ role, onClose }: { role: Role; onClose: () => void }) {
  const refresh = useRefreshTeam()
  const form = useForm({ initial: { name: role.name, description: role.description ?? '' }, check: named, save: async v => { await apiClient.put(`/api/v1/identity/roles/${role.id}`, { name: v.name.trim(), description: v.description.trim() }); refresh(); onClose() } })
  return (
    <Dialog title={`Rename ${role.name}`} onClose={onClose} busy={form.saving}>
      <Form form={form}><Fields><TextField label="Name" required full {...form.field('name')} /><TextField label="Description (optional)" full {...form.field('description')} /></Fields><FormActions form={form} save="Save" onCancel={onClose} /></Form>
    </Dialog>
  )
}

// The chosen permissions are ids in one string, so that the form knows when something is not saved.
const pack = (ids: Set<string>) => [...ids].sort().join(','), unpack = (s: string) => new Set(s.split(',').filter(Boolean))

function NewRole({ onClose }: { onClose: () => void }) {
  const permissions = usePermissionList(), refresh = useRefreshTeam()
  const form = useForm({
    initial: { name: '', description: '', chosen: '' }, check: named,
    save: async v => { await apiClient.post('/api/v1/identity/roles', { name: v.name.trim(), description: v.description.trim(), permissionIds: [...unpack(v.chosen)] }); refresh(); onClose() },
  })
  return (
    <Dialog wide title="Create role" onClose={onClose} busy={form.saving}>
      <Form form={form}>
        <Fields><TextField label="Name" required {...form.field('name')} /><TextField label="Description (optional)" {...form.field('description')} /></Fields>
        <PermissionPicker permissions={permissions.data ?? []} chosen={form.values.chosen} choose={v => form.set('chosen', v)} />
        <FormActions form={form} always save="Create role" onCancel={onClose} />
      </Form>
    </Dialog>
  )
}

function EditPermissions({ role, onClose }: { role: Role; onClose: () => void }) {
  const permissions = usePermissionList(), refresh = useRefreshTeam()
  const ids = new Map((permissions.data ?? []).map(p => [p.name, p.id]))
  const form = useForm({
    initial: { chosen: pack(new Set(role.permissions.map(n => ids.get(n)).filter((i): i is string => !!i))) },
    save: async v => { await apiClient.put(`/api/v1/identity/roles/${role.id}/permissions`, [...unpack(v.chosen)]); refresh(); onClose() },
  })
  return (
    <Dialog wide title={`Permissions of ${role.name}`} onClose={onClose} busy={form.saving}>
      <Form form={form}>
        <PermissionPicker permissions={permissions.data ?? []} chosen={form.values.chosen} choose={v => form.set('chosen', v)} />
        <FormActions form={form} save="Save permissions" onCancel={onClose} />
      </Form>
    </Dialog>
  )
}

function PermissionPicker({ permissions, chosen, choose }: { permissions: Permission[]; chosen: string; choose: (v: string) => void }) {
  const [words, setWords] = useState(''), on = unpack(chosen)
  const toggle = (id: string) => { const next = new Set(on); if (next.has(id)) next.delete(id); else next.add(id); choose(pack(next)) }
  const wanted = words.trim().toLowerCase(), found = permissions.filter(p => !wanted || `${p.name} ${p.description}`.toLowerCase().includes(wanted))
  return (
    <div className="hf-picker">
      <TextField label="Find a permission" type="search" value={words} onChange={setWords} />
      <p role="status">{on.size} chosen{wanted && `, ${found.length} shown`}</p>
      {groupPermissions(found).map(([group, list]) => (
        <fieldset key={group} className="hf-fields">
          <legend>{groupLabel(group)}</legend>
          <div className="grid">{list.map(p => <TickField key={p.id} label={p.name} hint={p.description} checked={on.has(p.id)} onChange={() => toggle(p.id)} />)}</div>
        </fieldset>
      ))}
    </div>
  )
}
