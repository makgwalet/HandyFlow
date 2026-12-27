// src/pages/staff/AdminStaffPage.tsx — HandyFlow's own people. A second one is needed before any price or emergency can be approved.
import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { adminApi } from '../../api/client'
import { Btn, Choice, Head, Row, Tag, Text, Wrong } from '../../components/kit'
import { card, muted, unwrap, useDo } from '../../components/kit.shared'
import { authStore } from '../../store/auth'

interface Person { id: string; email: string; full_name: string; role: string }
const KEY = 'admin-staff-list'
const ROLES: [string, string][] = [['SUPPORT', 'Support: reads company details and opens support sessions. No prices, plans or invoices'], ['FINANCE', 'Finance: invoices, refunds and discounts. No business data'], ['COMMERCIAL', 'Commercial: proposes prices, plans and promotions. Approves none'],
  ['SECURITY', 'Security: audit, sessions, emergencies and breaches. No billing'], ['READ_ONLY', 'Read only'], ['SUPERADMIN', 'Platform owner: everything, but not a high-risk step alone']]

export function AdminStaffPage() {
  const manages = authStore.can('ADMIN_STAFF_MANAGE'), me = authStore.get()?.adminId
  const q = useQuery({ queryKey: [KEY], queryFn: async () => unwrap<Person[]>(await adminApi.get('/admin-staff')) })
  const off = useDo(KEY, (id: string) => adminApi.post(`/admin-staff/${id}/switch-off`))
  const owners = q.data?.filter(p => p.role === 'SUPERADMIN').length ?? 2
  return (
    <div>
      <Head title="Staff">Prices, emergency access and removals need two people. Nobody can agree to their own request, not even the platform owner.</Head>
      {owners < 2 && <div role="status" style={{ ...card, borderColor: '#F6AD55' }}>There is one platform owner. Until there is a second one, no price can be approved.</div>}
      {manages && <Add />}
      {q.isError && <div style={card}><Wrong error={q.error} /></div>}
      {q.data?.map(p => (
        <div key={p.id} style={card}><strong>{p.full_name}</strong><Tag>{ROLES.find(r => r[0] === p.role)?.[1].split(':')[0] ?? p.role}</Tag><div style={muted}>{p.email}</div>
          {manages && p.id !== me && <Row><Btn tone="danger" disabled={off.isPending} onClick={() => { if (confirm(`Switch off ${p.full_name}? Their open support sessions end at once.`)) off.mutate(p.id) }}>Switch off</Btn></Row>}</div>))}
      <Wrong error={off.error} />
    </div>
  )
}

function Add() {
  const empty = { email: '', fullName: '', role: 'SUPPORT', firstPassword: '' }, [v, setV] = useState(empty), [open, setOpen] = useState(false)
  const set = (k: keyof typeof v) => (x: string) => setV(o => ({ ...o, [k]: x }))
  const go = useDo(KEY, () => adminApi.post('/admin-staff', v), () => { setV(empty); setOpen(false) })
  if (!open) return <div style={{ marginBottom: 14 }}><Btn onClick={() => setOpen(true)}>Add a person</Btn></div>
  return (
    <form style={card} onSubmit={e => { e.preventDefault(); go.mutate() }}>
      <Text label="Name" value={v.fullName} onChange={set('fullName')} required />
      <Text label="Email" type="email" value={v.email} onChange={set('email')} required />
      <Choice label="Role" value={v.role} onChange={set('role')} options={ROLES} />
      <Text label="First password" type="password" autoComplete="new-password" hint="Give it to them by phone. They choose their own, and set up two-factor, before anything else works." value={v.firstPassword} onChange={set('firstPassword')} required />
      <Row><Btn type="submit" disabled={go.isPending}>Add</Btn><Btn tone="quiet" onClick={() => setOpen(false)}>Cancel</Btn></Row><Wrong error={go.error} />
    </form>
  )
}
