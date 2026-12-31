// src/pages/employee-portal/EmployeePortalPage.tsx — what an employee sees of their own pay and leave, without a HandyFlow staff login. HR invites them from the
// employee list. Where somebody works for two companies on HandyFlow, they choose one at the top.
import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Download } from 'lucide-react'
import { employeePortalApi as api, type Employment } from '../../api/employeePortal.api'
import { portalError } from '../../api/portalClient'
import { toast } from '../../store/toast.store'
import Chip, { type ChipTone } from '../../components/ui/Chip'
import StatTile from '../../components/ui/StatTile'
import { Dialog } from '../../components/ui/Dialog'
import { EmptyState } from '../../components/ui/EmptyState'
import { SelectField, TextAreaField, TextField, TickField } from '../../components/ui/fields'
import { Wrong } from '../auth/parts'
import { PortalFrame } from '../portal/PortalFrame'
import { PortalTable, PortalWait } from '../portal/PortalTable'
import { day, rand, words } from '../portal/format'

type Part = 'pay' | 'leave' | 'tax'
const PARTS: [Part, string][] = [['pay', 'Payslips'], ['leave', 'Leave'], ['tax', 'Tax certificates']]

export function EmployeePortalPage() {
  const [part, setPart] = useState<Part>('pay'), [picked, setPicked] = useState('')
  const q = useQuery({ queryKey: ['employee-portal', 'jobs'], queryFn: api.employments })
  const jobs = q.data ?? [], job = jobs.find(j => j.employeeId === picked) ?? jobs[0]
  return (
    <PortalFrame width={960} tabs={job && PARTS.map(([id, label]) => ({ id, label, on: part === id, onClick: () => setPart(id) }))}
      right={jobs.length > 1 && job && <select aria-label="Company" value={job.employeeId} onChange={e => setPicked(e.target.value)}>{jobs.map(j => <option key={j.employeeId} value={j.employeeId}>{j.company}</option>)}</select>}>
      <PortalWait query={q} what="Your details">{() => !job
        ? <div className="hf-portal-card"><EmptyState title="Nothing to show yet" text="Open the link in your invitation email, or ask your HR office for a new one." /></div>
        : <>
          <div className="hf-portal-head"><h1>{job.fullName}</h1><p>{[job.company, job.jobTitle, job.employeeNumber].filter(Boolean).join(' · ')}</p></div>
          {part === 'pay' && <Payslips key={job.employeeId} job={job} />}
          {part === 'leave' && <Leave key={job.employeeId} job={job} />}
          {part === 'tax' && <Certificates key={job.employeeId} job={job} />}
        </>}</PortalWait>
    </PortalFrame>
  )
}

function Get({ label, load }: { label: string; load: () => Promise<void> }) {
  const go = useMutation({ mutationFn: load, onError: () => toast.error('The file could not be downloaded. Please try again.') })
  return <button type="button" className="hf-btn secondary" aria-label={label} disabled={go.isPending} onClick={() => go.mutate()}><Download size={15} aria-hidden="true" />{go.isPending ? 'One moment…' : 'PDF'}</button>
}

function Payslips({ job }: { job: Employment }) {
  const q = useQuery({ queryKey: ['employee-portal', 'payslips', job.employeeId], queryFn: () => api.payslips(job.employeeId) })
  return <PortalTable query={q} rows={q.data} what="Your payslips" empty="No payslips yet" emptyText="A payslip appears here when its pay run is final." id={p => p.id} head={['Pay run', 'Earned', 'Deducted', 'Paid out', 'Download']} numbers={[1, 2, 3]}
    cells={p => [<strong>{p.payRunNumber}</strong>, rand(p.totalEarnings), rand(p.totalDeductions), <strong>{rand(p.netPay)}</strong>, <Get label={`Payslip ${p.payRunNumber}`} load={() => api.payslipPdf(job.employeeId, p)} />]} />
}

function Certificates({ job }: { job: Employment }) {
  const q = useQuery({ queryKey: ['employee-portal', 'tax', job.employeeId], queryFn: () => api.certificates(job.employeeId) })
  return <PortalTable query={q} rows={q.data} what="Your tax certificates" empty="No tax certificates yet" emptyText="They appear here when your employer releases them after the tax year." id={c => c.id} head={['Certificate', 'Tax year', 'Period', 'Download']}
    cells={c => [<><strong>{c.certificateType}</strong><span className="sub">{c.certificateNumber}</span></>, c.taxYear, `${day(c.periodFrom)} to ${day(c.periodTo)}`, <Get label={`${c.certificateType} ${c.taxYear}`} load={() => api.certificatePdf(job.employeeId, c)} />]} />
}

