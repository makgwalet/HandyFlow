// src/pages/hr/PortalInviteDialog.tsx — gives an employee a login to see their own payslips and leave. A new invitation replaces one that was not used yet.
import { useState } from 'react'
import { useMutation } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { errorMessage, toast } from '../../store/toast.store'
import { Dialog } from '../../components/ui/Dialog'
import { TextField } from '../../components/ui/fields'
import { emailLooksRight } from '../auth/signupModules'
import { Wrong } from '../auth/parts'

export function PortalInviteDialog({ employee, onClose }: { employee: { id: string; fullName: string; email?: string | null }; onClose: () => void }) {
  const [email, setEmail] = useState(employee.email ?? ''), [tried, setTried] = useState(false)
  const send = useMutation({ mutationFn: () => apiClient.post(`/api/v1/hr/employees/${employee.id}/portal-invite`, { inviteEmail: email.trim() }), onSuccess: () => { toast.success(`Invitation sent to ${email.trim()}`); onClose() } })
  const go = () => { setTried(true); if (emailLooksRight(email)) send.mutate() }
  return (
    <Dialog title={`Invite ${employee.fullName} to the employee portal`} onClose={onClose} busy={send.isPending} actions={<>
      <button type="button" className="hf-btn secondary" disabled={send.isPending} onClick={onClose}>Cancel</button>
      <button type="button" className="hf-btn primary" disabled={send.isPending} onClick={go}>{send.isPending ? 'Sending…' : 'Send invitation'}</button></>}>
      <div className="hf-form">
        <p>They see only their own payslips, leave and tax certificates, and can ask for leave. It does not use up a HandyFlow user.</p>
        <TextField label="Send it to" type="email" value={email} onChange={setEmail} problem={tried && !emailLooksRight(email) ? 'Enter their email address.' : null} hint="Their own address is best: whoever reads this mailbox can set up the login. The link works for 7 days." />
        <Wrong error={send.isError ? errorMessage(send.error) : null} />
      </div>
    </Dialog>
  )
}
