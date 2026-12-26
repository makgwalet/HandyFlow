// src/pages/settings/team.shared.ts — what the parts of Settings, Team share.
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { usePermission } from '../../hooks/usePermission'
import type { ChipTone } from '../../components/ui/Chip'

export interface TeamUser {
  id: string; email: string; firstName: string; lastName: string
  phone: string | null; jobTitle: string | null; department: string | null
  status: 'ACTIVE' | 'INACTIVE' | 'LOCKED'
  roles: string[]; permissions: string[]; createdAt: string
}
export interface Role { id: string; name: string; description: string | null; permissions: string[]; userCount: number; systemKey?: string | null; moduleKey?: string | null }
export interface Permission { id: string; name: string; description: string; group?: string }
export interface Invitation {
  id: string; email: string; firstName: string; lastName: string
  jobTitle: string | null; roleName: string; status: string; expiresAt: string; createdAt: string
  /** false when the email could not be sent; only after inviting and resending */
  emailSent?: boolean | null
}

export const STATUS: Record<string, [string, ChipTone]> = {
  ACTIVE: ['Active', 'ok'], INACTIVE: ['Inactive', 'neutral'], LOCKED: ['Locked', 'bad'],
  PENDING: ['Pending', 'warn'], ACCEPTED: ['Accepted', 'ok'], EXPIRED: ['Expired', 'neutral'], CANCELLED: ['Cancelled', 'bad'],
}
export const fullName = (p: { firstName: string; lastName: string }) => `${p.firstName} ${p.lastName}`.trim()
export const dateText = (iso: string) => new Date(iso).toLocaleDateString('en-ZA', { day: 'numeric', month: 'short', year: 'numeric' })

const list = <T,>(key: string, path: string) => ({ queryKey: [key], queryFn: async () => { const d = (await apiClient.get(`/api/v1/identity/${path}`)).data; return (Array.isArray(d) ? d : []) as T[] } })
export const useUsers = () => useQuery(list<TeamUser>('team-users', 'users'))
export const useRoles = () => useQuery(list<Role>('team-roles', 'roles'))
export const usePermissionList = () => useQuery(list<Permission>('team-permissions', 'permissions'))
export const useInvitations = () => useQuery({ ...list<Invitation>('team-invitations', 'invitations'), enabled: usePermission('USER_INVITE') })

export function useRefreshTeam() {
  const qc = useQueryClient()
  return () => { for (const k of ['team-users', 'team-invitations', 'team-roles', 'team-seat-usage']) void qc.invalidateQueries({ queryKey: [k] }) }
}

/** Display name for a permission-name prefix as sent by the API ("group"). Unknown prefixes show as they are. */
const GROUP_LABELS: Record<string, string> = {
  USER: 'User Management', ROLE: 'Role Management', CUSTOMER: 'CRM', INVOICE: 'Invoicing',
  BILLING: 'Billing', REPORT: 'Reports', SETTINGS: 'Settings', HR: 'HR', FLEET: 'Fleet',
}
export const groupLabel = (group: string): string => GROUP_LABELS[group] ?? group.charAt(0) + group.slice(1).toLowerCase().replace(/_/g, ' ')

/** Groups the full permission catalogue by the API's group, sorted by label. Nothing is dropped. */
export function groupPermissions(permissions: Permission[]): [string, Permission[]][] {
  const byGroup = new Map<string, Permission[]>()
  for (const p of permissions) {
    const g = p.group || p.name.split('_')[0] || 'OTHER'
    byGroup.set(g, [...(byGroup.get(g) ?? []), p])
  }
  return [...byGroup.entries()]
    .map(([g, l]) => [g, l.sort((a, b) => a.name.localeCompare(b.name))] as [string, Permission[]])
    .sort((a, b) => groupLabel(a[0]).localeCompare(groupLabel(b[0])))
}
