// src/pages/customers/CustomerRecordPage.tsx — one customer on a page of its own, with an address that can be shared.
// Tabs are part of the address (/customers/customers/:id/:tab). The pop-up in the list is still there for quick looks.
import { useQuery } from '@tanstack/react-query'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Customer } from '../../types/crm.types'
import { Customer360Panel } from './Customer360Panel'
import { ConsentPanel } from './ConsentPanel'
import { StageSelector } from './StageSelector'
import { FollowUpPanel } from './FollowUpPanel'
import { ContactsPanel } from './ContactsPanel'
import { CommunicationPanel } from './CommunicationPanel'
import OpportunitiesPanel from './OpportunitiesPanel'
import { CompanyGroupPanel } from './CompanyGroupPanel'
import { LIST_PATH, RECORD_TABS, isCustomerId, recordPath, tabFrom } from './customerRecord.logic'
import './crm.css'

const field = (label: string, value: string | null | undefined) => value ? (
  <div key={label} style={{ minWidth: 160 }}>
    <div style={{ fontSize: 11, color: 'var(--hf-text-faint)', textTransform: 'uppercase', letterSpacing: '.04em' }}>{label}</div>
    <div style={{ fontSize: 14, color: 'var(--hf-text)' }}>{value}</div>
  </div>
) : null

export default function CustomerRecordPage() {
  const { id, tab: rawTab } = useParams<{ id: string; tab?: string }>()
  const navigate = useNavigate()
  const tab = tabFrom(rawTab)
  const valid = isCustomerId(id)

  const { data: c, isLoading, isError } = useQuery<Customer>({
    queryKey: ['customers', 'record', id],
    enabled: valid,
    retry: false,
    queryFn: async () => {
      const res = await apiClient.get(`/api/v1/crm/customers/${id}`)
      return (res.data?.data ?? res.data) as Customer
    },
  })

  const back = <Link to={LIST_PATH} style={{ fontSize: 13, color: 'var(--hf-info-text)' }}>← All customers</Link>

  if (!valid || isError) return (
    <div className="crm-scope" style={{ padding: 16 }}>
      {back}
      <p role="alert" style={{ marginTop: 16, color: 'var(--hf-text-muted)' }}>This customer could not be found, or you do not have access to it.</p>
    </div>
  )
  if (isLoading || !c) return <div className="crm-scope" style={{ padding: 16 }}>{back}<p style={{ marginTop: 16 }}>Loading…</p></div>

  const address = c.address ? [c.address.street, c.address.suburb, c.address.city, c.address.province, c.address.postalCode].filter(Boolean).join(', ') : ''

  return (
    <div className="crm-scope" style={{ padding: 16 }}>
      {back}
      <h1 style={{ fontSize: 22, margin: '12px 0 4px', color: 'var(--hf-text)' }}>{c.name}</h1>
      <div style={{ fontSize: 13, color: 'var(--hf-text-muted)', marginBottom: 12 }}>{c.customerType === 'LEAD' ? 'Lead' : 'Customer'} · {c.status.toLowerCase()}</div>

      <StageSelector customerId={c.id} customerType={c.customerType} />

      <nav aria-label="Customer sections" style={{ display: 'flex', gap: 4, flexWrap: 'wrap', borderBottom: '1px solid var(--hf-border)', margin: '12px 0 16px' }}>
        {RECORD_TABS.map(t => (
          <button key={t.key} type="button" aria-current={t.key === tab ? 'page' : undefined}
            onClick={() => navigate(recordPath(c.id, t.key))}
            style={{
              padding: '8px 4px', marginRight: 16, background: 'none', border: 'none', cursor: 'pointer', fontFamily: 'inherit', fontSize: 13,
              borderBottom: t.key === tab ? '2px solid var(--hf-info)' : '2px solid transparent', fontWeight: t.key === tab ? 700 : 500,
              color: t.key === tab ? 'var(--hf-info-text)' : 'var(--hf-text-muted)',
            }}>{t.label}</button>
        ))}
      </nav>

      {tab === 'overview' && (
        <>
          <div style={{ display: 'flex', flexWrap: 'wrap', gap: 20, marginBottom: 16 }}>
            {field('Email', c.email)}{field('Phone', c.phone)}{field('VAT number', c.taxNumber)}{field('Address', address)}
          </div>
          {c.tags?.length > 0 && <p style={{ fontSize: 13 }}>Tags: {c.tags.join(', ')}</p>}
          {c.notes && <p style={{ whiteSpace: 'pre-wrap', fontSize: 14 }}>{c.notes}</p>}
          <Customer360Panel customerId={c.id} />
          <p style={{ fontSize: 12, color: 'var(--hf-text-faint)', marginTop: 16 }}>
            To edit, tag or delete this customer, <Link to={`${LIST_PATH}?open=${c.id}`}>open them in the list</Link>.
          </p>
        </>
      )}
      {tab === 'contacts' && <ContactsPanel customerId={c.id} />}
      {tab === 'opportunities' && <OpportunitiesPanel customerId={c.id} />}
      {tab === 'group' && <CompanyGroupPanel customerId={c.id} />}
      {tab === 'followups' && <FollowUpPanel customerId={c.id} />}
      {tab === 'communications' && <CommunicationPanel customerId={c.id} />}
      {tab === 'consent' && <ConsentPanel customerId={c.id} />}
    </div>
  )
}
