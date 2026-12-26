// src/pages/settings/TeamInvitations.tsx — invitations that were sent, and sending or cancelling them again.
import { useState } from 'react'
import { useMutation } from '@tanstack/react-query'
import { Mail } from 'lucide-react'
import { apiClient } from '../../api/client'
import Chip from '../../components/ui/Chip'
import { ConfirmDialog } from '../../components/ui/ConfirmDialog'
import { DataGrid, type Column } from '../../components/ui/DataGrid'
import { EmptyState } from '../../components/ui/EmptyState'
import { localPage, useGrid } from '../../components/ui/grid'
import { errorMessage, toast } from '../../store/toast.store'
import { dateText, fullName, STATUS, useInvitations, useRefreshTeam, type Invitation } from './team.shared'

export function TeamInvitations() {
  const invitations = useInvitations(), refresh = useRefreshTeam(), grid = useGrid({ name: 'invites', sort: '-sent' })
  const [cancelling, setCancelling] = useState<Invitation | null>(null)
  const resend = useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/identity/invitations/${id}/resend`),
    onSuccess: r => { refresh(); if (r.data?.emailSent === false) toast.error('A new link was made but the email could not be sent. Try again shortly.'); else toast.success('Invitation sent again with a new link. The old link no longer works.') },
    onError: e => toast.error(errorMessage(e, 'Failed to resend invitation')),
  })
  const cancel = useMutation({ mutationFn: (id: string) => apiClient.delete(`/api/v1/identity/invitations/${id}`), onSuccess: () => { refresh(); setCancelling(null) } })

  const columns: Column<Invitation>[] = [
    { key: 'name', title: 'Name', sort: true, cell: i => <>{fullName(i)}<span className="sub">{i.email}</span></> },
    { key: 'role', title: 'Role', sort: true, cell: i => i.roleName },
    { key: 'sent', title: 'Sent', sort: true, cell: i => dateText(i.createdAt) },
    { key: 'expires', title: 'Expires', sort: true, cell: i => dateText(i.expiresAt) },
    { key: 'status', title: 'Status', sort: true, cell: i => <Chip tone={STATUS[i.status]?.[1]}>{STATUS[i.status]?.[0] ?? i.status}</Chip> },
    { key: 'do', title: 'Actions', quiet: true, cell: i => <>
      {(i.status === 'PENDING' || i.status === 'EXPIRED') && <button type="button" className="hf-btn secondary" aria-label={`Resend to ${fullName(i)}`} disabled={resend.isPending} onClick={() => resend.mutate(i.id)}>Resend</button>}
      {i.status === 'PENDING' && <button type="button" className="hf-btn secondary" aria-label={`Cancel the invitation of ${fullName(i)}`} onClick={() => { cancel.reset(); setCancelling(i) }}>Cancel</button>}
    </> },
  ]
  return (
    <>
      <DataGrid caption="Invitations" grid={grid} columns={columns} rowKey={i => i.id} search="Search invitations"
        query={{ ...invitations, data: invitations.data && localPage(invitations.data, grid, { text: i => `${fullName(i)} ${i.email} ${i.roleName}`, by: { name: fullName, role: i => i.roleName, sent: i => i.createdAt, expires: i => i.expiresAt, status: i => i.status } }) }}
        empty={<EmptyState icon={<Mail size={20} />} title="No invitations yet" text="Invite people under Team. You see here who still has to accept." />} />
      {cancelling && (
        <ConfirmDialog danger title={`Cancel the invitation of ${fullName(cancelling)}?`} yes="Cancel invitation" no="Keep it" busy={cancel.isPending} error={cancel.error} onNo={() => setCancelling(null)} onYes={() => cancel.mutate(cancelling.id)}>
          <p>The link in their email stops working. You can invite them again later.</p>
        </ConfirmDialog>
      )}
    </>
  )
}
