// src/pages/projects/ProjectDetailTab.tsx
// Project detail: overview, schedule, tasks, resources, budget & cost control, change orders, time, risks, documents, transmittals, field, RFI, client portal, lifecycle.
import { lazy, Suspense, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { ChevronLeft, Download } from 'lucide-react'
import { OverviewTab }      from './tabs/OverviewTab'
import { LifecycleActions, LifecycleTab } from './tabs/Lifecycle'
import { EditProjectButton, OverviewExtras } from './ProjectInfo'
import { TabErrorBoundary } from './TabErrorBoundary'
import { TAB_GROUPS, groupOf, tabFor, type TabKey } from './tabGroups'

// Only the Overview opens with the project. The other tabs load when they are opened, so a project opens without pulling the schedule, budget and every register.
const GanttTab = lazy(() => import('./tabs/GanttTab').then(m => ({ default: m.GanttTab })))
const TasksTab = lazy(() => import('./tabs/TasksTab').then(m => ({ default: m.TasksTab })))
const ResourcesTab = lazy(() => import('./tabs/ResourcesTab').then(m => ({ default: m.ResourcesTab })))
const BudgetTab = lazy(() => import('./tabs/BudgetTab').then(m => ({ default: m.BudgetTab })))
const RisksTab = lazy(() => import('./tabs/RisksTab').then(m => ({ default: m.RisksTab })))
const DocumentsTab = lazy(() => import('./tabs/DocumentsTab').then(m => ({ default: m.DocumentsTab })))
const FieldTab = lazy(() => import('./tabs/FieldTab').then(m => ({ default: m.FieldTab })))
const RfiTab = lazy(() => import('./tabs/RfiTab').then(m => ({ default: m.RfiTab })))
const SafetyTab = lazy(() => import('./tabs/SafetyTab').then(m => ({ default: m.SafetyTab })))
const ChangeOrdersTab = lazy(() => import('./tabs/ChangeOrdersTab').then(m => ({ default: m.ChangeOrdersTab })))
const ClaimsTab = lazy(() => import('./tabs/ClaimsTab').then(m => ({ default: m.ClaimsTab })))
const SubcontractsTab = lazy(() => import('./tabs/SubcontractsTab').then(m => ({ default: m.SubcontractsTab })))
const TimeTab = lazy(() => import('./tabs/TimeTab').then(m => ({ default: m.TimeTab })))
const PortalAccessTab = lazy(() => import('./tabs/PortalAccessTab').then(m => ({ default: m.PortalAccessTab })))
const ClientInbox = lazy(() => import('./tabs/ClientInbox').then(m => ({ default: m.ClientInbox })))
const TransmittalsTab = lazy(() => import('./tabs/TransmittalsTab').then(m => ({ default: m.TransmittalsTab })))

export interface Project {
  id: string; projectNumber: string; name: string; description: string | null
  projectType: string; status: string; health: string
  clientName: string | null; siteAddress: string | null
  startDate: string | null; endDate: string | null
  baselineStart: string | null; baselineEnd: string | null
  budgetTotal: number; budgetSpent: number; budgetCommitted: number; budgetVariance: number
  contractValue: number | null; contractRef: string | null; retentionPct: number
  cidbGrade: string | null; nhbrcNumber: string | null
  projectManagerName: string | null; clientPortalToken: string | null; notes: string | null
  portalEnabled?: boolean; portalTokenExpiresAt?: string | null
  contractType?: string | null; projectManagerId?: string | null; sponsorId?: string | null; sponsorName?: string | null
  objectives?: string | null; scopeStatement?: string | null; businessCase?: string | null
  taskCount: number; completedTaskCount: number; openRiskCount: number
  availableActions?: string[]
}


const ACCENT = "var(--hf-primary)"
const ACCENT_TEXT = "var(--hf-primary-text)";
const HEALTH_DOT: Record<string,string> = { GREEN:'var(--hf-success)', AMBER:'var(--hf-warning)', RED:'var(--hf-danger)' }
const STATUS_BADGE: Record<string,{bg:string;color:string}> = {
  PLANNING:{bg:'var(--hf-surface-sunken)',color:'var(--hf-text-tertiary)'}, PROPOSED:{bg:'var(--hf-violet-soft-strong)',color:'var(--hf-violet-text)'},
  APPROVED:{bg:'var(--hf-info-soft)',color:'var(--hf-info-text)'}, CLOSED:{bg:'var(--hf-surface-sunken)',color:'var(--hf-text-muted)'}, ACTIVE:{bg:'var(--hf-info-soft-strong)',color:'var(--hf-info-text)'},
  ON_HOLD:{bg:'var(--hf-warning-soft-strong)',color:'var(--hf-warning-text-deep)'}, COMPLETED:{bg:'var(--hf-success-soft-strong)',color:'var(--hf-success-text-strong)'},
  CANCELLED:{bg:'var(--hf-danger-soft-strong)',color:'var(--hf-danger-text)'},
}


// Download a PDF export from the given endpoint
const downloadPdf = async (url: string, filename: string) => {
  const r = await apiClient.get(url, { responseType: 'blob' })
  const href = URL.createObjectURL(new Blob([r.data], { type: 'application/pdf' }))
  const a = document.createElement('a')
  a.href = href; a.download = filename; a.click()
  URL.revokeObjectURL(href)
}

export function ProjectDetailTab({ projectId, onBack }: { projectId:string; onBack:()=>void }) {
  const [tab, setTab] = useState<TabKey>('overview')

  const { data:project, isLoading } = useQuery<Project>({
    queryKey: ['pm-project', projectId],
    queryFn: async () => { const r = await apiClient.get(`/api/v1/projects/${projectId}`); return r.data?.data ?? r.data },
    staleTime: 30_000, enabled: !!projectId,
  })

  if (isLoading) return <div style={{padding:'40px 0',textAlign:'center',color:'var(--hf-text-faint)',fontSize:13}}>Loading project…</div>
  if (!project)  return <div style={{padding:'40px 0',textAlign:'center',color:'var(--hf-danger-text)', fontSize:13}}>Project not found</div>

  const group = groupOf(tab)
  const st   = STATUS_BADGE[project.status] ?? STATUS_BADGE.PLANNING
  const hDot = HEALTH_DOT[project.health]   ?? 'var(--hf-success)'

  return (
    <div>
      {/* Header */}
      <div style={{marginBottom:20}}>
        <button onClick={onBack}
          style={{display:'flex',alignItems:'center',gap:4,background:'none',border:'none',cursor:'pointer',color:'var(--hf-text-muted)',fontSize:13,marginBottom:12,padding:0}}>
          <ChevronLeft size={15}/> All Projects
        </button>
        <div style={{display:'flex',alignItems:'flex-start',justifyContent:'space-between',gap:16}}>
          <div style={{flex:1}}>
            <div style={{display:'flex',alignItems:'center',gap:8,marginBottom:6}}>
              <span style={{fontSize:11,color:'var(--hf-text-faint)',fontWeight:500}}>{project.projectNumber}</span>
              <span style={{background:st.bg,color:st.color,fontSize:11,fontWeight:700,padding:'2px 9px',borderRadius:20}}>{project.status.replace(/_/g,' ')}</span>
              <span style={{display:'flex',alignItems:'center',gap:4}}>
                <span style={{width:7,height:7,borderRadius:'50%',background:hDot,display:'inline-block'}}/>
                <span style={{fontSize:11,fontWeight:700,color:hDot}}>{project.health}</span>
              </span>
            </div>
            <h2 style={{fontSize:20,fontWeight:800,color:'var(--hf-text)',margin:'0 0 4px'}}>{project.name}</h2>
            <div style={{fontSize:13,color:'var(--hf-text-muted)'}}>
              {project.clientName        && <span>{project.clientName} · </span>}
              {project.projectManagerName && <span>PM: {project.projectManagerName}</span>}
              {project.siteAddress        && <span> · {project.siteAddress}</span>}
            </div>
          </div>
          <div style={{display:'flex',gap:8,flexShrink:0,flexWrap:'wrap',justifyContent:'flex-end'}}>
            <EditProjectButton project={project}/>
            <LifecycleActions projectId={project.id} status={project.status} available={project.availableActions}/>
          </div>
        </div>
      </div>

      {/* Tab bar: groups on top, the tabs of the open group beneath */}
      <div role="tablist" style={{display:'flex',flexWrap:'wrap',gap:2,borderBottom:'1px solid var(--hf-border)',marginBottom:group.tabs.length>1?0:16}}>
        {TAB_GROUPS.map(g=>{
          const on = g.key===group.key
          return (
            <button key={g.key} role="tab" aria-selected={on} onClick={()=>setTab(tabFor(g,tab))}
              style={{
                padding:'8px 14px',background:'none',border:'none',cursor:'pointer',
                fontSize:13,whiteSpace:'nowrap',
                fontWeight:   on ? 600 : 400,
                color:        on ? ACCENT_TEXT : 'var(--hf-text-muted)',
                borderBottom: on ? `2px solid ${ACCENT}` : '2px solid transparent',
                marginBottom:-1,
              }}>
              {g.label}
              {g.key==='site' && project.openRiskCount > 0 && (
                <span style={{marginLeft:5,background:'var(--hf-danger-soft)',color:'var(--hf-danger-text)',fontSize:10,fontWeight:700,padding:'1px 5px',borderRadius:10}}>
                  {project.openRiskCount}
                </span>
              )}
            </button>
          )
        })}
      </div>
      {group.tabs.length>1 && (
        <div role="tablist" style={{display:'flex',flexWrap:'wrap',gap:6,padding:'10px 0 14px'}}>
          {group.tabs.map(t=>{
            const on = t.key===tab
            return (
              <button key={t.key} role="tab" aria-selected={on} onClick={()=>setTab(t.key)}
                style={{padding:'5px 12px',borderRadius:16,fontSize:12,cursor:'pointer',whiteSpace:'nowrap',
                  fontWeight:on?600:500,
                  background:on?'var(--hf-primary-soft, var(--hf-surface-sunken))':'transparent',
                  color:on?ACCENT_TEXT:'var(--hf-text-muted)',
                  border:`1px solid ${on?ACCENT:'var(--hf-border)'}`}}>
                {t.label}
                {t.key==='risks' && project.openRiskCount > 0 && (
                  <span style={{marginLeft:5,background:'var(--hf-danger-soft)',color:'var(--hf-danger-text)',fontSize:10,fontWeight:700,padding:'0 5px',borderRadius:10}}>{project.openRiskCount}</span>
                )}
              </button>
            )
          })}
        </div>
      )}

      {/* Per-tab export buttons */}
      {(tab==='risks' || tab==='field' || tab==='budget') && (
        <div style={{display:'flex',justifyContent:'flex-end',marginBottom:12}}>
          {tab==='risks' && (
            <button onClick={()=>downloadPdf(`/api/v1/projects/${project.id}/export/risk-register`, `risk-register-${project.projectNumber}.pdf`)}
              style={{display:'flex',alignItems:'center',gap:5,padding:'6px 12px',background:'var(--hf-surface-muted)',border:'1px solid var(--hf-border)',borderRadius:8,fontSize:12,cursor:'pointer',color:'var(--hf-text-muted)'}}>
              <Download size={12}/> Export PDF (OHSA)
            </button>
          )}
          {tab==='field' && (
            <button onClick={()=>downloadPdf(`/api/v1/projects/${project.id}/export/snag-list`, `snag-list-${project.projectNumber}.pdf`)}
              style={{display:'flex',alignItems:'center',gap:5,padding:'6px 12px',background:'var(--hf-surface-muted)',border:'1px solid var(--hf-border)',borderRadius:8,fontSize:12,cursor:'pointer',color:'var(--hf-text-muted)'}}>
              <Download size={12}/> Export Snag List PDF
            </button>
          )}
        </div>
      )}

      {/* Tab panels — each isolated in an error boundary */}
      <TabErrorBoundary tab={tab}>
        <Suspense fallback={<div style={{padding:24,fontSize:13,color:'var(--hf-text-tertiary)'}}>Loading…</div>}>
        {tab==='overview'   && <><OverviewTab project={project}/><OverviewExtras project={project}/></>}
        {tab==='gantt'      && <GanttTab      projectId={project.id}/>}
        {tab==='tasks'      && <TasksTab      projectId={project.id}/>}
        {tab==='resources'  && <ResourcesTab  projectId={project.id}/>}
        {tab==='budget'     && <BudgetTab     projectId={project.id} project={project}/>}
        {tab==='risks'      && <RisksTab      projectId={project.id}/>}
        {tab==='documents'  && <DocumentsTab  projectId={project.id}/>}
        {tab==='field'      && <FieldTab      projectId={project.id}/>}
        {tab==='rfi'        && <RfiTab        projectId={project.id}/>}
        {tab==='safety'     && <SafetyTab     projectId={project.id}/>}
        {tab==='changes'    && <ChangeOrdersTab projectId={project.id}/>}
        {tab==='claims'     && <ClaimsTab projectId={project.id}/>}
        {tab==='subcontracts' && <SubcontractsTab projectId={project.id}/>}
        {tab==='time'       && <TimeTab       projectId={project.id} editable={!['CLOSED','CANCELLED','COMPLETED'].includes(project.status)}/>}
        {tab==='transmittals' && <TransmittalsTab projectId={project.id}/>}
        {tab==='portal'     && <><ClientInbox projectId={project.id}/><PortalAccessTab projectId={project.id} clientName={project.clientName} currentToken={project.clientPortalToken}/></>}
        {tab==='lifecycle'  && <LifecycleTab  projectId={project.id} status={project.status}/>}
        </Suspense>
      </TabErrorBoundary>
    </div>
  )
}
