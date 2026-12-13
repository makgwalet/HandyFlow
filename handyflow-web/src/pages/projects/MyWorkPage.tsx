// src/pages/projects/MyWorkPage.tsx
// Everything waiting on the signed-in person across running projects, most urgent first; approvers also see the time
// entries waiting for them. Opening a row goes to its project.
import { useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { usePermission } from '../../hooks/usePermission'
import { toast } from '../../store/toast.store'
import { Btn, Empty, ErrorLine, Pill, ReasonDialog, SectionTitle, Stat, card, day, fail, list, money, muted, one, today } from './tabs/pmKit'
import { KIND_LABEL, dueText, groupByBucket, waitingText, type Bucket, type WorkItem } from './myWork'

interface MyWork { overdue: number; today: number; soon: number; total: number; items: WorkItem[] }
interface PendingChange { id: string; projectId: string; projectName: string; changeNumber: string; title: string; submittedAt: string | null; scheduleImpact: number; price: number | null; submittedByYou: boolean }
interface PendingTime { id: string; projectId: string; userName: string; entryDate: string; hours: number; description: string | null }

const TONE: Record<Bucket, 'danger' | 'warning' | 'info' | 'neutral'> = { OVERDUE: 'danger', TODAY: 'warning', SOON: 'info', LATER: 'neutral', NO_DATE: 'neutral' }

export function MyWorkPage({ onOpen }: { onOpen: (projectId: string) => void }) {
  const qc = useQueryClient()
  const canApprove = usePermission('PM_APPROVE')
  const [rejecting, setRejecting] = useState<PendingTime | null>(null)

  const work = useQuery<MyWork>({
    queryKey: ['pm-my-work'],
    queryFn: async () => one<MyWork>(await apiClient.get('/api/v1/projects/my-work')),
    staleTime: 30_000,
  })
  const pending = useQuery<PendingTime[]>({
    queryKey: ['pm-time-approvals'], enabled: canApprove,
    queryFn: async () => list<PendingTime>(await apiClient.get('/api/v1/projects/time-approvals')),
  })
  const changes = useQuery<PendingChange[]>({
    queryKey: ['pm-change-approvals'], enabled: canApprove,
    queryFn: async () => list<PendingChange>(await apiClient.get('/api/v1/projects/change-order-approvals')),
  })
  const refresh = () => { qc.invalidateQueries({ queryKey: ['pm-time-approvals'] }); qc.invalidateQueries({ queryKey: ['pm-time'] }) }

  const approve = async (t: PendingTime) => {
    try { await apiClient.post(`/api/v1/projects/time-entries/${t.id}/approve`); toast.success('Time approved'); refresh() }
    catch (e) { await fail(e, 'Could not approve') }
  }

  if (work.isLoading) return <Empty>Loading…</Empty>
  if (work.isError || !work.data) return <ErrorLine text="Could not load your work. Try again in a moment." />
  const w = work.data
  const groups = groupByBucket(w.items)
  const t = today()

  return (
    <div style={{ display: 'grid', gap: 16 }}>
      <div style={{ ...card, display: 'grid', gridTemplateColumns: 'repeat(auto-fit,minmax(130px,1fr))', gap: 14 }}>
        <Stat label="Overdue" value={w.overdue} tone={w.overdue > 0 ? 'bad' : undefined} />
        <Stat label="Due today" value={w.today} tone={w.today > 0 ? 'warn' : undefined} />
        <Stat label="Next 7 days" value={w.soon} />
        <Stat label="All open" value={w.total} />
      </div>

      {canApprove && (changes.data?.length ?? 0) > 0 && (
        <div style={card}>
          <SectionTitle>Change orders waiting for your approval ({changes.data!.length})</SectionTitle>
          {changes.data!.map(c => (
            <div key={c.id} style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '8px 0', borderTop: '1px solid var(--hf-border)' }}>
              <div style={{ flex: 1, minWidth: 0 }}>
                <div style={{ fontSize: 13, fontWeight: 600 }}>{c.changeNumber} · {c.title}</div>
                <div style={muted}>{c.projectName} · {waitingText(c.submittedAt)}{c.scheduleImpact ? ` · ${c.scheduleImpact} days on the schedule` : ''}{c.price !== null ? ` · ${money(c.price)}` : ''}
                  {c.submittedByYou ? ' · you submitted this' : ''}</div>
              </div>
              <Btn small kind="primary" onClick={() => onOpen(c.projectId)}>Review in project</Btn>
            </div>
          ))}
        </div>
      )}

      {canApprove && (pending.data?.length ?? 0) > 0 && (
        <div style={card}>
          <SectionTitle>Time waiting for your approval ({pending.data!.length})</SectionTitle>
          {pending.data!.map(p => (
            <div key={p.id} style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '8px 0', borderTop: '1px solid var(--hf-border)' }}>
              <div style={{ flex: 1, minWidth: 0 }}>
                <div style={{ fontSize: 13, fontWeight: 600 }}>{p.userName} · {Number(p.hours)} h · {day(p.entryDate)}</div>
                {p.description && <div style={{ ...muted, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{p.description}</div>}
              </div>
              <Btn small onClick={() => onOpen(p.projectId)}>Open project</Btn>
              <Btn small onClick={() => setRejecting(p)}>Reject</Btn>
              <Btn small kind="primary" onClick={() => approve(p)}>Approve</Btn>
            </div>
          ))}
        </div>
      )}

      {groups.length === 0
        ? <div style={card}><Empty>Nothing is waiting on you. Tasks, snags, RFIs, issues and actions assigned to you show up here.</Empty></div>
        : groups.map(g => (
          <div key={g.bucket} style={card}>
            <SectionTitle>{g.label} ({g.items.length})</SectionTitle>
            {g.items.map(i => (
              <button key={`${i.kind}-${i.id}`} onClick={() => onOpen(i.projectId)}
                style={{ display: 'flex', alignItems: 'center', gap: 10, width: '100%', textAlign: 'left', padding: '9px 0', background: 'none', border: 'none', borderTop: '1px solid var(--hf-border)', cursor: 'pointer', color: 'inherit' }}>
                <Pill tone={TONE[i.bucket]}>{KIND_LABEL[i.kind]}</Pill>
                <div style={{ flex: 1, minWidth: 0 }}>
                  <div style={{ fontSize: 13, fontWeight: 600, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                    {i.ref ? `${i.ref} · ` : ''}{i.title}
                  </div>
                  <div style={muted}>{i.projectName}{i.dueDate ? ` · ${day(i.dueDate)} (${dueText(i.dueDate, t)})` : ''}</div>
                </div>
                <span style={muted}>{i.status.replace(/_/g, ' ').toLowerCase()}</span>
              </button>
            ))}
          </div>
        ))}

      {rejecting && (
        <ReasonDialog title="Reject this time?" confirm="Reject" danger
          intro={`${rejecting.userName}, ${Number(rejecting.hours)} h on ${day(rejecting.entryDate)}. They are told why.`}
          onSubmit={async reason => { await apiClient.post(`/api/v1/projects/time-entries/${rejecting.id}/reject`, { reason }); toast.success('Time rejected'); refresh() }}
          onClose={() => setRejecting(null)} />
      )}
    </div>
  )
}
