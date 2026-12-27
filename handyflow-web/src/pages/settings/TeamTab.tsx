// src/pages/settings/TeamTab.tsx — Settings, Team: people, roles, branches and sites, and invitations.
import { useState } from 'react'
import { usePermission } from '../../hooks/usePermission'
import SeatUsage from './SeatUsage'
import { TeamInvitations } from './TeamInvitations'
import { TeamPeople } from './TeamPeople'
import { TeamPlaces } from './TeamPlaces'
import { TeamRoles } from './TeamRoles'
import { TeamWorkers } from './TeamWorkers'
import { useInvitations, useRoles, useUsers } from './team.shared'

type View = 'people' | 'workers' | 'roles' | 'places' | 'invites'

export default function TeamTab() {
  const [view, setView] = useState<View>('people')
  const [now] = useState(() => Date.now())
  const users = useUsers().data, roles = useRoles().data, invitations = useInvitations().data
  const mayInvite = usePermission('USER_INVITE'), mayPlaces = usePermission('SETTINGS_MANAGE'), workers = usePermission('WORKER_MANAGE'), phones = usePermission('DEVICE_MANAGE')
  const waiting = invitations?.filter(i => i.status === 'PENDING' && new Date(i.expiresAt).getTime() > now).length ?? 0
  const views: [View, string][] = [['people', `Team${users ? ` (${users.length})` : ''}`], ...(workers || phones ? [['workers', 'Field workers'] as [View, string]] : []), ['roles', `Roles${roles ? ` (${roles.length})` : ''}`], ...(mayPlaces ? [['places', 'Branches and sites'] as [View, string]] : []), ...(mayInvite ? [['invites', `Invitations${waiting ? ` (${waiting} waiting)` : ''}`] as [View, string]] : [])]
  return (
    <div>
      <SeatUsage />
      <div className="hf-tabs" role="group" aria-label="Part of the team">{views.map(([id, label]) => <button key={id} type="button" aria-pressed={view === id} onClick={() => setView(id)}>{label}</button>)}</div>
      {view === 'people' ? <TeamPeople /> : view === 'roles' ? <TeamRoles /> : view === 'workers' ? <TeamWorkers /> : view === 'places' ? <TeamPlaces /> : <TeamInvitations />}
    </div>
  )
}