const TONE: Record<string, ChipTone> = { APPROVED: 'ok', PENDING: 'warn', REJECTED: 'bad', CANCELLED: 'neutral' }
const days = (n: number) => `${Number(n).toLocaleString('en-ZA', { maximumFractionDigits: 2 })} ${Number(n) === 1 ? 'day' : 'days'}`

function Leave({ job }: { job: Employment }) {
  const [asking, setAsking] = useState(false)
  const balances = useQuery({ queryKey: ['employee-portal', 'balances', job.employeeId], queryFn: () => api.balances(job.employeeId) })
  const requests = useQuery({ queryKey: ['employee-portal', 'requests', job.employeeId], queryFn: () => api.requests(job.employeeId) })
  return (
    <>
      <PortalWait query={balances} what="Your leave">{() => <div className="hf-portal-tiles">{(balances.data ?? []).map(b => (
        <StatTile key={b.id ?? b.leaveType} label={words(b.leaveType)} value={days(b.availableDays)} hint={`${days(b.takenDays)} taken${Number(b.pendingDays) ? `, ${days(b.pendingDays)} waiting` : ''}`} />
      ))}</div>}</PortalWait>
      <p style={{ margin: '0 0 16px' }}><button type="button" className="hf-btn primary" onClick={() => setAsking(true)}>Ask for leave</button></p>
      <PortalTable query={requests} rows={requests.data} what="Your requests" empty="You have not asked for leave yet" id={r => r.id} head={['Leave', 'From', 'To', 'Days', 'Status']} numbers={[3]}
        cells={r => [<strong>{words(r.leaveType)}</strong>, day(r.startDate), day(r.endDate), r.daysRequested, <><Chip tone={TONE[r.status] ?? 'info'}>{r.status === 'PENDING' ? 'Waiting for approval' : words(r.status)}</Chip>{r.rejectionReason && <span className="sub">{r.rejectionReason}</span>}</>]} />
      {asking && <AskForLeave job={job} kinds={(balances.data ?? []).map(b => b.leaveType)} onClose={() => setAsking(false)} />}
    </>
  )
}

const USUAL = ['ANNUAL', 'SICK', 'FAMILY_RESPONSIBILITY', 'UNPAID']

function AskForLeave({ job, kinds, onClose }: { job: Employment; kinds: string[]; onClose: () => void }) {
  const queries = useQueryClient()
  const [f, setF] = useState({ leaveType: kinds[0] ?? 'ANNUAL', startDate: '', endDate: '', reason: '', halfDay: false, medicalCertificate: false })
  const [tried, setTried] = useState(false)
  const end = f.halfDay ? f.startDate : f.endDate
  const problems = { startDate: f.startDate ? null : 'Choose the first day.', endDate: !end ? 'Choose the last day.' : end < f.startDate ? 'The last day is before the first.' : null }
  const ask = useMutation({
    mutationFn: () => api.ask(job.employeeId, { ...f, endDate: end, reason: f.reason.trim() || null }),
    onSuccess: () => { toast.success('Your request is sent. You see here when it is approved.'); void queries.invalidateQueries({ queryKey: ['employee-portal'] }); onClose() },
  })
  const send = () => { setTried(true); if (!problems.startDate && !problems.endDate) ask.mutate() }
  return (
    <Dialog title="Ask for leave" onClose={onClose} busy={ask.isPending} actions={<>
      <button type="button" className="hf-btn secondary" disabled={ask.isPending} onClick={onClose}>Cancel</button>
      <button type="button" className="hf-btn primary" disabled={ask.isPending} onClick={send}>{ask.isPending ? 'Sending…' : 'Send request'}</button></>}>
      <div className="hf-form">
        <SelectField label="Kind of leave" value={f.leaveType} onChange={leaveType => setF({ ...f, leaveType })} options={[...new Set([...kinds, ...USUAL])].map(k => ({ value: k, label: words(k) }))} />
        <TextField label="First day" type="date" value={f.startDate} onChange={startDate => setF({ ...f, startDate, endDate: f.endDate || startDate })} problem={tried ? problems.startDate : null} />
        <TickField label="Only half of that day" checked={f.halfDay} onChange={halfDay => setF({ ...f, halfDay })} />
        {!f.halfDay && <TextField label="Last day" type="date" min={f.startDate || undefined} value={f.endDate} onChange={endDate => setF({ ...f, endDate })} problem={tried ? problems.endDate : null} />}
        {f.leaveType === 'SICK' && <TickField label="I have a doctor's note" checked={f.medicalCertificate} onChange={medicalCertificate => setF({ ...f, medicalCertificate })} />}
        <TextAreaField label="Reason (optional)" value={f.reason} onChange={reason => setF({ ...f, reason })} maxLength={500} />
        <Wrong error={ask.isError ? portalError(ask.error) : null} />
      </div>
    </Dialog>
  )
}
