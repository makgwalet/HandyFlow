// src/pages/desk/DeskPage.tsx
import { useState, useEffect } from 'react'
import { useParams, useNavigate } from 'react-router-dom'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { Plus, X, MessageSquare, AlertTriangle, CheckCircle, Clock, Search, ChevronRight, User, Tag, Shield, Link2, Send, Lock, Inbox, BarChart2, RefreshCw, UserCheck, Download } from 'lucide-react'
import { usePermission } from '../../hooks/usePermission'
import { SectionedModulePage } from '../../components/shell/SectionedModulePage'
import { DESK_SECTIONS } from '../../navigation/moduleSections'
import { DeskSettingsPanel } from './DeskSettingsPanel'
import { DeskCataloguePanel } from './DeskCataloguePanel'
import { DeskApprovalsPanel } from './DeskApprovalsPanel'
import { ApprovalDecision } from './ApprovalDecision'
import { TicketFiles } from './TicketFiles'
import { TicketAccess } from './TicketAccess'
import { UsageBanner } from './DeskUsagePanel'
import { DeskTeamsPanel } from './DeskTeamsPanel'
import { UserPicker } from './UserPicker'
import { DeskCategoriesPanel } from './DeskCategoriesPanel'
import { DeskRecordsPanel, TicketRecords } from './DeskRecordsPanel'
import { DeskReportsPanel } from './DeskReportsPanel'
import { DeskAutomationPanel } from './DeskAutomationPanel'
import { KnowledgeBasePanel } from './KnowledgeBasePanel'
import { KbSuggestions } from './KbSuggestions'
import { matrixPriority, validateClassification, typeLabel, levelLabel, complianceLabel, csatLabel, eventLabel, approvalLabel, reopenedLabel, restrictionLabel, ticketIdFromParam, validateRestriction, RESTRICTION_LABELS, LEVELS, TYPE_LABELS, type MatrixCell, type SlaEvent } from './desk.logic'

// ── Types ──────────────────────────────────────────────────────────────────
interface Ticket {
  id: string; ticketNumber: string; channel: string
  requesterName: string | null; requesterEmail: string | null
  requesterPhone: string | null; customerId: string | null
  subject: string; description: string
  categoryId: string | null; categoryName: string | null
  priority: string; status: string
  assignedTo: string | null; assignedToName: string | null
  slaBreached: boolean; dueAt: string | null
  firstResponseAt: string | null; resolvedAt: string | null
  closedAt: string | null; publicToken: string | null
  notes: string | null; comments: Comment[]
  createdAt: string; updatedAt: string
  ticketType?: string | null; impact?: string | null; urgency?: string | null
  priorityOverridden?: boolean; priorityOverrideReason?: string | null
  firstResponseDueAt?: string | null; firstResponseBreached?: boolean; slaBusinessHours?: boolean
  catalogueItemId?: string | null; approvalStatus?: string | null; approvalComment?: string | null
  parentTicketId?: string | null; parentTicketNumber?: string | null; reopenCount?: number
  teamId?: string | null; teamName?: string | null; restricted?: boolean; restrictionCategory?: string | null
}
interface Comment {
  id: string; authorName: string; authorType: string
  internal: boolean; body: string; createdAt: string
}
interface Category { id: string; name: string; color: string | null }
interface Summary {
  openCount: number; inProgressCount: number; waitingCount: number
  resolvedCount: number; urgentOpen: number; slaBreachedCount: number
  helpdeskCount: number; internalCount: number
  slaCompliancePercent?: number | null; resolvedLast30Days?: number
}

// ── Constants ──────────────────────────────────────────────────────────────
const PRIORITY: Record<string, { color: string; bg: string; border: string; dot: string }> = {
  URGENT: { color: 'var(--hf-danger-text)', bg: 'var(--hf-danger-soft)', border: 'var(--hf-danger-border)', dot: 'var(--hf-danger)' },
  HIGH:   { color: 'var(--hf-warning-text)', bg: 'var(--hf-warning-soft)', border: 'var(--hf-warning-border)', dot: 'var(--hf-warning)' },
  NORMAL: { color: 'var(--hf-info-text)', bg: 'var(--hf-info-soft)', border: 'var(--hf-info-border)', dot: 'var(--hf-info-dot)' },
  LOW:    { color: 'var(--hf-text-muted)', bg: 'var(--hf-surface-muted)', border: 'var(--hf-border)', dot: 'var(--hf-border-strong)' },
}
const STATUS: Record<string, { color: string; bg: string; border: string; dot: string; label: string; action: string }> = {
  OPEN:                   { color: 'var(--hf-danger-text)', bg: 'var(--hf-danger-soft)', border: 'var(--hf-danger-border)', dot: 'var(--hf-danger)', label: 'Open',             action: 'REOPEN' },
  IN_PROGRESS:            { color: 'var(--hf-warning-text)', bg: 'var(--hf-warning-soft)', border: 'var(--hf-warning-border)', dot: 'var(--hf-warning)', label: 'In Progress',      action: 'START' },
  WAITING_ON_CUSTOMER:    { color: 'var(--hf-violet-text)', bg: 'var(--hf-violet-soft)', border: 'var(--hf-violet-border)', dot: 'var(--hf-violet-dot)', label: 'Waiting – Client',  action: 'WAIT_CUSTOMER' },
  WAITING_ON_THIRD_PARTY: { color: 'var(--hf-sky-text-strong)', bg: 'var(--hf-sky-soft-strong)', border: 'var(--hf-sky-border)', dot: 'var(--hf-sky-dot)', label: 'Waiting – 3rd Party',action: 'WAIT_THIRD_PARTY' },
  RESOLVED:               { color: 'var(--hf-success-text-strong)', bg: 'var(--hf-success-soft-strong)', border: 'var(--hf-success-border)', dot: 'var(--hf-success)', label: 'Resolved',         action: 'RESOLVE' },
  CLOSED:                 { color: 'var(--hf-text-faint)', bg: 'var(--hf-surface-muted)', border: 'var(--hf-border)', dot: 'var(--hf-border-strong)', label: 'Closed',           action: 'CLOSE' },
}
const STATUS_ACTIONS: { action: string; label: string; from: string[] }[] = [
  { action: 'START',            label: 'Start working',    from: ['OPEN','WAITING_ON_CUSTOMER','WAITING_ON_THIRD_PARTY'] },
  { action: 'WAIT_CUSTOMER',    label: 'Waiting on client',from: ['OPEN','IN_PROGRESS'] },
  { action: 'WAIT_THIRD_PARTY', label: 'Waiting on 3rd party',from: ['OPEN','IN_PROGRESS'] },
  { action: 'RESOLVE',          label: 'Mark resolved',    from: ['OPEN','IN_PROGRESS','WAITING_ON_CUSTOMER','WAITING_ON_THIRD_PARTY'] },
  { action: 'CLOSE',            label: 'Close ticket',     from: ['RESOLVED'] },
  { action: 'REOPEN',           label: 'Re-open',          from: ['RESOLVED','CLOSED'] },
]

