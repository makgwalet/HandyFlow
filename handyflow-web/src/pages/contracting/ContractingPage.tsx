// src/pages/contracting/ContractingPage.tsx
import { useEffect } from 'react'
import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { unwrapOne, fmtR } from './contractingApi'
import { bannerCounts, type DashboardTotals } from './bannerCounts'
import ContractsDashboard from './ContractsDashboard'
import ContractsTab       from './ContractsTab'
import TemplatesTab       from './TemplatesTab'
import ApprovalsTab       from './ApprovalsTab'
import AuthorityTab       from './AuthorityTab'
import ClausesTab         from './ClausesTab'
import RiskRulesTab       from './RiskRulesTab'
import ObligationsTab     from './ObligationsTab'
import RenewalsTab        from './RenewalsTab'
import ReportsTab         from './ReportsTab'
import { UsageTab } from './UsageTab'
import { useOffFeatures } from './contractFeatures'
import { useContractFeatureNavStore } from '../../store/contractFeatures.store'
import { SectionedModulePage } from '../../components/shell/SectionedModulePage'
import { CONTRACTING_SECTIONS } from '../../navigation/moduleSections'

export default function ContractingPage() {
  // Tell the menu and the section router which optional features are off.
  const off = useOffFeatures(true)
  const setOff = useContractFeatureNavStore(s => s.setOff)
  const offKey = off.join(',')
  useEffect(() => { setOff(offKey ? offKey.split(',') : []) }, [offKey, setOff])
  // The dashboard endpoint counts every contract; the old list call stopped at the first 200.
  const { data: dash } = useQuery<DashboardTotals>({
    queryKey: ['contracts', 'dashboard'],
    queryFn: async () => unwrapOne<DashboardTotals>(await apiClient.get('/api/v1/contracts/dashboard')),
  })
  const counts = bannerCounts(dash)
  const { signed, pending, drafts, activeValue, total } = counts

  const KPI_STATS = [
    { label: 'Active (signed)',     value: signed,  color: 'var(--hf-success-text-strong)', bg: 'var(--hf-success-soft-strong)' },
    { label: 'Pending signature',   value: pending, color: 'var(--hf-info-text)', bg: 'var(--hf-info-soft)' },
    { label: 'Drafts',              value: drafts,  color: 'var(--hf-warning-text)', bg: 'var(--hf-warning-soft)' },
    { label: 'Active value',        value: fmtR(activeValue), color: 'var(--hf-primary-text)', bg: 'var(--hf-indigo-soft)' },
  ]

  // KPI strip — only shown when there is data
  const banner = total > 0 ? (
    <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, 1fr)', gap: 10, marginBottom: 20 }}>
      {KPI_STATS.map(k => (
        <div key={k.label} style={{ background: k.bg, borderRadius: 12, padding: '13px 18px' }}>
          <div style={{ fontSize: typeof k.value === 'number' ? 24 : 18, fontWeight: 800, color: k.color }}>{k.value}</div>
          <div style={{ fontSize: 11, color: k.color, marginTop: 2, opacity: 0.8 }}>{k.label}</div>
        </div>
      ))}
    </div>
  ) : null

  // Sections are routes (/contracts/:section); /contracts opens on the list.
  return (
    <SectionedModulePage config={CONTRACTING_SECTIONS} banner={banner}
      subtitle="Contract lifecycle · OTP signing · Template library · Audit trail"
      render={(id, goTo) => {
        switch (id) {
          case 'dashboard': return <ContractsDashboard onNavigate={goTo} />
          case 'contracts': return <ContractsTab />
          case 'templates': return <TemplatesTab />
          case 'approvals': return <ApprovalsTab />
          case 'authority': return <AuthorityTab />
          case 'clauses':     return <ClausesTab />
          case 'risk-rules':  return <RiskRulesTab />
          case 'obligations': return <ObligationsTab />
          case 'renewals':    return <RenewalsTab />
          case 'reports':     return <ReportsTab />
          case 'usage':       return <UsageTab />
          default:          return null
        }
      }} />
  )
}
