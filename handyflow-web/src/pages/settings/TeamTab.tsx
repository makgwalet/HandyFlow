import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import SeatUsage from './SeatUsage'
import SiteAccessPanel from '../security/SiteAccessPanel'
import { usePermission } from '../../hooks/usePermission'
import { useAuthStore } from '../../store/auth.store'
import {
  Plus, Upload, X, Mail, Shield, UserCheck, UserX,
  ChevronDown, ChevronUp, Check, Pencil, Clock, AlertTriangle,
} from 'lucide-react'

// ── Types ──────────────────────────────────────────────────────────────────────
interface User {
  id: string; email: string; firstName: string; lastName: string
  phone: string | null; jobTitle: string | null; department: string | null
  status: 'ACTIVE' | 'INACTIVE' | 'LOCKED'
  roles: string[]; permissions: string[]; createdAt: string
}
type RoleApiError = { response?: { data?: { message?: string } } }

interface Role {
  id: string; name: string; description: string
  permissions: string[]; userCount: number
}
interface Permission { id: string; name: string; description: string; group?: string }
interface Invitation {
  id: string; email: string; firstName: string; lastName: string
  jobTitle: string | null; roleName: string; status: string
  expiresAt: string; createdAt: string
  /** false when the invitation email could not be sent (set on invite and resend only) */
  emailSent?: boolean | null
}

const STATUS_STYLE: Record<string, { bg: string; color: string; label: string }> = {
  ACTIVE:   { bg: 'var(--hf-success-soft-strong)', color: 'var(--hf-success-text-strong)', label: 'Active'      },
  INACTIVE: { bg: 'var(--hf-surface-sunken)', color: 'var(--hf-text-muted)', label: 'Inactive'    },
  LOCKED:   { bg: 'var(--hf-danger-soft)', color: 'var(--hf-danger-text)', label: 'Locked'      },
  PENDING:  { bg: 'var(--hf-warning-soft-strong)', color: 'var(--hf-warning-text-deep)', label: 'Pending'     },
  ACCEPTED: { bg: 'var(--hf-success-soft-strong)', color: 'var(--hf-success-text-strong)', label: 'Accepted'    },
  EXPIRED:  { bg: 'var(--hf-surface-sunken)', color: 'var(--hf-text-muted)', label: 'Expired'     },
  CANCELLED:{ bg: 'var(--hf-danger-soft)', color: 'var(--hf-danger-text)', label: 'Cancelled'   },
}

/** Display name for a permission-name prefix as sent by the API ("group"). Unknown prefixes show as-is. */
const GROUP_LABELS: Record<string, string> = {
  USER: 'User Management', ROLE: 'Role Management', CUSTOMER: 'CRM', INVOICE: 'Invoicing',
  BILLING: 'Billing', REPORT: 'Reports', SETTINGS: 'Settings', HR: 'HR', FLEET: 'Fleet',
}
export function groupLabel(group: string): string {
  return GROUP_LABELS[group] ?? group.charAt(0) + group.slice(1).toLowerCase().replace(/_/g, ' ')
}
/** Groups the full permission catalogue by the API's group, sorted by label. Nothing is dropped. */
export function groupPermissions(permissions: Permission[]): [string, Permission[]][] {
  const byGroup = new Map<string, Permission[]>()
  for (const p of permissions) {
    const g = p.group || p.name.split('_')[0] || 'OTHER'
    byGroup.set(g, [...(byGroup.get(g) ?? []), p])
  }
  return [...byGroup.entries()]
    .map(([g, list]) => [g, list.sort((a, b) => a.name.localeCompare(b.name))] as [string, Permission[]])
    .sort((a, b) => groupLabel(a[0]).localeCompare(groupLabel(b[0])))
}