// ── Helpers ────────────────────────────────────────────────────────────────
const inp: React.CSSProperties = { width: '100%', padding: '9px 12px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 14, boxSizing: 'border-box' as const, background: 'var(--hf-surface)', outline: 'none' }
const lbl: React.CSSProperties = { display: 'block', fontSize: 11, fontWeight: 700, color: 'var(--hf-text-muted)', textTransform: 'uppercase', letterSpacing: '0.06em', marginBottom: 6 }
const btnP: React.CSSProperties = { display: 'inline-flex', alignItems: 'center', gap: 6, background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 8, padding: '9px 16px', fontSize: 13, fontWeight: 600, cursor: 'pointer' }
const btnS: React.CSSProperties = { display: 'inline-flex', alignItems: 'center', gap: 6, padding: '9px 14px', border: '1.5px solid var(--hf-border)', borderRadius: 8, background: 'var(--hf-surface)', fontSize: 13, cursor: 'pointer', color: 'var(--hf-text-secondary)', fontWeight: 500 }

const fmtDate = (d: any) => d ? new Date(d).toLocaleDateString('en-ZA', { day: 'numeric', month: 'short', year: 'numeric' }) : '—'
const fmtDT   = (d: any) => d ? new Date(d).toLocaleString('en-ZA', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' }) : '—'
const slaColor = (ticket: Ticket) => {
  if (ticket.slaBreached) return 'var(--hf-danger-text)'
  if (!ticket.dueAt) return 'var(--hf-text-muted)'
  const hrs = (new Date(ticket.dueAt).getTime() - Date.now()) / 3_600_000
  return hrs < 4 ? 'var(--hf-warning-text)' : 'var(--hf-text-muted)'
}
const slaLabel = (ticket: Ticket) => {
  if (ticket.slaBreached) return 'SLA breached'
  if (!ticket.dueAt) return '—'
  const hrs = Math.round((new Date(ticket.dueAt).getTime() - Date.now()) / 3_600_000)
  if (hrs < 0) return `${Math.abs(hrs)}h overdue`
  if (hrs < 24) return `${hrs}h left`
  return `${Math.round(hrs / 24)}d left`
}

// ── Ticket Detail Slide-over ───────────────────────────────────────────────
function TicketDetail({ ticket: initial, onClose, onUpdated }: {
  ticket: Ticket; onClose: () => void; onUpdated: (t: Ticket) => void
}) {
  const qc = useQueryClient()
  const [ticket, setTicket] = useState<Ticket>(initial)
  const [tab, setTab]       = useState<'thread'|'details'|'files'|'notes'|'access'>('thread')
  const { data: csat } = useQuery<{ rating: number | null; comment: string | null } | null>({
    queryKey: ['desk-ticket-csat', initial.id],
    enabled: ['RESOLVED', 'CLOSED'].includes(initial.status),
    queryFn: async () => { const r = await apiClient.get(`/api/v1/desk/tickets/${initial.id}/csat`); return r.data?.data ?? r.data ?? null },
  })
  const [commentText, setCommentText] = useState('')
  const [isInternal, setIsInternal]   = useState(false)
  const [showCopyToast, setShowCopyToast] = useState(false)
  const [error, setError] = useState('')

  const invalidate = () => {
    qc.invalidateQueries({ queryKey: ['desk-tickets'] })
    qc.invalidateQueries({ queryKey: ['desk-summary'] })
  }

  const { data: slaEvents } = useQuery<SlaEvent[]>({
    queryKey: ['desk-sla-events', ticket.id],
    queryFn: async () => { const r = await apiClient.get(`/api/v1/desk/tickets/${ticket.id}/sla-events`); return r.data?.data ?? r.data },
  })
  // Load full ticket with comments on mount
  const { data: full } = useQuery<Ticket>({
    queryKey: ['desk-ticket', ticket.id],
    queryFn: async () => {
      const r = await apiClient.get(`/api/v1/desk/tickets/${ticket.id}`)
      const t = r.data?.data ?? r.data
      setTicket(t)
      return t
    },
  })

  const doAction = useMutation({
    mutationFn: (action: string) => apiClient.post(`/api/v1/desk/tickets/${ticket.id}/action/${action}`),
    onSuccess: (r: any) => {
      const t = r.data?.data ?? r.data; setTicket(t); onUpdated(t); invalidate()
    },
    onError: (e: any) => setError(e.response?.data?.message || 'Action failed'),
  })

  const addComment = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/desk/tickets/${ticket.id}/comments`, {
      body: commentText, internal: isInternal,
    }),
    onSuccess: (r: any) => {
      const t = r.data?.data ?? r.data; setTicket(t); onUpdated(t)
      setCommentText(''); invalidate()
    },
    onError: (e: any) => setError(e.response?.data?.message || 'Failed to add comment'),
  })

  const sc  = STATUS[ticket.status] ?? STATUS.OPEN
  const pc  = PRIORITY[ticket.priority] ?? PRIORITY.NORMAL
  const mayManageDesk = usePermission('DESK_MANAGE')
  const awaitingApproval = ticket.approvalStatus === 'PENDING'
  const availableActions = STATUS_ACTIONS.filter(a => a.from.includes(ticket.status) && !(awaitingApproval && (a.action === 'START' || a.action === 'RESOLVE')))
  const comments = (full?.comments ?? ticket.comments ?? [])

  const copyPublicLink = () => {
    if (ticket.publicToken) {
      navigator.clipboard.writeText(`${window.location.origin}/support/${ticket.publicToken}`)
      setShowCopyToast(true)
      setTimeout(() => setShowCopyToast(false), 3000)
    }
  }

  const exportThread = () => {
    const lines = comments.map(c =>
      `[${fmtDT(c.createdAt)}] ${c.authorName} (${c.authorType}${c.internal ? ', internal' : ''}):\n${c.body}`
    ).join('\n\n---\n\n')
    const text = `Ticket: ${ticket.ticketNumber}\nSubject: ${ticket.subject}\nStatus: ${ticket.status}\nRequester: ${ticket.requesterName}\n\n${lines}`
    const a = document.createElement('a')
    a.href = 'data:text/plain;charset=utf-8,' + encodeURIComponent(text)
    a.download = `${ticket.ticketNumber}.txt`; a.click()
  }

  return (
    <div style={{ position: 'fixed', inset: 0, background: 'rgba(15,23,42,0.55)', display: 'flex', alignItems: 'stretch', justifyContent: 'flex-end', zIndex: 1000 }}>
      <div style={{ background: 'var(--hf-surface)', width: 640, height: '100%', overflowY: 'auto', boxShadow: '-8px 0 40px rgba(0,0,0,0.18)', display: 'flex', flexDirection: 'column' }}>

        {/* Header */}
        <div style={{ padding: '20px 24px 16px', borderBottom: '1px solid var(--hf-border-subtle)', flexShrink: 0 }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', marginBottom: 12 }}>
            <div style={{ flex: 1, marginRight: 12 }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 6, flexWrap: 'wrap' }}>
                <span style={{ fontSize: 12, color: 'var(--hf-text-faint)', fontWeight: 600 }}>#{ticket.ticketNumber}</span>
                {ticket.restricted && <span title={restrictionLabel(ticket.restrictionCategory)} style={{ display: 'inline-flex', alignItems: 'center', gap: 3, fontSize: 11, fontWeight: 700, color: 'var(--hf-danger-text)' }}><Lock size={11} />Confidential</span>}
                <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4, background: sc.bg, color: sc.color, border: `1px solid ${sc.border}`, padding: '2px 8px', borderRadius: 20, fontSize: 11, fontWeight: 700 }}>
                  <span style={{ width: 5, height: 5, borderRadius: '50%', background: sc.dot }} />{sc.label}
                </span>
                <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4, background: pc.bg, color: pc.color, border: `1px solid ${pc.border}`, padding: '2px 8px', borderRadius: 20, fontSize: 11, fontWeight: 700 }}>
                  {ticket.priority}
                </span>
                {ticket.slaBreached && (
                  <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4, background: 'var(--hf-danger-soft)', color: 'var(--hf-danger-text)', padding: '2px 8px', borderRadius: 20, fontSize: 11, fontWeight: 700 }}>
                    <AlertTriangle size={10} /> SLA
                  </span>
                )}
                {ticket.channel === 'INTERNAL' && (
                  <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4, background: 'var(--hf-violet-soft)', color: 'var(--hf-violet-text)', padding: '2px 8px', borderRadius: 20, fontSize: 11, fontWeight: 700 }}>
                    <Shield size={10} /> Internal
                  </span>
                )}
              </div>
              <h2 style={{ margin: 0, fontSize: 17, fontWeight: 800, color: 'var(--hf-text)', lineHeight: 1.3 }}>{ticket.subject}</h2>
            </div>
            <div style={{ display: 'flex', gap: 6, flexShrink: 0 }}>
              {ticket.publicToken && (
                <button onClick={copyPublicLink} title="Copy public tracking link"
                  style={{ ...btnS, padding: '6px 10px', fontSize: 12, position: 'relative' as const }}>
                  <Link2 size={13} />
                  {showCopyToast && <span style={{ position: 'absolute' as const, bottom: '110%', left: '50%', transform: 'translateX(-50%)', background: 'var(--hf-inverse-surface)', color: 'var(--hf-text-on-solid)', padding: '4px 8px', borderRadius: 6, fontSize: 11, whiteSpace: 'nowrap' as const }}>Copied!</span>}
                </button>
              )}
              <button onClick={exportThread} style={{ ...btnS, padding: '6px 10px' }}><Download size={13} /></button>
              <button onClick={onClose} style={{ background: 'var(--hf-surface-sunken)', border: 'none', borderRadius: '50%', width: 30, height: 30, display: 'flex', alignItems: 'center', justifyContent: 'center', cursor: 'pointer', color: 'var(--hf-text-muted)', flexShrink: 0 }}>
                <X size={14} />
              </button>
            </div>
          </div>

          {/* Requester + assignee strip */}
          <div style={{ display: 'flex', gap: 20, fontSize: 12, color: 'var(--hf-text-muted)', flexWrap: 'wrap' }}>
            <span style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
              <User size={12} />{ticket.requesterName ?? ticket.requesterEmail ?? 'Unknown'}
              {ticket.requesterEmail && <span style={{ color: 'var(--hf-text-faint)' }}>({ticket.requesterEmail})</span>}
            </span>
            {ticket.assignedToName && (
              <span style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
                <UserCheck size={12} />{ticket.assignedToName}
              </span>
            )}
            {ticket.dueAt && (
              <span style={{ display: 'flex', alignItems: 'center', gap: 5, color: slaColor(ticket), fontWeight: 600 }}>
                <Clock size={12} />{slaLabel(ticket)}
              </span>
            )}
            {ticket.categoryName && (
              <span style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
                <Tag size={12} />{ticket.categoryName}
              </span>
            )}
          </div>

          {/* Action buttons */}
          {availableActions.length > 0 && (
            <div style={{ display: 'flex', gap: 6, marginTop: 12, flexWrap: 'wrap' }}>
              {availableActions.map(a => {
                const targetStatus = Object.entries(STATUS).find(([, v]) => v.action === a.action)
                const cfg = targetStatus ? STATUS[targetStatus[0]] : null
                return (
                  <button key={a.action} onClick={() => doAction.mutate(a.action)} disabled={doAction.isPending}
                    style={{ display: 'flex', alignItems: 'center', gap: 5, padding: '6px 12px', background: cfg?.bg ?? 'var(--hf-surface-muted)', color: cfg?.color ?? 'var(--hf-text-muted)', border: `1px solid ${cfg?.border ?? 'var(--hf-border)'}`, borderRadius: 7, fontSize: 12, fontWeight: 700, cursor: 'pointer' }}>
                    <ChevronRight size={11} />{a.label}
                  </button>
                )
              })}
            </div>
          )}

          {/* Tabs */}
          <div style={{ display: 'flex', gap: 0, marginTop: 14 }}>
            {(['thread','details','files','access','notes'] as const).map(t => (
              <button key={t} onClick={() => setTab(t)}
                style={{ padding: '8px 16px', fontSize: 12, fontWeight: 600, cursor: 'pointer', border: 'none', background: 'none', color: tab === t ? 'var(--hf-primary-text)' : 'var(--hf-text-faint)', borderBottom: `2px solid ${tab === t ? 'var(--hf-primary)' : 'transparent'}`, marginBottom: -1, textTransform: 'capitalize' }}>
                {t === 'thread' ? `Thread (${comments.filter(c => !c.internal).length})` : t === 'notes' ? `Notes (${comments.filter(c => c.internal).length})` : t === 'files' ? 'Files' : t === 'access' ? (ticket.restricted ? 'Access (confidential)' : 'Access') : 'Details'}
              </button>
            ))}
          </div>
        </div>

        {/* Body */}
        <div style={{ flex: 1, overflowY: 'auto', padding: '20px 24px' }}>
          {error && <div style={{ marginBottom: 12, padding: '10px 14px', background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)', borderRadius: 8, fontSize: 13, color: 'var(--hf-danger-text)' }}>{error}</div>}

          {tab === 'thread' && (
            <div>
              {/* Original message */}
              <div style={{ marginBottom: 16, padding: '14px 16px', background: 'var(--hf-sky-soft)', borderRadius: 10, border: '1px solid var(--hf-sky-border)' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 8 }}>
                  <div style={{ width: 28, height: 28, borderRadius: '50%', background: 'var(--hf-primary)', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
                    <span style={{ fontSize: 11, color: 'var(--hf-text-on-solid)', fontWeight: 700 }}>{(ticket.requesterName ?? 'C').charAt(0).toUpperCase()}</span>
                  </div>
                  <div>
                    <span style={{ fontSize: 13, fontWeight: 700, color: 'var(--hf-text)' }}>{ticket.requesterName ?? 'Customer'}</span>
                    <span style={{ fontSize: 11, color: 'var(--hf-text-faint)', marginLeft: 8 }}>{fmtDT(ticket.createdAt)}</span>
                  </div>
                </div>
                <div style={{ fontSize: 14, color: 'var(--hf-text-secondary)', lineHeight: 1.7, whiteSpace: 'pre-wrap' as const }}>{ticket.description}</div>
              </div>

              {/* Comment thread — non-internal only */}
              {comments.filter(c => !c.internal && c.authorType !== 'SYSTEM').map(c => (
                <div key={c.id} style={{ marginBottom: 12, display: 'flex', gap: 10 }}>
                  <div style={{ width: 28, height: 28, borderRadius: '50%', background: c.authorType === 'CUSTOMER' ? 'var(--hf-accent)' : 'var(--hf-primary)', display: 'flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                    <span style={{ fontSize: 11, color: 'var(--hf-text-on-solid)', fontWeight: 700 }}>{c.authorName.charAt(0).toUpperCase()}</span>
                  </div>
                  <div style={{ flex: 1, background: c.authorType === 'CUSTOMER' ? 'var(--hf-accent-soft)' : 'var(--hf-surface-muted)', borderRadius: 10, padding: '10px 14px', border: '1px solid var(--hf-border)' }}>
                    <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 5 }}>
                      <span style={{ fontSize: 13, fontWeight: 700, color: 'var(--hf-text)' }}>{c.authorName}</span>
                      <span style={{ fontSize: 11, color: 'var(--hf-text-faint)' }}>{c.authorType === 'CUSTOMER' ? 'Customer' : 'Support'} · {fmtDT(c.createdAt)}</span>
                    </div>
                    <div style={{ fontSize: 13, color: 'var(--hf-text-secondary)', lineHeight: 1.6, whiteSpace: 'pre-wrap' as const }}>{c.body}</div>
                  </div>
                </div>
              ))}

              {/* System events */}
              {comments.filter(c => c.authorType === 'SYSTEM').map(c => (
                <div key={c.id} style={{ marginBottom: 8, display: 'flex', alignItems: 'center', gap: 8 }}>
                  <div style={{ height: 1, flex: 1, background: 'var(--hf-surface-sunken)' }} />
                  <span style={{ fontSize: 11, color: 'var(--hf-text-faint)', whiteSpace: 'nowrap' as const }}>{c.body} · {fmtDT(c.createdAt)}</span>
                  <div style={{ height: 1, flex: 1, background: 'var(--hf-surface-sunken)' }} />
                </div>
              ))}

              {!['CLOSED'].includes(ticket.status) && (
                <KbSuggestions ticketId={ticket.id} onInsert={t => setCommentText(c => (c.trim() ? `${c.trimEnd()}\n\n${t}` : t))} />
              )}

              {/* Reply box */}
              {!['CLOSED'].includes(ticket.status) && (
                <div style={{ marginTop: 16, border: '1.5px solid var(--hf-border)', borderRadius: 10, overflow: 'hidden' }}>
                  <textarea
                    value={commentText} onChange={e => setCommentText(e.target.value)}
                    rows={4} placeholder="Reply to requester..."
                    style={{ width: '100%', padding: '12px 14px', border: 'none', fontSize: 14, resize: 'none' as const, fontFamily: 'inherit', outline: 'none', boxSizing: 'border-box' as const }}
                  />
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '8px 12px', background: 'var(--hf-surface-muted)', borderTop: '1px solid var(--hf-border)' }}>
                    <span style={{ fontSize: 12, color: 'var(--hf-text-faint)' }}>Sends email notification to requester</span>
                    <button onClick={() => addComment.mutate()} disabled={!commentText.trim() || addComment.isPending}
                      style={{ ...btnP, padding: '7px 14px', fontSize: 13, opacity: !commentText.trim() ? 0.5 : 1 }}>
                      {addComment.isPending ? 'Sending...' : <><Send size={12} /> Send reply</>}
                    </button>
                  </div>
                </div>
              )}
            </div>
          )}

          {tab === 'notes' && (
            <div>
              <div style={{ marginBottom: 14, padding: '10px 14px', background: 'var(--hf-warning-soft)', border: '1px solid var(--hf-warning-border)', borderRadius: 9, fontSize: 12, color: 'var(--hf-warning-text-deep)', display: 'flex', alignItems: 'center', gap: 7 }}>
                <Lock size={12} /> Internal notes are only visible to your team — never shown to the customer.
              </div>

              {comments.filter(c => c.internal).map(c => (
                <div key={c.id} style={{ marginBottom: 12, padding: '12px 14px', background: 'var(--hf-warning-soft)', borderRadius: 10, border: '1px solid var(--hf-warning-border)' }}>
                  <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 5 }}>
                    <span style={{ fontSize: 13, fontWeight: 700, color: 'var(--hf-text)' }}>{c.authorName}</span>
                    <span style={{ fontSize: 11, color: 'var(--hf-text-faint)' }}>{fmtDT(c.createdAt)}</span>
                  </div>
                  <div style={{ fontSize: 13, color: 'var(--hf-text-secondary)', lineHeight: 1.6 }}>{c.body}</div>
                </div>
              ))}

              {comments.filter(c => c.internal).length === 0 && (
                <div style={{ textAlign: 'center', padding: '30px', color: 'var(--hf-text-faint)', fontSize: 13 }}>No internal notes yet.</div>
              )}

              {/* Internal note input */}
              <div style={{ marginTop: 14, border: '1.5px solid var(--hf-warning-border)', borderRadius: 10, overflow: 'hidden', background: 'var(--hf-warning-soft)' }}>
                <textarea
                  value={isInternal ? commentText : ''}
                  onChange={e => { setCommentText(e.target.value); setIsInternal(true) }}
                  rows={3} placeholder="Add internal note (staff only)..."
                  style={{ width: '100%', padding: '12px 14px', border: 'none', fontSize: 14, resize: 'none' as const, fontFamily: 'inherit', outline: 'none', background: 'transparent', boxSizing: 'border-box' as const }}
                />
                <div style={{ display: 'flex', justifyContent: 'flex-end', padding: '8px 12px', borderTop: '1px solid var(--hf-warning-border)' }}>
                  <button onClick={() => { setIsInternal(true); addComment.mutate() }}
                    disabled={!commentText.trim() || addComment.isPending}
                    style={{ ...btnP, padding: '7px 14px', fontSize: 13, background: 'var(--hf-warning)', opacity: !commentText.trim() ? 0.5 : 1 }}>
                    <Lock size={12} /> Save note
                  </button>
                </div>
              </div>
            </div>
          )}

          {tab === 'access' && <TicketAccess ticketId={ticket.id} teamId={ticket.teamId ?? null} />}
          {tab === 'files' && <TicketFiles ticketId={ticket.id} closed={ticket.status === 'CLOSED'} />}

          {tab === 'details' && (
            <div style={{ display: 'flex', flexDirection: 'column', gap: 0 }}>
              {awaitingApproval && mayManageDesk && (
                <div style={{ marginBottom: 16, padding: '12px 14px', background: 'var(--hf-warning-soft)', border: '1px solid var(--hf-warning-border)', borderRadius: 9 }}>
                  <div style={{ fontSize: 10, fontWeight: 700, color: 'var(--hf-warning-text)', marginBottom: 8, textTransform: 'uppercase', letterSpacing: '0.06em' }}>Waiting for approval</div>
                  <ApprovalDecision ticketId={ticket.id} />
                </div>
              )}
              {[
                ['Requester',     ticket.requesterName ?? '—'],
                ['Email',         ticket.requesterEmail ?? '—'],
                ['Phone',         ticket.requesterPhone ?? '—'],
                ['Channel',       ticket.channel],
                ['Type',          typeLabel(ticket.ticketType)],
                ['Impact',        levelLabel(ticket.impact)],
                ['Urgency',       levelLabel(ticket.urgency)],
                ['Priority',      ticket.priority + (ticket.priorityOverridden ? ' (set by hand)' : '')],
                ...(ticket.priorityOverridden && ticket.priorityOverrideReason ? [['Priority reason', ticket.priorityOverrideReason]] : []),
                ['Category',      ticket.categoryName ?? '—'],
                ['Assigned to',   ticket.assignedToName ?? 'Unassigned'],
                ['Team',          ticket.teamName ?? '—'],
                ...(csat?.rating ? [['Customer rating', `${csat.rating} out of 5` + (csat.comment ? ` - ${csat.comment}` : '')]] : []),
                ...(ticket.restricted ? [['Confidential', restrictionLabel(ticket.restrictionCategory)]] : []),
                ['First response due', ticket.firstResponseDueAt ? fmtDT(ticket.firstResponseDueAt) + (ticket.firstResponseBreached ? ' (overdue)' : '') : '—'],
                ['SLA due',       ticket.dueAt ? fmtDT(ticket.dueAt) : '—'],
                ...(ticket.approvalStatus && ticket.approvalStatus !== 'NOT_REQUIRED' ? [['Approval', approvalLabel(ticket.approvalStatus) + (ticket.approvalComment ? ` - ${ticket.approvalComment}` : '')]] : []),
                ['SLA clock',     ticket.slaBusinessHours ? 'Working hours only' : 'Around the clock'],
                ['First response',ticket.firstResponseAt ? fmtDT(ticket.firstResponseAt) : 'Not yet'],
                ['Resolved',      ticket.resolvedAt ? fmtDT(ticket.resolvedAt) : '—'],
                ['Closed',        ticket.closedAt ? fmtDT(ticket.closedAt) : '—'],
                ...(reopenedLabel(ticket.reopenCount) ? [['Reopened', reopenedLabel(ticket.reopenCount) as string]] : []),
                ...(ticket.parentTicketNumber ? [['Follow-up to', ticket.parentTicketNumber]] : []),
                ['Created',       fmtDT(ticket.createdAt)],
                ['Updated',       fmtDT(ticket.updatedAt)],
              ].map(([k, v]) => (
                <div key={k} style={{ display: 'flex', justifyContent: 'space-between', padding: '9px 0', borderBottom: '1px solid var(--hf-border-subtle)', fontSize: 13 }}>
                  <span style={{ color: 'var(--hf-text-faint)', fontWeight: 600, minWidth: 130 }}>{k}</span>
                  <span style={{ color: 'var(--hf-text-secondary)', fontWeight: 500, textAlign: 'right' as const }}>{v}</span>
                </div>
              ))}
              <TicketRecords ticketId={ticket.id} />
              {slaEvents && slaEvents.length > 0 && (
                <div style={{ marginTop: 16 }}>
                  <div style={{ fontSize: 10, fontWeight: 700, color: 'var(--hf-text-faint)', marginBottom: 6, textTransform: 'uppercase', letterSpacing: '0.06em' }}>SLA history</div>
                  {slaEvents.map((e, i) => (
                    <div key={i} style={{ display: 'flex', justifyContent: 'space-between', fontSize: 12, padding: '5px 0', color: e.kind === 'BREACH' ? 'var(--hf-danger-text)' : 'var(--hf-text-secondary)' }}>
                      <span>{eventLabel(e)}</span><span style={{ color: 'var(--hf-text-faint)' }}>{fmtDT(e.at)}</span>
                    </div>
                  ))}
                </div>
              )}
              {ticket.notes && (
                <div style={{ marginTop: 16, padding: '12px 14px', background: 'var(--hf-warning-soft)', border: '1px solid var(--hf-warning-border)', borderRadius: 9, fontSize: 13, color: 'var(--hf-text-secondary)' }}>
                  <div style={{ fontSize: 10, fontWeight: 700, color: 'var(--hf-warning-text)', marginBottom: 4, textTransform: 'uppercase', letterSpacing: '0.06em' }}>Notes</div>
                  {ticket.notes}
                </div>
              )}
            </div>
          )}
        </div>
      </div>
    </div>
  )
}

// ── Create Ticket Modal ────────────────────────────────────────────────────
function CreateTicketModal({ categories, onClose, onSaved }: {
  categories: Category[]; onClose: () => void; onSaved: () => void
}) {
  const [form, setForm] = useState({
    subject: '', description: '', priority: 'NORMAL', channel: 'HELPDESK',
    requesterName: '', requesterEmail: '', requesterPhone: '',
    categoryId: '', notes: '',
    ticketType: 'INCIDENT', impact: '', urgency: '', overrideReason: '',
  })
  const { data: settings } = useQuery<{ ticketTypes: string[] }>({
    queryKey: ['desk-settings'],
    queryFn: async () => { const r = await apiClient.get('/api/v1/desk/settings'); return r.data?.data ?? r.data },
  })
  const { data: grid } = useQuery<MatrixCell[]>({
    queryKey: ['desk-matrix'],
    queryFn: async () => { const r = await apiClient.get('/api/v1/desk/priority-matrix'); return r.data?.data ?? r.data },
  })
  const calculated = matrixPriority(grid, form.impact, form.urgency)
  const types = settings?.ticketTypes ?? Object.keys(TYPE_LABELS)
  const [error, setError] = useState('')
  const [confidential, setConfidential] = useState(false)
  const [confCategory, setConfCategory] = useState('')
  const [confAccess, setConfAccess] = useState<string[]>([])
  const mayManage = usePermission('DESK_MANAGE')
  const f = (k: string, v: string) => setForm(p => ({ ...p, [k]: v }))
  // With impact and urgency chosen, the priority follows the grid until staff pick another one.
  const changeLevel = (k: 'impact' | 'urgency', v: string) => setForm(p => {
    const next = { ...p, [k]: v }
    const calc = matrixPriority(grid, next.impact, next.urgency)
    return calc ? { ...next, priority: calc } : next
  })

  const create = useMutation({
    mutationFn: () => apiClient.post('/api/v1/desk/tickets', {
      subject: form.subject, description: form.description,
      priority: form.priority, channel: form.channel,
      requesterName: form.requesterName, requesterEmail: form.requesterEmail || null,
      requesterPhone: form.requesterPhone || null,
      categoryId: form.categoryId || null, notes: form.notes || null,
      ticketType: form.ticketType,
      impact: form.impact || null, urgency: form.urgency || null,
      priorityOverrideReason: form.overrideReason.trim() || null,
      restricted: confidential, restrictionCategory: confidential ? confCategory : null, accessUserIds: confidential ? confAccess : [],
    }),
    onSuccess: () => { onSaved(); onClose() },
    onError: (e: any) => setError(e.response?.data?.message || 'Failed to create ticket'),
  })

  return (
    <div style={{ position: 'fixed', inset: 0, background: 'rgba(15,23,42,0.55)', display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 1000, padding: 20, backdropFilter: 'blur(2px)' }}>
      <div style={{ background: 'var(--hf-surface)', borderRadius: 16, padding: 28, width: 640, maxHeight: '92vh', overflowY: 'auto', boxShadow: '0 25px 80px rgba(0,0,0,0.25)' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 22 }}>
          <div>
            <h3 style={{ margin: 0, fontSize: 17, fontWeight: 800 }}>New Support Ticket</h3>
            <p style={{ margin: '3px 0 0', fontSize: 13, color: 'var(--hf-text-muted)' }}>Create on behalf of a customer or log an internal issue</p>
          </div>
          <button onClick={onClose} style={{ background: 'none', border: 'none', cursor: 'pointer', color: 'var(--hf-text-faint)', display: 'flex' }}><X size={20} /></button>
        </div>

        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 14 }}>
          <div style={{ gridColumn: '1/-1' }}>
            <label style={lbl}>Subject *</label>
            <input autoFocus value={form.subject} onChange={e => f('subject', e.target.value)} placeholder="Brief description of the issue" style={inp} />
          </div>
          <div>
            <label style={lbl}>Requester name *</label>
            <input value={form.requesterName} onChange={e => f('requesterName', e.target.value)} placeholder="John Smith" style={inp} />
          </div>
          <div>
            <label style={lbl}>Requester email</label>
            <input type="email" value={form.requesterEmail} onChange={e => f('requesterEmail', e.target.value)} placeholder="john@company.co.za" style={inp} />
          </div>
          <div>
            <label style={lbl}>Phone</label>
            <input value={form.requesterPhone} onChange={e => f('requesterPhone', e.target.value)} placeholder="+27 11 000 0000" style={inp} />
          </div>
          <div>
            <label style={lbl}>Channel</label>
            <select value={form.channel} onChange={e => f('channel', e.target.value)} style={{ ...inp, background: 'var(--hf-surface)' }}>
              <option value="HELPDESK">Helpdesk (customer issue)</option>
              <option value="INTERNAL">Internal (HandyFlow issue)</option>
            </select>
          </div>
          <div>
            <label style={lbl}>Type</label>
            <select value={form.ticketType} onChange={e => f('ticketType', e.target.value)} style={{ ...inp, background: 'var(--hf-surface)' }}>
              {types.map(t => <option key={t} value={t}>{typeLabel(t)}</option>)}
            </select>
          </div>
          <div>
            <label style={lbl}>Impact</label>
            <select value={form.impact} onChange={e => changeLevel('impact', e.target.value)} style={{ ...inp, background: 'var(--hf-surface)' }}>
              <option value="">Not set</option>
              {LEVELS.map(l => <option key={l} value={l}>{levelLabel(l)}</option>)}
            </select>
          </div>
          <div>
            <label style={lbl}>Urgency</label>
            <select value={form.urgency} onChange={e => changeLevel('urgency', e.target.value)} style={{ ...inp, background: 'var(--hf-surface)' }}>
              <option value="">Not set</option>
              {LEVELS.map(l => <option key={l} value={l}>{levelLabel(l)}</option>)}
            </select>
          </div>
          <div>
            <label style={lbl}>Priority</label>
            <select value={form.priority} onChange={e => f('priority', e.target.value)} style={{ ...inp, background: 'var(--hf-surface)' }}>
              {['URGENT','HIGH','NORMAL','LOW'].map(p => <option key={p} value={p}>{p}</option>)}
            </select>
          </div>
          {calculated && form.priority !== calculated && (
            <div style={{ gridColumn: '1/-1' }}>
              <label style={lbl}>Why not {calculated}? *</label>
              <input value={form.overrideReason} onChange={e => f('overrideReason', e.target.value)} placeholder={`The grid gives ${calculated}; say why you chose ${form.priority}`} style={inp} />
            </div>
          )}
          <div>
            <label style={lbl}>Category</label>
            <select value={form.categoryId} onChange={e => f('categoryId', e.target.value)} style={{ ...inp, background: 'var(--hf-surface)' }}>
              <option value="">Select category...</option>
              {categories.map(c => <option key={c.id} value={c.id}>{c.name}</option>)}
            </select>
          </div>
          <div style={{ gridColumn: '1/-1' }}>
            <label style={lbl}>Description *</label>
            <textarea value={form.description} onChange={e => f('description', e.target.value)} rows={5}
              placeholder="Full description of the issue, steps to reproduce, screenshots..." style={{ ...inp, resize: 'vertical' as const, fontFamily: 'inherit' }} />
          </div>
          <div style={{ gridColumn: '1/-1' }}>
            <label style={lbl}>Internal notes</label>
            <input value={form.notes} onChange={e => f('notes', e.target.value)} placeholder="Assign priority reason, internal context..." style={inp} />
          </div>
          {mayManage && (
            <div style={{ gridColumn: '1/-1', border: '1px solid var(--hf-border)', borderRadius: 10, padding: '10px 14px' }}>
              <label style={{ display: 'flex', gap: 8, alignItems: 'center', fontSize: 13, fontWeight: 700 }}>
                <input type="checkbox" checked={confidential} onChange={e => setConfidential(e.target.checked)} />
                <Lock size={13} /> Confidential (HR, payroll, legal)
              </label>
              {confidential && (
                <div style={{ marginTop: 10 }}>
                  <p style={{ margin: '0 0 8px', fontSize: 12, color: 'var(--hf-text-muted)' }}>
                    Only you, whoever it is assigned to, the people you choose below and anyone with confidential-ticket access can see it.
                    It is not announced to the company inbox.
                  </p>
                  <select aria-label="Confidential category" value={confCategory} onChange={e => setConfCategory(e.target.value)} style={{ ...inp, background: 'var(--hf-surface)', marginBottom: 8 }}>
                    <option value="">Choose a category...</option>
                    {Object.entries(RESTRICTION_LABELS).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
                  </select>
                  <UserPicker label="Others who may see this ticket" selected={confAccess} onChange={setConfAccess} />
                </div>
              )}
            </div>
          )}
        </div>

        {error && <div style={{ marginTop: 12, padding: '10px 14px', background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)', borderRadius: 8, fontSize: 13, color: 'var(--hf-danger-text)' }}>{error}</div>}

        <div style={{ display: 'flex', gap: 10, justifyContent: 'flex-end', marginTop: 22 }}>
          <button onClick={onClose} style={btnS}>Cancel</button>
          <button disabled={!form.subject || !form.requesterName || !form.description || create.isPending}
            onClick={() => {
              const problem = validateClassification(form.impact, form.urgency, calculated, form.priority, form.overrideReason)
              if (problem) { setError(problem); return }
              const confProblem = validateRestriction(confidential, confCategory, confAccess.length)
              if (confProblem) { setError(confProblem); return }
              setError('')
              create.mutate()
            }}
            style={{ ...btnP, opacity: (!form.subject || !form.requesterName || !form.description) ? 0.5 : 1 }}>
            {create.isPending ? 'Creating...' : <><Plus size={13} /> Create ticket</>}
          </button>
        </div>
      </div>
    </div>
  )
}

// ── Main Page ──────────────────────────────────────────────────────────────
export function DeskPage() {
  const qc = useQueryClient()
  const [statusFilter,   setStatusFilter]   = useState('')
  const [channelFilter,  setChannelFilter]  = useState('')
  const [typeFilter,     setTypeFilter]     = useState('')
  const [priorityFilter, setPriorityFilter] = useState('')
  const [search,         setSearch]         = useState('')
  const [showCreate,     setShowCreate]     = useState(false)
  const [selectedTicket, setSelectedTicket] = useState<Ticket | null>(null)

  // A staff link such as /desk/tickets/<id> (the one in notification emails) opens that ticket over the list.
  const { ticketId: linkedParam, section: routeSection } = useParams<{ ticketId?: string; section?: string }>()
  const onTickets = !routeSection || routeSection === 'tickets'
  const navigate = useNavigate()
  const linkedId = ticketIdFromParam(linkedParam)
  const { data: linked, isError: linkedMissing } = useQuery<Ticket>({
    queryKey: ['desk-linked-ticket', linkedId],
    enabled: !!linkedId,
    retry: false,
    queryFn: async () => { const r = await apiClient.get(`/api/v1/desk/tickets/${linkedId}`); return r.data?.data ?? r.data },
  })
  useEffect(() => { if (linked) setSelectedTicket(linked) }, [linked])
  const closeTicket = () => { setSelectedTicket(null); if (linkedParam) navigate('/desk', { replace: true }) }

  const invalidate = () => {
    qc.invalidateQueries({ queryKey: ['desk-tickets'] })
    qc.invalidateQueries({ queryKey: ['desk-summary'] })
  }

  const { data: deskSettings } = useQuery<{ ticketTypes: string[] }>({
    queryKey: ['desk-settings'],
    queryFn: async () => { const r = await apiClient.get('/api/v1/desk/settings'); return r.data?.data ?? r.data },
  })
  const mayManageDesk = usePermission('DESK_MANAGE')
  const { data: csatSummary } = useQuery<{ average: number | null; percentSatisfied: number | null; responses: number }>({
    queryKey: ['desk-csat-summary'], enabled: mayManageDesk,
    queryFn: async () => { const r = await apiClient.get('/api/v1/desk/csat'); return r.data?.data ?? r.data },
  })
  const { data: summary }    = useQuery<Summary>({ queryKey: ['desk-summary'], queryFn: async () => { const r = await apiClient.get('/api/v1/desk/summary'); return r.data?.data ?? r.data } })
  const { data: categories = [] } = useQuery<Category[]>({ queryKey: ['desk-categories'], queryFn: async () => { const r = await apiClient.get('/api/v1/desk/categories'); return r.data?.data ?? r.data ?? [] } })

  const { data: page, isLoading } = useQuery({
    queryKey: ['desk-tickets', statusFilter, channelFilter, priorityFilter, typeFilter],
    queryFn: async () => {
      const params = new URLSearchParams({ size: '200' })
      if (statusFilter)   params.set('status',   statusFilter)
      if (channelFilter)  params.set('channel',  channelFilter)
      if (priorityFilter) params.set('priority', priorityFilter)
      if (typeFilter)     params.set('type',     typeFilter)
      const r = await apiClient.get(`/api/v1/desk/tickets?${params}`)
      return r.data?.data ?? r.data
    },
    refetchInterval: 30_000,
  })

  const allTickets: Ticket[] = page?.content ?? page ?? []
  const filtered = allTickets.filter(t =>
    !search || t.subject.toLowerCase().includes(search.toLowerCase()) ||
    t.ticketNumber.toLowerCase().includes(search.toLowerCase()) ||
    (t.requesterName ?? '').toLowerCase().includes(search.toLowerCase()) ||
    (t.requesterEmail ?? '').toLowerCase().includes(search.toLowerCase())
  )

  const exportCSV = () => {
    const headers = ['Ticket #','Subject','Requester','Email','Channel','Priority','Status','Category','Assigned To','SLA Breached','Created','Updated']
    const rows = filtered.map(t => [
      t.ticketNumber, `"${t.subject}"`, t.requesterName ?? '', t.requesterEmail ?? '',
      t.channel, t.priority, t.status, t.categoryName ?? '',
      t.assignedToName ?? '', t.slaBreached ? 'Yes' : 'No',
      fmtDate(t.createdAt), fmtDate(t.updatedAt),
    ])
    const csv = [headers, ...rows].map(r => r.join(',')).join('\n')
    const a = document.createElement('a'); a.href = 'data:text/csv;charset=utf-8,' + encodeURIComponent(csv); a.download = 'desk-tickets.csv'; a.click()
  }

  const kpis = [
    { label: 'Open',          value: summary?.openCount ?? 0,        color: 'var(--hf-danger-text)', bg: 'var(--hf-danger-soft)', icon: <Inbox size={16} /> },
    { label: 'In Progress',   value: summary?.inProgressCount ?? 0,  color: 'var(--hf-warning-text)', bg: 'var(--hf-warning-soft)', icon: <RefreshCw size={16} /> },
    { label: 'Waiting',       value: summary?.waitingCount ?? 0,     color: 'var(--hf-violet-text)', bg: 'var(--hf-violet-soft)', icon: <Clock size={16} /> },
    { label: 'Resolved',      value: summary?.resolvedCount ?? 0,    color: 'var(--hf-success-text-strong)', bg: 'var(--hf-success-soft-strong)', icon: <CheckCircle size={16} /> },
    { label: 'Urgent open',   value: summary?.urgentOpen ?? 0,       color: summary?.urgentOpen ? 'var(--hf-danger-text)' : 'var(--hf-text-faint)', bg: summary?.urgentOpen ? 'var(--hf-danger-soft)' : 'var(--hf-surface-muted)', icon: <AlertTriangle size={16} /> },
    { label: 'SLA breaches',  value: summary?.slaBreachedCount ?? 0, color: summary?.slaBreachedCount ? 'var(--hf-danger-text)' : 'var(--hf-text-faint)', bg: summary?.slaBreachedCount ? 'var(--hf-danger-soft)' : 'var(--hf-surface-muted)', icon: <Shield size={16} /> },
    { label: 'Helpdesk',      value: summary?.helpdeskCount ?? 0,    color: 'var(--hf-accent-text)', bg: 'var(--hf-accent-soft)', icon: <MessageSquare size={16} /> },
    { label: 'SLA met (30 days)', value: complianceLabel(summary?.slaCompliancePercent) as any, color: 'var(--hf-success-text-strong)', bg: 'var(--hf-success-soft)', icon: <CheckCircle size={16} /> },
    ...(mayManageDesk ? [{ label: 'Customer rating (30 days)', value: csatLabel(csatSummary?.average, csatSummary?.responses) as any, color: 'var(--hf-success-text-strong)', bg: 'var(--hf-success-soft)', icon: <UserCheck size={16} /> }] : []),
    { label: 'Internal',      value: summary?.internalCount ?? 0,    color: 'var(--hf-primary-text)', bg: 'var(--hf-indigo-soft)', icon: <BarChart2 size={16} /> },
  ]

  return (
    <SectionedModulePage config={DESK_SECTIONS}
      subtitle="Support tickets · SLA tracking · Customer portal · Internal issues"
      action={!onTickets ? undefined : (
        <div style={{ display: 'flex', gap: 8 }}>
          <button onClick={exportCSV} style={btnS}><Download size={13} /> Export</button>
          <button onClick={() => setShowCreate(true)} style={btnP}><Plus size={14} /> New Ticket</button>
        </div>
      )}
      banner={!onTickets ? undefined : (
        <>
          {/* KPI strip */}
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, 1fr)', gap: 10, marginBottom: 10 }}>
            {kpis.slice(0, 4).map(k => (
              <div key={k.label} style={{ background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 12, padding: '14px 18px', display: 'flex', alignItems: 'center', gap: 12, cursor: 'pointer' }}
                onClick={() => setStatusFilter(statusFilter === k.label.toUpperCase().replace(/ /g, '_') ? '' : k.label.toUpperCase().replace(/ /g, '_'))}>
                <div style={{ width: 36, height: 36, borderRadius: 9, background: k.bg, display: 'flex', alignItems: 'center', justifyContent: 'center', color: k.color, flexShrink: 0 }}>{k.icon}</div>
                <div>
                  <div style={{ fontSize: 22, fontWeight: 800, color: k.color }}>{k.value}</div>
                  <div style={{ fontSize: 10, color: 'var(--hf-text-faint)' }}>{k.label}</div>
                </div>
              </div>
            ))}
          </div>
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(150px, 1fr))', gap: 10, marginBottom: 22 }}>
            {kpis.slice(4).map(k => (
              <div key={k.label} style={{ background: k.bg, borderRadius: 10, padding: '10px 14px', display: 'flex', alignItems: 'center', gap: 10 }}>
                <div style={{ color: k.color }}>{k.icon}</div>
                <div>
                  <div style={{ fontSize: 18, fontWeight: 800, color: k.color }}>{k.value}</div>
                  <div style={{ fontSize: 10, color: k.color, opacity: 0.7 }}>{k.label}</div>
                </div>
              </div>
            ))}
          </div>
        </>
      )}
      render={id => {
        switch (id) {
          case 'tickets': return (
            <>
              <UsageBanner />
              {/* Toolbar */}
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 18, flexWrap: 'wrap', gap: 10 }}>
                <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'center' }}>
                  {/* Status filters */}
                  {['', 'OPEN', 'IN_PROGRESS', 'WAITING_ON_CUSTOMER', 'RESOLVED', 'CLOSED'].map(s => {
                    const cfg = STATUS[s]; const active = statusFilter === s
                    return (
                      <button key={s} onClick={() => setStatusFilter(s)}
                        style={{ padding: '6px 12px', borderRadius: 20, fontSize: 12, cursor: 'pointer', fontWeight: active ? 700 : 500, border: `1.5px solid ${active && cfg ? cfg.border : 'var(--hf-border)'}`, background: active && cfg ? cfg.bg : 'var(--hf-surface)', color: active && cfg ? cfg.color : 'var(--hf-text-muted)', display: 'flex', alignItems: 'center', gap: 4 }}>
                        {s && cfg && <span style={{ width: 6, height: 6, borderRadius: '50%', background: cfg.dot }} />}
                        {s ? cfg.label : 'All tickets'}
                      </button>
                    )
                  })}
                  <div style={{ position: 'relative' as const }}>
                    <Search size={13} style={{ position: 'absolute' as const, left: 9, top: '50%', transform: 'translateY(-50%)', color: 'var(--hf-text-faint)' }} />
                    <input value={search} onChange={e => setSearch(e.target.value)} placeholder="Search tickets..."
                      style={{ paddingLeft: 28, padding: '7px 10px 7px 28px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, outline: 'none', width: 180 }} />
                  </div>
                  <select value={priorityFilter} onChange={e => setPriorityFilter(e.target.value)}
                    style={{ padding: '7px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, outline: 'none', background: 'var(--hf-surface)' }}>
                    <option value="">All priorities</option>
                    {['URGENT','HIGH','NORMAL','LOW'].map(p => <option key={p} value={p}>{p}</option>)}
                  </select>
                  <select value={channelFilter} onChange={e => setChannelFilter(e.target.value)}
                    style={{ padding: '7px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, outline: 'none', background: 'var(--hf-surface)' }}>
                    <option value="">All channels</option>
                    <option value="HELPDESK">Helpdesk</option>
                    <option value="INTERNAL">Internal</option>
                  </select>
                  <select aria-label="Type" value={typeFilter} onChange={e => setTypeFilter(e.target.value)}
                    style={{ padding: '7px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, outline: 'none', background: 'var(--hf-surface)' }}>
                    <option value="">All types</option>
                    {(deskSettings?.ticketTypes ?? Object.keys(TYPE_LABELS)).map(t => <option key={t} value={t}>{typeLabel(t)}</option>)}
                  </select>
                  {(search || statusFilter || priorityFilter || channelFilter || typeFilter) && (
                    <button onClick={() => { setSearch(''); setStatusFilter(''); setPriorityFilter(''); setChannelFilter(''); setTypeFilter('') }}
                      style={{ display: 'flex', alignItems: 'center', gap: 4, padding: '6px 10px', border: '1px solid var(--hf-border)', borderRadius: 8, fontSize: 12, background: 'var(--hf-surface-muted)', color: 'var(--hf-text-muted)', cursor: 'pointer' }}>
                      <X size={11} /> Clear
                    </button>
                  )}
                </div>
                <div style={{ fontSize: 12, color: 'var(--hf-text-faint)' }}>{filtered.length} ticket{filtered.length !== 1 ? 's' : ''}</div>
              </div>

              {/* Tickets table */}
              {isLoading ? (
                <div style={{ textAlign: 'center', padding: 48, color: 'var(--hf-text-faint)' }}>Loading tickets...</div>
              ) : filtered.length === 0 ? (
                <div style={{ textAlign: 'center', padding: '60px 20px' }}>
                  <MessageSquare size={40} style={{ marginBottom: 12, color: 'var(--hf-text-disabled)' }} />
                  <div style={{ fontWeight: 700, color: 'var(--hf-text-tertiary)', fontSize: 15, marginBottom: 6 }}>No tickets found</div>
                  <div style={{ fontSize: 13, color: 'var(--hf-text-faint)', marginBottom: 18 }}>Create your first ticket or adjust the filters.</div>
                  <button onClick={() => setShowCreate(true)} style={btnP}><Plus size={14} /> New ticket</button>
                </div>
              ) : (
                <div style={{ border: '1px solid var(--hf-border)', borderRadius: 12, overflow: 'hidden' }}>
                  <table style={{ width: '100%', borderCollapse: 'collapse' as const, fontSize: 13 }}>
                    <thead>
                      <tr style={{ background: 'var(--hf-surface-muted)', borderBottom: '1px solid var(--hf-border)' }}>
                        {['Subject', 'Requester', 'Type', 'Category', 'Priority', 'Status', 'SLA', 'Updated', ''].map(h => (
                          <th key={h} style={{ padding: '10px 16px', textAlign: 'left' as const, fontSize: 11, fontWeight: 700, color: 'var(--hf-text-muted)', letterSpacing: '0.05em' }}>{h}</th>
                        ))}
                      </tr>
                    </thead>
                    <tbody>
                      {filtered.map((t, i) => {
                        const sc = STATUS[t.status] ?? STATUS.OPEN
                        const pc = PRIORITY[t.priority] ?? PRIORITY.NORMAL
                        const rowBg = t.slaBreached ? 'var(--hf-danger-soft)' : t.priority === 'URGENT' && !['RESOLVED','CLOSED'].includes(t.status) ? 'var(--hf-warning-soft)' : i % 2 === 0 ? 'var(--hf-surface)' : 'var(--hf-surface-muted)'
                        return (
                          <tr key={t.id} onClick={() => setSelectedTicket(t)} style={{ background: rowBg, cursor: 'pointer', transition: 'background 0.1s' }}
                            onMouseEnter={e => (e.currentTarget as HTMLElement).style.background = 'var(--hf-sky-soft)'}
                            onMouseLeave={e => (e.currentTarget as HTMLElement).style.background = rowBg}>
                            <td style={{ padding: '12px 16px', maxWidth: 260 }}>
                              <div style={{ fontWeight: 700, color: 'var(--hf-text)', display: 'flex', alignItems: 'flex-start', gap: 6 }}>
                                {t.slaBreached && <AlertTriangle size={12} style={{ color: 'var(--hf-danger-text)', flexShrink: 0, marginTop: 2 }} />}
                                <span style={{ display: '-webkit-box', WebkitLineClamp: 2, WebkitBoxOrient: 'vertical', overflow: 'hidden' } as any}>{t.subject}</span>
                              </div>
                              <div style={{ fontSize: 11, color: 'var(--hf-text-faint)', marginTop: 2, display: 'flex', gap: 6 }}>
                                <span>#{t.ticketNumber}</span>
                                {t.channel === 'INTERNAL' && <span style={{ color: 'var(--hf-violet-text)' }}>Internal</span>}
                              </div>
                            </td>
                            <td style={{ padding: '12px 16px' }}>
                              <div style={{ fontWeight: 500, color: 'var(--hf-text-secondary)', fontSize: 13 }}>{t.requesterName ?? '—'}</div>
                              <div style={{ fontSize: 11, color: 'var(--hf-text-faint)' }}>{t.requesterEmail ?? ''}</div>
                            </td>
                            <td style={{ padding: '12px 16px', fontSize: 12, color: 'var(--hf-text-muted)' }}>{typeLabel(t.ticketType)}</td>
                            <td style={{ padding: '12px 16px', fontSize: 12, color: 'var(--hf-text-muted)' }}>
                              {t.categoryName ? <span style={{ background: 'var(--hf-surface-sunken)', padding: '2px 8px', borderRadius: 20, fontSize: 11 }}>{t.categoryName}</span> : '—'}
                            </td>
                            <td style={{ padding: '12px 16px' }}>
                              <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4, background: pc.bg, color: pc.color, border: `1px solid ${pc.border}`, padding: '2px 8px', borderRadius: 20, fontSize: 11, fontWeight: 700 }}>
                                <span style={{ width: 4, height: 4, borderRadius: '50%', background: pc.dot }} />{t.priority}
                              </span>
                            </td>
                            <td style={{ padding: '12px 16px' }}>
                              <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4, background: sc.bg, color: sc.color, border: `1px solid ${sc.border}`, padding: '2px 8px', borderRadius: 20, fontSize: 11, fontWeight: 700 }}>
                                <span style={{ width: 4, height: 4, borderRadius: '50%', background: sc.dot }} />{sc.label}
                              </span>
                            </td>
                            <td style={{ padding: '12px 16px' }}>
                              <div style={{ fontSize: 12, color: slaColor(t), fontWeight: t.slaBreached ? 700 : 400 }}>{slaLabel(t)}</div>
                            </td>
                            <td style={{ padding: '12px 16px', fontSize: 12, color: 'var(--hf-text-faint)' }}>{fmtDate(t.updatedAt)}</td>
                            <td style={{ padding: '12px 16px' }}><ChevronRight size={14} style={{ color: 'var(--hf-text-faint)' }} /></td>
                          </tr>
                        )
                      })}
                    </tbody>
                  </table>
                </div>
              )}
            </>
          )
          case 'knowledge': return <KnowledgeBasePanel />
          case 'catalogue': return <DeskCataloguePanel />
          case 'approvals': return <DeskApprovalsPanel />
          case 'teams': return <DeskTeamsPanel />
          case 'records': return <DeskRecordsPanel />
          case 'reports': return <DeskReportsPanel />
          case 'automation': return <DeskAutomationPanel />
          case 'categories': return <DeskCategoriesPanel />
          case 'settings': return <DeskSettingsPanel />
          default: return null
        }
      }}>
      {showCreate && (
        <CreateTicketModal categories={categories as Category[]} onClose={() => setShowCreate(false)}
          onSaved={invalidate} />
      )}

      {linkedParam && (!linkedId || linkedMissing) && !selectedTicket && (
        <div role="alert" style={{ margin: '0 0 12px', padding: '10px 14px', borderRadius: 8, background: 'var(--hf-amber-soft, #fef3c7)', fontSize: 13 }}>
          That ticket could not be opened. It may not exist, or you may not have access to it.
          {' '}<button onClick={() => navigate('/desk', { replace: true })} style={{ background: 'none', border: 'none', textDecoration: 'underline', cursor: 'pointer' }}>Back to tickets</button>
        </div>
      )}

      {selectedTicket && (
        <TicketDetail ticket={selectedTicket} onClose={closeTicket}
          onUpdated={updated => { setSelectedTicket(updated); invalidate() }} />
      )}
    </SectionedModulePage>
  )
}