export default function TeamTab() {
  const qc = useQueryClient()
  const [activeView, setActiveView] = useState<'users' | 'roles' | 'invites'>('users')
  const [showInvite, setShowInvite]   = useState(false)
  const [showRole, setShowRole]       = useState(false)
  const [editUser, setEditUser]       = useState<User | null>(null)
  const [accessUser, setAccessUser]   = useState<User | null>(null)
  const canSiteAccess = usePermission('SECURITY_ADMIN')
  const canInvite = usePermission('USER_INVITE'), canUpdate = usePermission('USER_UPDATE')
  const myUserId = useAuthStore(s => s.user?.userId)
  const [editRole, setEditRole]       = useState<Role | null>(null)
  const [renameRole, setRenameRole]   = useState<Role | null>(null)
  const [renameForm, setRenameForm]   = useState({ name: '', description: '' })
  const [error, setError]             = useState('')
  const [notice, setNotice]           = useState('')
  const [expandedRole, setExpandedRole] = useState<string | null>(null)
  // NEW: replaces the two raw window.confirm() calls (deactivate user,
  // cancel invitation) with a styled modal matching this file's own
  // Modal component. null = closed; set with the specifics of whichever
  // action is pending confirmation.
  const [confirmAction, setConfirmAction] = useState<{
    title: string; message: string; confirmLabel: string; onConfirm: () => void
  } | null>(null)
  // NEW (identity module modernization): surfaces deactivate/cancel-invite
  // failures inside the confirm modal itself — see deactivateMutation's
  // onError comment for why the outer `error` state (which lives in the
  // Team/Roles views, not the modal) isn't the right place for this.
  const [confirmError, setConfirmError] = useState('')

  const [inviteForm, setInviteForm] = useState({
    email: '', firstName: '', lastName: '', jobTitle: '', department: '', roleId: '',
  })
  // NEW (identity module modernization): Edit User previously read raw
  // values straight off the DOM via document.getElementById on submit,
  // with no validation anywhere in between — a cleared First/Last name
  // field submitted exactly as "" (UpdateUserRequest.firstName/lastName
  // are now @NotBlank server-side, but the UI gave no indication why
  // Save would fail, and previously it wouldn't have failed at all: the
  // backend used to accept the blank value and silently wipe the name).
  // Converted to controlled state, matching the Invite modal's own
  // pattern directly above, so the Save button can be disabled the same
  // way inviteForm's already is.
  const [editForm, setEditForm] = useState({
    firstName: '', lastName: '', jobTitle: '', department: '', roleId: '',
  })
  const [roleForm, setRoleForm] = useState({ name: '', description: '' })
  const [selectedPerms, setSelectedPerms] = useState<Set<string>>(new Set())

  // ── Queries ───────────────────────────────────────────────────────────────
  const { data: users = [], isLoading: loadingUsers } = useQuery<User[]>({
    queryKey: ['team-users'],
    queryFn: async () => (await apiClient.get('/api/v1/identity/users')).data,
  })
  const { data: roles = [] } = useQuery<Role[]>({
    queryKey: ['team-roles'],
    queryFn: async () => (await apiClient.get('/api/v1/identity/roles')).data,
  })
  const { data: permissions = [] } = useQuery<Permission[]>({
    queryKey: ['team-permissions'],
    queryFn: async () => (await apiClient.get('/api/v1/identity/permissions')).data,
  })
  const { data: invitations = [] } = useQuery<Invitation[]>({
    queryKey: ['team-invitations'],
    queryFn: async () => (await apiClient.get('/api/v1/identity/invitations')).data,
  })

  const invalidate = () => {
    qc.invalidateQueries({ queryKey: ['team-users'] })
    qc.invalidateQueries({ queryKey: ['team-invitations'] })
    qc.invalidateQueries({ queryKey: ['team-roles'] })
    qc.invalidateQueries({ queryKey: ['team-seat-usage'] })
  }

  // ── Mutations ─────────────────────────────────────────────────────────────
  const inviteMutation = useMutation({
    mutationFn: (body: any) => apiClient.post('/api/v1/identity/users/invite', body),
    onSuccess: (res: any) => {
      invalidate(); setShowInvite(false)
      setInviteForm({ email: '', firstName: '', lastName: '', jobTitle: '', department: '', roleId: '' }); setError('')
      if (res?.data?.emailSent === false) setNotice('The invitation was saved but the email could not be sent. Use Resend to try again.')
    },
    onError: (e: any) => setError(e.response?.data?.message || 'Failed to send invitation'),
  })
  const updateUserMutation = useMutation({
    mutationFn: ({ id, body }: { id: string; body: any }) => apiClient.put(`/api/v1/identity/users/${id}`, body),
    onSuccess: () => { invalidate(); setEditUser(null); setError('') },
    onError: (e: any) => setError(e.response?.data?.message || 'Failed to update user'),
  })
  const deactivateMutation = useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/identity/users/${id}/deactivate`),
    // NEW: closes the confirm modal on success. On error, isPending
    // still resolves to false automatically (no onError needed for
    // that) — the modal just stays open with the button re-enabled so
    // the user can retry or cancel instead of it silently vanishing.
    onSuccess: () => { invalidate(); setConfirmAction(null) },
    // FIX (identity module modernization): had no onError at all — a
    // rejected deactivation (e.g. the new "you're the tenant's only
    // remaining administrator" guard) failed completely silently: the
    // confirm modal's button just re-enabled with no explanation, no
    // different from a successful retry-able transient error. Surfaced
    // via confirmError below rather than the outer `error` state, since
    // this failure happens while the confirm modal — not the edit
    // modal `error` sits inside — is the thing still open.
    onError: (e: any) => setConfirmError(e.response?.data?.message || 'Failed to deactivate user'),
  })
  const unlockMutation = useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/identity/users/${id}/unlock-signin`),
    onSuccess: (res: any) => setNotice(res?.data?.data > 0 ? 'Sign-in unlocked. They can try again now.' : 'They were not paused. Nothing changed.'),
    onError: (e: any) => setNotice(e.response?.data?.message || 'Could not unlock sign-in'),
  })
  const resetTwoStepMutation = useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/identity/users/${id}/two-step/reset`),
    onSuccess: () => { setConfirmAction(null); setNotice('Two-step sign-in was reset. They can sign in with their password and set it up again.') },
    onError: (e: any) => setConfirmError(e.response?.data?.message || 'Could not reset two-step sign-in'),
  })
  const reactivateMutation = useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/identity/users/${id}/reactivate`),
    onSuccess: () => invalidate(),
  })
  const resendInviteMutation = useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/identity/invitations/${id}/resend`),
    onSuccess: (res: any) => {
      invalidate()
      setNotice(res?.data?.emailSent === false
        ? 'A new link was created but the email could not be sent. Try again shortly.'
        : 'Invitation sent again with a new link. The old link no longer works.')
    },
    onError: (e: any) => setNotice(e.response?.data?.message || 'Failed to resend invitation'),
  })
  const cancelInviteMutation = useMutation({
    mutationFn: (id: string) => apiClient.delete(`/api/v1/identity/invitations/${id}`),
    onSuccess: () => { invalidate(); setConfirmAction(null) },
    // FIX (identity module modernization): same silent-failure gap as
    // deactivateMutation above — this UI only ever shows Cancel for
    // PENDING invitations, but the backend now rejects cancelling a
    // no-longer-pending one (e.g. accepted moments earlier by the
    // invitee in a race), and that rejection had nowhere to go.
    onError: (e: any) => setConfirmError(e.response?.data?.message || 'Failed to cancel invitation'),
  })
  const createRoleMutation = useMutation({
    mutationFn: (body: any) => apiClient.post('/api/v1/identity/roles', body),
    onSuccess: () => { invalidate(); setShowRole(false); setRoleForm({ name: '', description: '' }); setSelectedPerms(new Set()); setError('') },
    onError: (e: any) => setError(e.response?.data?.message || 'Failed to create role'),
  })
  const updateRolePermsMutation = useMutation({
    mutationFn: ({ id, permIds }: { id: string; permIds: string[] }) =>
      apiClient.put(`/api/v1/identity/roles/${id}/permissions`, permIds),
    onSuccess: () => { invalidate(); setEditRole(null); setSelectedPerms(new Set()) },
    onError: (e: any) => setError(e.response?.data?.message || 'Failed to update role'),
  })

  const renameRoleMutation = useMutation({
    mutationFn: ({ id, body }: { id: string; body: { name: string; description: string } }) => apiClient.put(`/api/v1/identity/roles/${id}`, body),
    onSuccess: () => { invalidate(); setRenameRole(null); setError('') },
    onError: (e: RoleApiError) => setError(e.response?.data?.message || 'Failed to update role'),
  })
  const cloneRoleMutation = useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/identity/roles/${id}/clone`, {}),
    onSuccess: () => { invalidate(); setError('') },
    onError: (e: RoleApiError) => setError(e.response?.data?.message || 'Failed to clone role'),
  })
  const deleteRoleMutation = useMutation({
    mutationFn: (id: string) => apiClient.delete(`/api/v1/identity/roles/${id}`),
    onSuccess: () => { invalidate(); setConfirmAction(null); setConfirmError('') },
    onError: (e: RoleApiError) => setConfirmError(e.response?.data?.message || 'Failed to delete role'),
  })

  // ── Helpers ───────────────────────────────────────────────────────────────
  const initials = (u: User) => `${u.firstName[0]}${u.lastName[0]}`.toUpperCase()
  const fmtDate  = (d: string) => new Date(d).toLocaleDateString('en-ZA', { day: 'numeric', month: 'short', year: 'numeric' })
  const permMap  = Object.fromEntries(permissions.map(p => [p.name, p.id]))

  const openEditRole = (role: Role) => {
    setEditRole(role)
    setSelectedPerms(new Set(role.permissions.map(pname => permMap[pname]).filter(Boolean)))
    setError('')
  }

  const pendingInvites = invitations.filter(i => i.status === 'PENDING' && new Date(i.expiresAt).getTime() > Date.now()).length

  return (
    <div style={{ fontFamily: "'Inter', system-ui, sans-serif" }}>

      <SeatUsage />

      {/* Sub-nav */}
      <div style={{ display: 'flex', gap: 4, borderBottom: '1px solid var(--hf-border)', marginBottom: 24 }}>
        {[
          { id: 'users' as const,   label: `Team (${users.length})` },
          { id: 'roles' as const,   label: `Roles (${roles.length})` },
          { id: 'invites' as const, label: `Invitations${pendingInvites > 0 ? ` (${pendingInvites} pending)` : ''}` },
        ].map(t => (
          <button key={t.id} onClick={() => setActiveView(t.id)}
            style={{ padding: '8px 16px', background: 'none', border: 'none', cursor: 'pointer', fontSize: 14, fontWeight: activeView === t.id ? 600 : 400, color: activeView === t.id ? 'var(--hf-accent-text)' : 'var(--hf-text-muted)', borderBottom: activeView === t.id ? '2px solid var(--hf-accent)' : '2px solid transparent', marginBottom: -1 }}>
            {t.label}
          </button>
        ))}
      </div>

      {/* ── USERS ──────────────────────────────────────────────────────── */}
      {activeView === 'users' && (
        <div>
          <div style={{ display: 'flex', justifyContent: 'flex-end', marginBottom: 16 }}>
            <button onClick={() => { setShowInvite(true); setError('') }}
              style={{ display: 'flex', alignItems: 'center', gap: 7, background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 9, padding: '10px 18px', fontSize: 14, fontWeight: 600, cursor: 'pointer' }}>
              <Plus size={15} /> Invite user
            </button>
            {canInvite && <Link to="/settings/people-import" style={{ marginLeft: 10, display: 'flex', alignItems: 'center', gap: 7, border: '1px solid var(--hf-border-strong)', color: 'var(--hf-text-secondary)', borderRadius: 9, padding: '10px 18px', fontSize: 14, fontWeight: 600, textDecoration: 'none' }}>
              <Upload size={15} aria-hidden="true" /> Import from a file
            </Link>}
          </div>

          {loadingUsers ? (
            <div style={{ textAlign: 'center', padding: 48, color: 'var(--hf-text-faint)' }}>Loading team...</div>
          ) : (
            <div style={{ background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 14, overflow: 'hidden' }}>
              <table style={{ width: '100%', borderCollapse: 'collapse' }}>
                <thead>
                  <tr style={{ background: 'var(--hf-surface-muted)', borderBottom: '1px solid var(--hf-border-subtle)' }}>
                    {['Team member', 'Role', 'Department', 'Status', ''].map(h => (
                      <th key={h} style={{ textAlign: 'left', padding: '10px 16px', fontSize: 11, fontWeight: 700, color: 'var(--hf-text-faint)', textTransform: 'uppercase', letterSpacing: '0.05em' }}>{h}</th>
                    ))}
                  </tr>
                </thead>
                <tbody>
                  {users.map(u => {
                    const ss = STATUS_STYLE[u.status] || STATUS_STYLE.ACTIVE
                    return (
                      <tr key={u.id} style={{ borderBottom: '1px solid var(--hf-border-subtle)' }}
                        onMouseEnter={e => (e.currentTarget.style.background = 'var(--hf-surface-muted)')}
                        onMouseLeave={e => (e.currentTarget.style.background = 'var(--hf-surface)')}>
                        <td style={{ padding: '14px 16px' }}>
                          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                            <div style={{ width: 36, height: 36, borderRadius: '50%', background: 'var(--hf-info-soft)', display: 'flex', alignItems: 'center', justifyContent: 'center', fontSize: 12, fontWeight: 700, color: 'var(--hf-info-text)', flexShrink: 0 }}>
                              {initials(u)}
                            </div>
                            <div>
                              <div style={{ fontWeight: 700, fontSize: 14, color: 'var(--hf-text)' }}>{u.firstName} {u.lastName}</div>
                              <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>{u.email}</div>
                            </div>
                          </div>
                        </td>
                        <td style={{ padding: '14px 16px', fontSize: 13, color: 'var(--hf-text-secondary)' }}>
                          {u.roles.map(r => (
                            <span key={r} style={{ background: 'var(--hf-info-soft)', color: 'var(--hf-info-text)', padding: '2px 8px', borderRadius: 20, fontSize: 11, fontWeight: 600, marginRight: 4 }}>{r}</span>
                          ))}
                        </td>
                        <td style={{ padding: '14px 16px', fontSize: 13, color: 'var(--hf-text-muted)' }}>
                          {u.department || u.jobTitle || '—'}
                        </td>
                        <td style={{ padding: '14px 16px' }}>
                          <span style={{ background: ss.bg, color: ss.color, padding: '3px 9px', borderRadius: 20, fontSize: 12, fontWeight: 600 }}>{ss.label}</span>
                        </td>
                        <td style={{ padding: '14px 16px' }}>
                          <div style={{ display: 'flex', gap: 6, justifyContent: 'flex-end' }}>
                            {canSiteAccess && u.status === 'ACTIVE' && (
                              <button onClick={() => setAccessUser(u)} aria-label={`Site access for ${u.firstName} ${u.lastName}`}
                                style={{ display: 'flex', alignItems: 'center', gap: 5, padding: '5px 10px', background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 7, fontSize: 12, color: 'var(--hf-text-secondary)', cursor: 'pointer' }}>
                                <Shield size={12} /> Site access
                              </button>
                            )}
                            <button onClick={() => {
                              setEditUser(u)
                              setEditForm({ firstName: u.firstName, lastName: u.lastName, jobTitle: u.jobTitle ?? '', department: u.department ?? '', roleId: '' })
                              setError('')
                            }}
                              style={{ display: 'flex', alignItems: 'center', gap: 5, padding: '5px 10px', background: 'var(--hf-info-soft)', border: '1px solid var(--hf-info-border)', borderRadius: 7, fontSize: 12, color: 'var(--hf-info-text)', cursor: 'pointer' }}>
                              <Pencil size={12} /> Edit
                            </button>
                            {u.status === 'ACTIVE' && (
                              <button onClick={() => unlockMutation.mutate(u.id)} title="Lift a temporary sign-in pause after repeated wrong passwords"
                                style={{ display: 'flex', alignItems: 'center', gap: 5, padding: '5px 10px', background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 7, fontSize: 12, color: 'var(--hf-text-secondary)', cursor: 'pointer' }}>
                                Unlock sign-in
                              </button>
                            )}
                            {u.status === 'ACTIVE' && canUpdate && u.id !== myUserId && (
                              <button onClick={() => { setConfirmError(''); setConfirmAction({
                                title: 'Reset two-step sign-in',
                                message: `Only do this when ${u.firstName} lost their phone and their recovery codes. They are signed out everywhere, sign in with their password and set it up again. We tell them by email.`,
                                confirmLabel: 'Reset', onConfirm: () => resetTwoStepMutation.mutate(u.id),
                              }) }}
                                style={{ display: 'flex', alignItems: 'center', gap: 5, padding: '5px 10px', background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 7, fontSize: 12, color: 'var(--hf-text-secondary)', cursor: 'pointer' }}>
                                Reset two-step
                              </button>
                            )}
                            {u.status === 'ACTIVE' ? (
                              <button onClick={() => { setConfirmError(''); setConfirmAction({
                                title: 'Deactivate team member',
                                message: `Deactivate ${u.firstName} ${u.lastName}? They'll lose access immediately. Their account and history are kept and can be restored by reactivating them later.`,
                                confirmLabel: 'Deactivate',
                                onConfirm: () => deactivateMutation.mutate(u.id),
                              }) }}
                                style={{ display: 'flex', alignItems: 'center', gap: 5, padding: '5px 10px', background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)', borderRadius: 7, fontSize: 12, color: 'var(--hf-danger-text)', cursor: 'pointer' }}>
                                <UserX size={12} /> Deactivate
                              </button>
                            ) : (
                              <button onClick={() => reactivateMutation.mutate(u.id)}
                                style={{ display: 'flex', alignItems: 'center', gap: 5, padding: '5px 10px', background: 'var(--hf-success-soft)', border: '1px solid var(--hf-success-border-subtle)', borderRadius: 7, fontSize: 12, color: 'var(--hf-success-text-strong)', cursor: 'pointer' }}>
                                <UserCheck size={12} /> Reactivate
                              </button>
                            )}
                          </div>
                        </td>
                      </tr>
                    )
                  })}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}

      {/* ── ROLES ──────────────────────────────────────────────────────── */}
      {activeView === 'roles' && (
        <div>
          <div style={{ display: 'flex', justifyContent: 'flex-end', marginBottom: 16 }}>
            <button onClick={() => { setShowRole(true); setSelectedPerms(new Set()); setError('') }}
              style={{ display: 'flex', alignItems: 'center', gap: 7, background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 9, padding: '10px 18px', fontSize: 14, fontWeight: 600, cursor: 'pointer' }}>
              <Plus size={15} /> Create role
            </button>
          </div>

          <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
            {roles.map(role => {
              const isExpanded = expandedRole === role.id
              const isAdmin = role.name === 'ADMIN'
              return (
                <div key={role.id} style={{ background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 12, overflow: 'hidden' }}>
                  <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '16px 20px', cursor: 'pointer' }}
                    onClick={() => setExpandedRole(isExpanded ? null : role.id)}>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
                      <div style={{ width: 36, height: 36, borderRadius: 9, background: isAdmin ? 'var(--hf-info-soft)' : 'var(--hf-success-soft)', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
                        <Shield size={16} style={{ color: isAdmin ? 'var(--hf-info-text)' : 'var(--hf-accent-text)' }} />
                      </div>
                      <div>
                        <div style={{ fontWeight: 700, fontSize: 14, color: 'var(--hf-text)', display: 'flex', alignItems: 'center', gap: 8 }}>
                          {role.name}
                          {isAdmin && <span style={{ background: 'var(--hf-info-soft)', color: 'var(--hf-info-text)', padding: '1px 8px', borderRadius: 20, fontSize: 11, fontWeight: 600 }}>System</span>}
                        </div>
                        <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>
                          {/* FIX: role.permissions is typed (and actually serialized) as string[]
                              — plain arrays have no .size in JS/TS, only .length. `.size` was
                              always undefined here, silently falling through to .length on every
                              render; this was a real `tsc -b` error (TS2339), not just untidy. */}
                          {role.description || '—'} · {role.userCount} user{role.userCount !== 1 ? 's' : ''} · {role.permissions.length} permissions
                        </div>
                      </div>
                    </div>
                    <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
                      {!isAdmin && (
                        <button onClick={e => { e.stopPropagation(); openEditRole(role) }}
                          style={{ display: 'flex', alignItems: 'center', gap: 5, padding: '5px 10px', background: 'var(--hf-info-soft)', border: '1px solid var(--hf-info-border)', borderRadius: 7, fontSize: 12, color: 'var(--hf-info-text)', cursor: 'pointer' }}>
                          <Pencil size={12} /> Edit permissions
                        </button>
                      )}
                      {!isAdmin && (
                        <>
                          <button onClick={e => { e.stopPropagation(); setRenameRole(role); setRenameForm({ name: role.name, description: role.description ?? '' }); setError('') }}
                            style={{ padding: '5px 10px', background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 7, fontSize: 12, color: 'var(--hf-text-secondary)', cursor: 'pointer' }}>
                            Rename
                          </button>
                          <button disabled={cloneRoleMutation.isPending} onClick={e => { e.stopPropagation(); cloneRoleMutation.mutate(role.id) }}
                            style={{ padding: '5px 10px', background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 7, fontSize: 12, color: 'var(--hf-text-secondary)', cursor: 'pointer' }}>
                            Clone
                          </button>
                          <button onClick={e => {
                            e.stopPropagation()
                            setConfirmError('')
                            setConfirmAction({ title: `Delete ${role.name}?`, message: role.userCount > 0 ? `${role.userCount} user${role.userCount === 1 ? ' holds' : 's hold'} this role, so it cannot be deleted until they are moved to another role.` : 'This removes the role. Nobody holds it.', confirmLabel: 'Delete role', onConfirm: () => deleteRoleMutation.mutate(role.id) })
                          }}
                            style={{ padding: '5px 10px', background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 7, fontSize: 12, color: 'var(--hf-danger, #b42318)', cursor: 'pointer' }}>
                            Delete
                          </button>
                        </>
                      )}
                      {isExpanded ? <ChevronUp size={15} style={{ color: 'var(--hf-text-faint)' }} /> : <ChevronDown size={15} style={{ color: 'var(--hf-text-faint)' }} />}
                    </div>
                  </div>
                  {isExpanded && (
                    <div style={{ borderTop: '1px solid var(--hf-border-subtle)', padding: '14px 20px', background: 'var(--hf-surface-muted)' }}>
                      <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--hf-text-faint)', letterSpacing: '0.06em', marginBottom: 10 }}>PERMISSIONS</div>
                      <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6 }}>
                        {[...(role.permissions as unknown as string[])].sort().map(pname => (
                          <span key={pname} style={{ background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', padding: '3px 10px', borderRadius: 20, fontSize: 11, color: 'var(--hf-text-secondary)' }}>{pname}</span>
                        ))}
                      </div>
                    </div>
                  )}
                </div>
              )
            })}
          </div>
        </div>
      )}

      {/* ── INVITATIONS ────────────────────────────────────────────────── */}
      {notice && (
        <div role="status" style={{ display: 'flex', justifyContent: 'space-between', gap: 12, margin: '0 0 14px', padding: '10px 14px', background: 'var(--hf-warning-soft-strong)', color: 'var(--hf-warning-text-deep)', borderRadius: 8, fontSize: 13 }}>
          <span>{notice}</span>
          <button onClick={() => setNotice('')} aria-label="Dismiss" style={{ background: 'none', border: 'none', cursor: 'pointer', color: 'inherit' }}>×</button>
        </div>
      )}
      {activeView === 'invites' && (
        <div>
          {invitations.length === 0 ? (
            <div style={{ textAlign: 'center', padding: '48px 20px', color: 'var(--hf-text-faint)' }}>
              <Mail size={32} style={{ marginBottom: 12, opacity: 0.3 }} />
              <div style={{ fontWeight: 600, color: 'var(--hf-text-tertiary)' }}>No invitations sent yet</div>
              <div style={{ fontSize: 13, marginTop: 4 }}>Invite your team members from the Team tab.</div>
            </div>
          ) : (
            <div style={{ background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 14, overflow: 'hidden' }}>
              <table style={{ width: '100%', borderCollapse: 'collapse' }}>
                <thead>
                  <tr style={{ background: 'var(--hf-surface-muted)', borderBottom: '1px solid var(--hf-border-subtle)' }}>
                    {['Invited person', 'Role', 'Sent', 'Expires', 'Status', ''].map(h => (
                      <th key={h} style={{ textAlign: 'left', padding: '10px 16px', fontSize: 11, fontWeight: 700, color: 'var(--hf-text-faint)', textTransform: 'uppercase', letterSpacing: '0.05em' }}>{h}</th>
                    ))}
                  </tr>
                </thead>
                <tbody>
                  {invitations.map(inv => {
                    const ss = STATUS_STYLE[inv.status] || STATUS_STYLE.PENDING
                    return (
                      <tr key={inv.id} style={{ borderBottom: '1px solid var(--hf-border-subtle)' }}>
                        <td style={{ padding: '14px 16px' }}>
                          <div style={{ fontWeight: 600, fontSize: 14, color: 'var(--hf-text)' }}>{inv.firstName} {inv.lastName}</div>
                          <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>{inv.email}</div>
                        </td>
                        <td style={{ padding: '14px 16px', fontSize: 13 }}>
                          <span style={{ background: 'var(--hf-info-soft)', color: 'var(--hf-info-text)', padding: '2px 8px', borderRadius: 20, fontSize: 11, fontWeight: 600 }}>{inv.roleName}</span>
                        </td>
                        <td style={{ padding: '14px 16px', fontSize: 13, color: 'var(--hf-text-muted)' }}>{fmtDate(inv.createdAt)}</td>
                        <td style={{ padding: '14px 16px', fontSize: 13, color: 'var(--hf-text-muted)' }}>
                          <div style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
                            <Clock size={12} /> {fmtDate(inv.expiresAt)}
                          </div>
                        </td>
                        <td style={{ padding: '14px 16px' }}>
                          <span style={{ background: ss.bg, color: ss.color, padding: '3px 9px', borderRadius: 20, fontSize: 12, fontWeight: 600 }}>{ss.label}</span>
                        </td>
                        <td style={{ padding: '14px 16px' }}>
                          {(inv.status === 'PENDING' || inv.status === 'EXPIRED') && (
                            <button onClick={() => resendInviteMutation.mutate(inv.id)}
                              disabled={resendInviteMutation.isPending}
                              style={{ padding: '5px 10px', marginRight: 6, background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 7, fontSize: 12, color: 'var(--hf-text-secondary)', cursor: 'pointer' }}>
                              Resend
                            </button>
                          )}
                          {inv.status === 'PENDING' && (
                            <button onClick={() => { setConfirmError(''); setConfirmAction({
                              title: 'Cancel invitation',
                              message: `Cancel the invitation sent to ${inv.firstName} ${inv.lastName}? They won't be able to accept it anymore, and you'll need to send a new invitation if you change your mind.`,
                              confirmLabel: 'Cancel invitation',
                              onConfirm: () => cancelInviteMutation.mutate(inv.id),
                            }) }}
                              style={{ padding: '5px 10px', background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)', borderRadius: 7, fontSize: 12, color: 'var(--hf-danger-text)', cursor: 'pointer' }}>
                              Cancel
                            </button>
                          )}
                        </td>
                      </tr>
                    )
                  })}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}

      {/* ── INVITE MODAL ───────────────────────────────────────────────── */}
      {showInvite && (
        <Modal title="Invite team member" onClose={() => { setShowInvite(false); setError('') }}>
          <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
              <Field label="First name *"><input value={inviteForm.firstName} onChange={e => setInviteForm(f => ({ ...f, firstName: e.target.value }))} placeholder="Jane" style={inp} autoFocus /></Field>
              <Field label="Last name *"><input value={inviteForm.lastName} onChange={e => setInviteForm(f => ({ ...f, lastName: e.target.value }))} placeholder="Dlamini" style={inp} /></Field>
            </div>
            <Field label="Work email *"><input type="email" value={inviteForm.email} onChange={e => setInviteForm(f => ({ ...f, email: e.target.value }))} placeholder="jane@company.co.za" style={inp} /></Field>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
              <Field label="Job title"><input value={inviteForm.jobTitle} onChange={e => setInviteForm(f => ({ ...f, jobTitle: e.target.value }))} placeholder="Sales Manager" style={inp} /></Field>
              <Field label="Department"><input value={inviteForm.department} onChange={e => setInviteForm(f => ({ ...f, department: e.target.value }))} placeholder="Sales" style={inp} /></Field>
            </div>
            <Field label="Role">
              <select value={inviteForm.roleId} onChange={e => setInviteForm(f => ({ ...f, roleId: e.target.value }))} style={{ ...inp, background: 'var(--hf-surface)' }}>
                <option value="">Select a role...</option>
                {roles.map(r => <option key={r.id} value={r.id}>{r.name}{r.description ? ` — ${r.description}` : ''}</option>)}
              </select>
            </Field>
            <div style={{ padding: '10px 14px', background: 'var(--hf-success-soft)', border: '1px solid var(--hf-success-border-subtle)', borderRadius: 8, fontSize: 13, color: 'var(--hf-success-text-strong)' }}>
              An invitation email will be sent. The invite expires in 72 hours. The user sets their own password on acceptance.
            </div>
          </div>
          {error && <ErrMsg msg={error} />}
          <Footer
            onCancel={() => { setShowInvite(false); setError('') }}
            onSubmit={() => inviteMutation.mutate({
              email: inviteForm.email, firstName: inviteForm.firstName,
              lastName: inviteForm.lastName, jobTitle: inviteForm.jobTitle || null,
              department: inviteForm.department || null,
              roleId: inviteForm.roleId || null,
            })}
            loading={inviteMutation.isPending}
            disabled={!inviteForm.email || !inviteForm.firstName || !inviteForm.lastName}
            label="Send invitation"
          />
        </Modal>
      )}

      {/* ── EDIT USER MODAL ────────────────────────────────────────────── */}
      {accessUser && (
        <Modal title={`Site access — ${accessUser.firstName} ${accessUser.lastName}`} onClose={() => setAccessUser(null)}>
          <SiteAccessPanel userId={accessUser.id} userName={`${accessUser.firstName} ${accessUser.lastName}`} actorId={myUserId} onClose={() => setAccessUser(null)} />
        </Modal>
      )}
      {editUser && (
        <Modal title={`Edit — ${editUser.firstName} ${editUser.lastName}`} onClose={() => { setEditUser(null); setError('') }}>
          <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
              <Field label="First name *">
                <input value={editForm.firstName} onChange={e => setEditForm(f => ({ ...f, firstName: e.target.value }))}
                  style={{ ...inp, borderColor: !editForm.firstName.trim() ? 'var(--hf-danger-border)' : 'var(--hf-border)' }} />
              </Field>
              <Field label="Last name *">
                <input value={editForm.lastName} onChange={e => setEditForm(f => ({ ...f, lastName: e.target.value }))}
                  style={{ ...inp, borderColor: !editForm.lastName.trim() ? 'var(--hf-danger-border)' : 'var(--hf-border)' }} />
              </Field>
            </div>
            <Field label="Job title">
              <input value={editForm.jobTitle} onChange={e => setEditForm(f => ({ ...f, jobTitle: e.target.value }))} placeholder="Sales Manager" style={inp} />
            </Field>
            <Field label="Department">
              <input value={editForm.department} onChange={e => setEditForm(f => ({ ...f, department: e.target.value }))} placeholder="Sales" style={inp} />
            </Field>
            <Field label="Change role">
              <select value={editForm.roleId} onChange={e => setEditForm(f => ({ ...f, roleId: e.target.value }))} style={{ ...inp, background: 'var(--hf-surface)' }}>
                <option value="">Keep current role ({editUser.roles.join(', ')})</option>
                {roles.map(r => <option key={r.id} value={r.id}>{r.name}</option>)}
              </select>
            </Field>
          </div>
          {error && <ErrMsg msg={error} />}
          <Footer
            onCancel={() => { setEditUser(null); setError('') }}
            onSubmit={() => {
              setError('')
              const firstName = editForm.firstName.trim()
              const lastName  = editForm.lastName.trim()
              // FIX: mirrors the backend's new @NotBlank on
              // UpdateUserRequest — validated here too so the person
              // gets an immediate inline reason instead of a round-trip
              // 400. Blank names are the specific bug this whole change
              // closes; everything else on this form stays genuinely
              // optional, matching the API contract.
              if (!firstName || !lastName) {
                setError('First name and last name are required')
                return
              }
              updateUserMutation.mutate({
                id: editUser.id,
                body: {
                  firstName, lastName,
                  jobTitle: editForm.jobTitle.trim() || null,
                  department: editForm.department.trim() || null,
                  roleId: editForm.roleId || null,
                },
              })
            }}
            loading={updateUserMutation.isPending}
            disabled={!editForm.firstName.trim() || !editForm.lastName.trim()}
            label="Save changes"
          />
        </Modal>
      )}

      {/* ── CREATE ROLE MODAL ──────────────────────────────────────────── */}
      {showRole && (
        <Modal title="Create role" onClose={() => { setShowRole(false); setError('') }} wide>
          <div style={{ display: 'flex', flexDirection: 'column', gap: 14, marginBottom: 20 }}>
            <Field label="Role name *"><input value={roleForm.name} onChange={e => setRoleForm(f => ({ ...f, name: e.target.value }))} placeholder="MANAGER" style={inp} autoFocus /></Field>
            <Field label="Description"><input value={roleForm.description} onChange={e => setRoleForm(f => ({ ...f, description: e.target.value }))} placeholder="Department managers with reporting access" style={inp} /></Field>
          </div>
          <PermissionPicker
            permissions={permissions}
            selected={selectedPerms}
            onToggle={pid => setSelectedPerms(prev => {
              const next = new Set(prev)
              next.has(pid) ? next.delete(pid) : next.add(pid)
              return next
            })}
          />
          {error && <ErrMsg msg={error} />}
          <Footer
            onCancel={() => { setShowRole(false); setError('') }}
            onSubmit={() => createRoleMutation.mutate({ name: roleForm.name, description: roleForm.description, permissionIds: Array.from(selectedPerms) })}
            loading={createRoleMutation.isPending}
            disabled={!roleForm.name}
            label="Create role"
          />
        </Modal>
      )}

      {renameRole && (
        <Modal title={`Rename — ${renameRole.name}`} onClose={() => { setRenameRole(null); setError('') }}>
          <div style={{ display: 'flex', flexDirection: 'column', gap: 14, marginBottom: 20 }}>
            <Field label="Role name *"><input value={renameForm.name} onChange={e => setRenameForm(f => ({ ...f, name: e.target.value }))} style={inp} autoFocus /></Field>
            <Field label="Description"><input value={renameForm.description} onChange={e => setRenameForm(f => ({ ...f, description: e.target.value }))} style={inp} /></Field>
          </div>
          {error && <ErrMsg msg={error} />}
          <Footer
            onCancel={() => { setRenameRole(null); setError('') }}
            onSubmit={() => renameRoleMutation.mutate({ id: renameRole.id, body: renameForm })}
            loading={renameRoleMutation.isPending}
            disabled={!renameForm.name.trim()}
            label="Save"
          />
        </Modal>
      )}

      {/* ── EDIT ROLE PERMISSIONS MODAL ────────────────────────────────── */}
      {editRole && (
        <Modal title={`Permissions — ${editRole.name}`} onClose={() => { setEditRole(null); setError('') }} wide>
          <PermissionPicker
            permissions={permissions}
            selected={selectedPerms}
            onToggle={pid => setSelectedPerms(prev => {
              const next = new Set(prev)
              next.has(pid) ? next.delete(pid) : next.add(pid)
              return next
            })}
          />
          {error && <ErrMsg msg={error} />}
          <Footer
            onCancel={() => { setEditRole(null); setError('') }}
            onSubmit={() => updateRolePermsMutation.mutate({ id: editRole.id, permIds: Array.from(selectedPerms) })}
            loading={updateRolePermsMutation.isPending}
            disabled={false}
            label="Save permissions"
          />
        </Modal>
      )}

      {/* ── CONFIRM MODAL ──────────────────────────────────────────────── */}
      {/* NEW: shared confirm dialog for destructive actions (deactivate
          user, cancel invitation) — replaces raw window.confirm() calls.
          Only one of these two mutations can be in flight at a time
          since only one confirmAction can be open, so it's safe to OR
          their isPending flags for the button's loading state. */}
      {confirmAction && (
        <ConfirmModal
          title={confirmAction.title}
          message={confirmAction.message}
          confirmLabel={confirmAction.confirmLabel}
          onConfirm={confirmAction.onConfirm}
          onCancel={() => { setConfirmAction(null); setConfirmError('') }}
          loading={deactivateMutation.isPending || cancelInviteMutation.isPending || deleteRoleMutation.isPending || resetTwoStepMutation.isPending}
          error={confirmError}
        />
      )}
    </div>
  )
}

// ── Permission picker component ────────────────────────────────────────────────
function PermissionPicker({ permissions, selected, onToggle }: {
  permissions: Permission[]
  selected: Set<string>
  onToggle: (id: string) => void
}) {
  // FIX: permById was computed but never read anywhere below — a real
  // `tsc -b` error (TS6133), not just dead code left for later.
  return (
    <div>
      <div style={{ fontSize: 13, fontWeight: 600, color: 'var(--hf-text-secondary)', marginBottom: 12 }}>
        Permissions — {selected.size} selected
      </div>
      {groupPermissions(permissions).map(([group, groupPerms]) => {
        return (
          <div key={group} style={{ marginBottom: 14 }}>
            <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--hf-text-faint)', letterSpacing: '0.06em', marginBottom: 8 }}>{groupLabel(group).toUpperCase()}</div>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 6 }}>
              {groupPerms.map(p => {
                const checked = selected.has(p.id)
                return (
                  <div key={p.id} onClick={() => onToggle(p.id)}
                    style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '8px 12px', border: `1px solid ${checked ? 'var(--hf-accent)' : 'var(--hf-border)'}`, borderRadius: 8, cursor: 'pointer', background: checked ? 'var(--hf-success-soft)' : 'var(--hf-surface)', transition: 'all 0.12s' }}>
                    <div style={{ width: 16, height: 16, borderRadius: 4, border: `1.5px solid ${checked ? 'var(--hf-accent)' : 'var(--hf-border-strong)'}`, background: checked ? 'var(--hf-accent)' : 'var(--hf-surface)', display: 'flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                      {checked && <Check size={10} style={{ color: "var(--hf-text-on-solid)" }} strokeWidth={3} />}
                    </div>
                    <div>
                      <div style={{ fontSize: 12, fontWeight: 600, color: 'var(--hf-text)' }}>{p.name}</div>
                      <div style={{ fontSize: 11, color: 'var(--hf-text-faint)' }}>{p.description}</div>
                    </div>
                  </div>
                )
              })}
            </div>
          </div>
        )
      })}
    </div>
  )
}

// ── Shared helpers ─────────────────────────────────────────────────────────────
function Modal({ title, onClose, children, wide }: { title: string; onClose: () => void; children: React.ReactNode; wide?: boolean }) {
  return (
    <div style={{ position: 'fixed', inset: 0, background: 'rgba(15,23,42,0.5)', display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 1000 }}>
      <div style={{ background: 'var(--hf-surface)', borderRadius: 16, padding: 28, width: wide ? 680 : 520, maxHeight: '88vh', overflowY: 'auto', boxShadow: '0 20px 60px rgba(0,0,0,0.2)' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 22 }}>
          <h3 style={{ margin: 0, fontSize: 17, fontWeight: 700, color: 'var(--hf-text)' }}>{title}</h3>
          <button onClick={onClose} style={{ background: 'none', border: 'none', cursor: 'pointer', color: 'var(--hf-text-faint)', display: 'flex' }}><X size={20} /></button>
        </div>
        {children}
      </div>
    </div>
  )
}
// NEW: styled replacement for window.confirm(). Deliberately its own
// small component rather than a variant of Modal above — Modal is built
// around a title bar + arbitrary form content + Footer, whereas this is
// a fixed icon/title/message/two-button shape that never needs to grow
// form fields. Kept in this file rather than a shared components dir
// since TeamTab is currently its only caller.
function ConfirmModal({ title, message, confirmLabel, onConfirm, onCancel, loading, error }: {
  title: string
  message: string
  confirmLabel: string
  onConfirm: () => void
  onCancel: () => void
  loading: boolean
  // NEW (identity module modernization): surfaces a rejected confirm
  // action (e.g. the backend's "only remaining administrator" guard)
  // instead of the confirm just silently re-enabling with no
  // explanation — see deactivateMutation/cancelInviteMutation's own
  // onError comments above for the bug this closes.
  error?: string
}) {
  return (
    <div style={{ position: 'fixed', inset: 0, background: 'rgba(15,23,42,0.5)', display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 1100 }}>
      <div style={{ background: 'var(--hf-surface)', borderRadius: 16, padding: 26, width: 420, boxShadow: '0 20px 60px rgba(0,0,0,0.2)' }}>
        <div style={{ display: 'flex', gap: 14, marginBottom: 22 }}>
          <div style={{ width: 40, height: 40, borderRadius: 10, background: 'var(--hf-danger-soft)', display: 'flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
            <AlertTriangle size={20} style={{ color: 'var(--hf-danger-text)' }} />
          </div>
          <div>
            <h3 style={{ margin: '0 0 6px', fontSize: 16, fontWeight: 700, color: 'var(--hf-text)' }}>{title}</h3>
            <p style={{ margin: 0, fontSize: 13.5, color: 'var(--hf-text-muted)', lineHeight: 1.5 }}>{message}</p>
          </div>
        </div>
        {error && <ErrMsg msg={error} />}
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 10, marginTop: error ? 16 : 0 }}>
          <button onClick={onCancel} disabled={loading}
            style={{ padding: '10px 18px', border: '1px solid var(--hf-border)', borderRadius: 9, background: 'var(--hf-surface)', fontSize: 14, cursor: loading ? 'default' : 'pointer', color: 'var(--hf-text-secondary)' }}>
            Cancel
          </button>
          <button onClick={onConfirm} disabled={loading}
            style={{ padding: '10px 22px', background: loading ? 'color-mix(in srgb, var(--hf-danger) 45%, var(--hf-surface))' : 'var(--hf-danger)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 9, fontSize: 14, fontWeight: 600, cursor: loading ? 'not-allowed' : 'pointer' }}>
            {loading ? 'Working...' : confirmLabel}
          </button>
        </div>
      </div>
    </div>
  )
}
function Field({ label, children }: { label: string; children: React.ReactNode }) {
  return <div><label style={{ display: 'block', fontSize: 13, fontWeight: 600, color: 'var(--hf-text-secondary)', marginBottom: 5 }}>{label}</label>{children}</div>
}
function ErrMsg({ msg }: { msg: string }) {
  return <div style={{ marginTop: 12, padding: '8px 12px', background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)', borderRadius: 8, color: 'var(--hf-danger-text)', fontSize: 13 }}>{msg}</div>
}
function Footer({ onCancel, onSubmit, loading, disabled, label }: { onCancel: () => void; onSubmit: () => void; loading: boolean; disabled: boolean; label: string }) {
  return (
    <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 10, marginTop: 22 }}>
      <button onClick={onCancel} style={{ padding: '10px 18px', border: '1px solid var(--hf-border)', borderRadius: 9, background: 'var(--hf-surface)', fontSize: 14, cursor: 'pointer', color: 'var(--hf-text-secondary)' }}>Cancel</button>
      <button onClick={onSubmit} disabled={disabled || loading}
        style={{ padding: '10px 22px', background: disabled || loading ? 'var(--hf-text-faint)' : 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 9, fontSize: 14, fontWeight: 600, cursor: disabled || loading ? 'not-allowed' : 'pointer' }}>
        {loading ? 'Saving...' : label}
      </button>
    </div>
  )
}
const inp: React.CSSProperties = { width: '100%', padding: '10px 12px', border: '1.5px solid var(--hf-border)', borderRadius: 9, fontSize: 14, boxSizing: 'border-box' as const }
