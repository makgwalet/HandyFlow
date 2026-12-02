// src/pages/creative/CreativePage.tsx
import { useState, useEffect, useRef, type ReactNode } from 'react'
import { useParams, useNavigate } from 'react-router-dom'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { Plus, Palette, X, CheckCircle, AlertTriangle, Send, Upload, FileText, Eye, MessageSquare, ChevronRight, BarChart2, Search, Package, Image, Video, Camera, Layers, Globe, Film, PenTool, Box, Monitor, Trash2, Link2, Star, MoreHorizontal, ArrowLeft } from 'lucide-react'
import { SectionedModulePage } from '../../components/shell/SectionedModulePage'
import { CREATIVE_SECTIONS } from '../../navigation/moduleSections'
import './creative.css'

import { CreativeBriefForm } from './CreativeBriefForm'
import { CreativeEnquiriesPanel } from './CreativeEnquiriesPanel'
import { CreativePlanPanel } from './CreativePlanPanel'
import { CreativeCostingPanel } from './CreativeCostingPanel'
import { CreativeScopePanel } from './CreativeScopePanel'
import { CreativeAssetsPanel } from './CreativeAssetsPanel'
import { CreativeReportsPanel } from './CreativeReportsPanel'
import { CreativeRetainersPanel } from './CreativeRetainersPanel'
import { CreativeOverviewPanel } from './CreativeOverviewPanel'
import { CreativePortalPanel } from './CreativePortalPanel'
import { CreativeWorkloadPanel } from './CreativeWorkloadPanel'
import { CreativeDeliveryPanel } from './CreativeDeliveryPanel'
import CustomerPicker from '../debtcollection/CustomerPicker'
import type { Customer } from '../debtcollection/collections.logic'

// ── Types ──────────────────────────────────────────────────────────────────
interface Job {
  customerId?: string | null; quoteId?: string | null; quoteNumber?: string | null
  id: string; clientName: string; clientEmail: string | null
  title: string; jobType: string; status: string; priority: string
  description: string | null; brief: string | null
  dueDate: string | null; budget: number | null; quotedAmount: number | null
  proofCount: number; deliverableCount: number
  assignedTo: string | null; notes: string | null; invoiceId: string | null
  createdAt: string; updatedAt: string
}
interface Proof {
  id: string; versionNumber: number; title: string | null
  fileName: string | null; fileType: string | null; hasFile: boolean
  status: string; approvalToken: string; tokenExpiresAt: string | null
  sentAt: string | null; sentToEmail: string | null; viewedAt: string | null
  approvedAt: string | null; approvedByName: string | null
  rejectionReason: string | null; notes: string | null
  comments: Comment[]
  approvalMode: string; approvers: Approver[]
  createdAt: string
}
interface Approver {
  id: string; approverName: string; approverEmail: string; approvalOrder: number
  status: string; sentAt: string | null; approvedAt: string | null; rejectionReason: string | null
}
interface Comment { id: string; authorName: string; authorType: string; comment: string; timecodeSeconds: number | null; anchorX: number | null; anchorY: number | null; createdAt: string }
interface JobQuote { quoteId: string; quoteNumber: string; status: string | null; subtotal: number | null; vatTotal: number | null; total: number | null; inclusions: string | null; exclusions: string | null; includedRevisions: number | null; billedPercent: number | null; remainingPercent: number | null }
interface QuoteLine { description: string; unit: string; quantity: string; unitPrice: string }
interface Deliverable { id: string; fileName: string; fileType: string | null; fileSize: number | null; notes: string | null; createdAt: string }
interface Summary { briefingCount: number; inProgressCount: number; awaitingApprovalCount: number; inRevisionCount: number; approvedCount: number; deliveredCount: number; overdueCount: number }

// ── Constants ──────────────────────────────────────────────────────────────
const STATUS: Record<string, { label: string; color: string; bg: string; border: string; dot: string }> = {
  BRIEFING:          { label: 'Brief',             color: 'var(--hf-violet-text)', bg: 'var(--hf-violet-soft)', border: 'var(--hf-violet-border)', dot: 'var(--hf-violet-dot)' },
  IN_PROGRESS:       { label: 'In Progress',       color: 'var(--hf-warning-text)', bg: 'var(--hf-warning-soft)', border: 'var(--hf-warning-border)', dot: 'var(--hf-warning)' },
  AWAITING_APPROVAL: { label: 'Awaiting Approval', color: 'var(--hf-info-text)', bg: 'var(--hf-info-soft)', border: 'var(--hf-info-border)', dot: 'var(--hf-info-dot)' },
  IN_REVISION:       { label: 'In Revision',       color: 'var(--hf-danger-text)', bg: 'var(--hf-danger-soft)', border: 'var(--hf-danger-border)', dot: 'var(--hf-danger)' },
  APPROVED:          { label: 'Approved',           color: 'var(--hf-success-text-strong)', bg: 'var(--hf-success-soft-strong)', border: 'var(--hf-success-border)', dot: 'var(--hf-success)' },
  DELIVERED:         { label: 'Delivered',          color: 'var(--hf-accent-text)', bg: 'var(--hf-accent-soft)', border: 'var(--hf-accent-border)', dot: 'var(--hf-accent-dot)' },
  INVOICED:          { label: 'Invoiced',           color: 'var(--hf-sky-text-strong)', bg: 'var(--hf-sky-soft-strong)', border: 'var(--hf-sky-border)', dot: 'var(--hf-sky-dot)' },
  CANCELLED:         { label: 'Cancelled',          color: 'var(--hf-text-faint)', bg: 'var(--hf-surface-muted)', border: 'var(--hf-border)', dot: 'var(--hf-border-strong)' },
}
const PRIORITY: Record<string, { color: string; bg: string }> = {
  LOW:    { color: 'var(--hf-text-muted)', bg: 'var(--hf-surface-muted)' },
  NORMAL: { color: 'var(--hf-info-text)', bg: 'var(--hf-info-soft)' },
  HIGH:   { color: 'var(--hf-warning-text)', bg: 'var(--hf-warning-soft)' },
  URGENT: { color: 'var(--hf-danger-text)', bg: 'var(--hf-danger-soft)' },
}
const JOB_TYPES = ['LOGO','SOCIAL_MEDIA','VIDEO','PHOTOGRAPHY','PRINT','WEB_DESIGN','ANIMATION','COPYWRITING','BRANDING','ILLUSTRATION','PACKAGING','PRESENTATION','OTHER']
const TYPE_ICON: Record<string, any> = {
  LOGO: Star, SOCIAL_MEDIA: Globe, VIDEO: Video, PHOTOGRAPHY: Camera,
  PRINT: FileText, WEB_DESIGN: Monitor, ANIMATION: Film,
  COPYWRITING: PenTool, BRANDING: Layers, ILLUSTRATION: Image,
  PACKAGING: Box, PRESENTATION: BarChart2, OTHER: Palette,
}
const PIPELINE_STATUSES = ['BRIEFING','IN_PROGRESS','AWAITING_APPROVAL','IN_REVISION','APPROVED','DELIVERED']

// ── Helpers ────────────────────────────────────────────────────────────────
const inp: React.CSSProperties = { width: '100%', padding: '9px 12px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 14, boxSizing: 'border-box' as const, background: 'var(--hf-surface)', outline: 'none' }
const lbl: React.CSSProperties = { display: 'block', fontSize: 11, fontWeight: 700, color: 'var(--hf-text-muted)', textTransform: 'uppercase', letterSpacing: '0.06em', marginBottom: 6 }
const fmtDate  = (d: any) => d ? new Date(d).toLocaleDateString('en-ZA', { day: 'numeric', month: 'short', year: 'numeric' }) : '—'
const fmtDT    = (d: any) => d ? new Date(d).toLocaleString('en-ZA', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' }) : '—'
const fmtR     = (n: any) => n ? `R ${Number(n).toLocaleString('en-ZA', { minimumFractionDigits: 2 })}` : '—'
const formatTimecode = (seconds: number) => {
  const total = Math.round(seconds)
  return `${Math.floor(total / 60)}:${(total % 60).toString().padStart(2, '0')}`
}
const isOverdue = (d: string | null, status: string) =>
  d && !['APPROVED','DELIVERED','INVOICED','CANCELLED'].includes(status) && new Date(d) < new Date()

const btnPrimary: React.CSSProperties = { display: 'inline-flex', alignItems: 'center', gap: 6, background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 8, padding: '9px 16px', fontSize: 13, fontWeight: 600, cursor: 'pointer' }
const btnSecondary: React.CSSProperties = { display: 'inline-flex', alignItems: 'center', gap: 6, padding: '9px 16px', border: '1.5px solid var(--hf-border)', borderRadius: 8, background: 'var(--hf-surface)', fontSize: 13, cursor: 'pointer', color: 'var(--hf-text-secondary)', fontWeight: 500 }

// ── Confirm Modal ──────────────────────────────────────────────────────────
function ConfirmModal({ title, message, confirmLabel = 'Confirm', danger = false, onConfirm, onCancel }: {
  title: string; message: string; confirmLabel?: string; danger?: boolean
  onConfirm: () => void; onCancel: () => void
}) {
  return (
    <div style={{ position: 'fixed', inset: 0, background: 'rgba(15,23,42,0.55)', display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 2000, backdropFilter: 'blur(2px)' }}>
      <div style={{ background: 'var(--hf-surface)', borderRadius: 14, padding: 28, width: 400, boxShadow: '0 20px 60px rgba(0,0,0,0.22)' }}>
        <div style={{ display: 'flex', alignItems: 'flex-start', gap: 14, marginBottom: 22 }}>
          <div style={{ width: 40, height: 40, borderRadius: '50%', background: danger ? 'var(--hf-danger-soft)' : 'var(--hf-info-soft)', display: 'flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
            <AlertTriangle size={18} style={{ color: danger ? 'var(--hf-danger-text)' : 'var(--hf-info-text)' }} />
          </div>
          <div>
            <div style={{ fontWeight: 700, fontSize: 15, color: 'var(--hf-text)', marginBottom: 6 }}>{title}</div>
            <div style={{ fontSize: 13, color: 'var(--hf-text-muted)', lineHeight: 1.6 }}>{message}</div>
          </div>
        </div>
        <div style={{ display: 'flex', gap: 10, justifyContent: 'flex-end' }}>
          <button onClick={onCancel} style={btnSecondary}>Cancel</button>
          <button onClick={onConfirm} style={{ ...btnPrimary, background: danger ? 'var(--hf-danger)' : 'var(--hf-primary)' }}>{confirmLabel}</button>
        </div>
      </div>
    </div>
  )
}

// ── Proof File Preview ─────────────────────────────────────────────────────
// NEW: previously there was no way to view a proof's actual file anywhere in
// the staff UI at all — only hasFile: boolean was exposed. Fetches the raw
// file as a blob (a plain <img src="/api/..."> won't work here — that
// endpoint requires the JWT Authorization header, which only apiClient
// attaches; same reasoning as Fleet's logbook PDF download) and renders it
// as an object URL, revoked on unmount to avoid leaking memory.
function ProofFilePreview({ jobId, proofId, fileType, maxHeight = 400, onVideoRef, onImageClick, pins, pendingPin }: {
  jobId: string; proofId: string; fileType: string | null; maxHeight?: number
  onVideoRef?: (el: HTMLVideoElement | null) => void
  // NEW: kept optional so this component stays a plain, non-interactive
  // preview in contexts that don't want pin behaviour (the comparison
  // modal, specifically) — the proof card opts in by passing these, the
  // comparison modal just doesn't.
  onImageClick?: (x: number, y: number) => void
  pins?: { id: string; x: number; y: number; label: string; color: string; onClick: () => void }[]
  pendingPin?: { x: number; y: number } | null
}) {
  const [url, setUrl]     = useState<string | null>(null)
  const [error, setError] = useState(false)

  useEffect(() => {
    let objectUrl: string | null = null
    let cancelled = false
    setUrl(null); setError(false)
    apiClient.get(`/api/v1/creative/jobs/${jobId}/proofs/${proofId}/file`, { responseType: 'blob' })
      .then(res => {
        if (cancelled) return
        objectUrl = URL.createObjectURL(res.data)
        setUrl(objectUrl)
      })
      .catch(() => { if (!cancelled) setError(true) })
    return () => {
      cancelled = true
      if (objectUrl) URL.revokeObjectURL(objectUrl)
      onVideoRef?.(null) // preview is going away — parent shouldn't hold a stale ref
    }
  }, [jobId, proofId])

  if (error) {
    return <div style={{ padding: 24, textAlign: 'center', color: 'var(--hf-text-faint)', fontSize: 12, border: '1px dashed var(--hf-border)', borderRadius: 8 }}>Preview unavailable</div>
  }
  if (!url) {
    return <div style={{ padding: 24, textAlign: 'center', color: 'var(--hf-text-faint)', fontSize: 12, border: '1px dashed var(--hf-border)', borderRadius: 8 }}>Loading preview…</div>
  }

  const isImage = fileType?.startsWith('image/')
  const isVideo = fileType?.startsWith('video/')

  if (isImage) {
    if (!onImageClick) {
      // Non-interactive context (e.g. comparison modal) — plain image, no overlay.
      return <img src={url} style={{ maxWidth: '100%', maxHeight, borderRadius: 8, border: '1px solid var(--hf-border)', display: 'block', margin: '0 auto', objectFit: 'contain' as const }} />
    }
    return (
      <div
        onClick={e => {
          const rect = e.currentTarget.getBoundingClientRect()
          onImageClick((e.clientX - rect.left) / rect.width, (e.clientY - rect.top) / rect.height)
        }}
        title="Click anywhere on the image to pin your next comment to that spot"
        style={{ position: 'relative', display: 'inline-block', cursor: 'crosshair', lineHeight: 0, margin: '0 auto' }}>
        <img src={url} style={{ maxWidth: '100%', maxHeight, borderRadius: 8, border: '1px solid var(--hf-border)', display: 'block', objectFit: 'contain' as const }} />
        {(pins ?? []).map(p => (
          <button key={p.id} onClick={ev => { ev.stopPropagation(); p.onClick() }} title={p.label}
            style={{ position: 'absolute', left: `${p.x * 100}%`, top: `${p.y * 100}%`, transform: 'translate(-50%, -50%)',
              width: 22, height: 22, borderRadius: '50%', background: p.color, color: 'var(--hf-text-on-solid)', border: '2px solid var(--hf-surface)',
              boxShadow: '0 2px 6px rgba(0,0,0,0.3)', fontSize: 10, fontWeight: 700, cursor: 'pointer',
              display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 0 }}>
            {p.label}
          </button>
        ))}
        {pendingPin && (
          <div style={{ position: 'absolute', left: `${pendingPin.x * 100}%`, top: `${pendingPin.y * 100}%`,
            transform: 'translate(-50%, -50%)', width: 18, height: 18, borderRadius: '50%',
            background: 'rgba(217,119,6,0.25)', border: '2px solid var(--hf-warning)', pointerEvents: 'none' }} />
        )}
      </div>
    )
  }
  if (isVideo) {
    // NEW: previously videos fell into the same "download to view" bucket as
    // PDFs — no actual in-browser playback for staff at all. ref is exposed
    // via onVideoRef so the parent (the proof card's comment box) can read
    // currentTime when tagging a timecode, and seek it when a timecoded
    // comment is clicked.
    return (
      <video ref={el => onVideoRef?.(el)} controls src={url}
        style={{ maxWidth: '100%', maxHeight, borderRadius: 8, display: 'block', margin: '0 auto' }} />
    )
  }
  // PDFs: no in-browser preview built yet (flagged separately in the gap
  // analysis as needing server-side thumbnailing) — offer a direct download
  // of the fetched blob instead of nothing.
  return (
    <div style={{ padding: 24, textAlign: 'center', border: '1px dashed var(--hf-border)', borderRadius: 8 }}>
      <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginBottom: 8 }}>
        Preview not available for {fileType ?? 'this file type'}
      </div>
      <a href={url} download style={{ fontSize: 12, color: 'var(--hf-primary-text)', fontWeight: 700, textDecoration: 'none' }}>
        Download to view
      </a>
    </div>
  )
}



type JobTab = 'overview' | 'work' | 'proofs' | 'delivery' | 'money'
const JOB_TABS: { id: JobTab; label: string }[] = [
  { id: 'overview', label: 'Overview' },
  { id: 'work',     label: 'Work' },
  { id: 'proofs',   label: 'Proofs' },
  { id: 'delivery', label: 'Delivery' },
  { id: 'money',    label: 'Money' },
]

function SectionTitle({ children }: { children: ReactNode }) {
  return <h3 style={{ margin: '0 0 12px', fontSize: 15, fontWeight: 800, color: 'var(--hf-text)' }}>{children}</h3>
}

/** What should happen next on this job, in one sentence and one button. */
function NextStepCard({ job, proofCount, onGo, onAct, busy }: {
  job: Job; proofCount: number; onGo: (t: JobTab) => void; onAct: (a: string) => void; busy: boolean
}) {
  let text = ''; let label = ''; let run: (() => void) | null = null
  switch (job.status) {
    case 'BRIEFING':
      text = 'Agree the brief with the client, then start the work.'
      label = 'Start work'; run = () => onAct('START'); break
    case 'IN_PROGRESS':
      if (proofCount === 0) { text = 'No proof has been uploaded yet. Upload the first version for the client to review.'; label = 'Go to proofs'; run = () => onGo('proofs') }
      else { text = 'A proof is ready. Send it to the client for approval.'; label = 'Send for approval'; run = () => onAct('SEND') }
      break
    case 'AWAITING_APPROVAL':
      text = 'Waiting for the client to approve. You can mark it approved yourself if they replied outside the portal.'
      label = 'Open proofs'; run = () => onGo('proofs'); break
    case 'IN_REVISION':
      text = 'The client asked for changes. Make them, then upload the next version.'
      label = 'Go to proofs'; run = () => onGo('proofs'); break
    case 'APPROVED':
      text = 'Approved. Add the final files and deliver them to the client.'
      label = 'Go to delivery'; run = () => onGo('delivery'); break
    case 'DELIVERED':
      text = job.quoteId ? 'Delivered. Invoice the client from the Money tab.' : 'Delivered. Nothing left to do on this job.'
      if (job.quoteId) { label = 'Go to money'; run = () => onGo('money') }
      break
    default: text = ''
  }
  if (!text) return null
  return (
    <div style={{ display: 'flex', alignItems: 'center', gap: 14, flexWrap: 'wrap', padding: '14px 16px', borderRadius: 12, background: 'var(--hf-primary-soft, var(--hf-surface-muted))', border: '1px solid var(--hf-border)' }}>
      <div style={{ flex: '1 1 260px', minWidth: 0 }}>
        <div style={{ fontSize: 11, fontWeight: 800, letterSpacing: '0.06em', textTransform: 'uppercase', color: 'var(--hf-text-faint)', marginBottom: 3 }}>Next step</div>
        <div style={{ fontSize: 14, color: 'var(--hf-text)', lineHeight: 1.5 }}>{text}</div>
      </div>
      {run && <button onClick={run} disabled={busy} style={btnPrimary}>{label} <ChevronRight size={13} /></button>}
    </div>
  )
}

/** Title, status, progress, the one main action, and the tabs. */
function JobHeader({ job, sc, overdue, currentActions, proofCount, tab, setTab, onAct, busy, onUpload, onAddDeliverable, onDelete, onBack }: {
  job: Job
  sc: { label: string; color: string; bg: string; border: string; dot: string }
  overdue: boolean
  currentActions: { label: string; action: string; color: string; bg: string; next: string }[]
  proofCount: number
  tab: JobTab; setTab: (t: JobTab) => void
  onAct: (a: string) => void; busy: boolean
  onUpload: () => void; onAddDeliverable: () => void; onDelete: () => void; onBack: () => void
}) {
  const [menuOpen, setMenuOpen] = useState(false)
  const menuRef = useRef<HTMLDivElement | null>(null)
  useEffect(() => {
    if (!menuOpen) return
    const close = (e: MouseEvent) => { if (menuRef.current && !menuRef.current.contains(e.target as Node)) setMenuOpen(false) }
    const esc = (e: KeyboardEvent) => { if (e.key === 'Escape') setMenuOpen(false) }
    document.addEventListener('mousedown', close); document.addEventListener('keydown', esc)
    return () => { document.removeEventListener('mousedown', close); document.removeEventListener('keydown', esc) }
  }, [menuOpen])

  const [primary, ...others] = currentActions
  const open = !['DELIVERED', 'INVOICED', 'CANCELLED'].includes(job.status)
  const pick = (fn: () => void) => () => { setMenuOpen(false); fn() }

  return (
    <div>
      <button onClick={onBack} className="hf-cr-back"><ArrowLeft size={14} /> All jobs</button>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 12, flexWrap: 'wrap', marginBottom: 14 }}>
        <div style={{ flex: '1 1 320px', minWidth: 0 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginBottom: 6, flexWrap: 'wrap' }}>
            <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4, background: sc.bg, color: sc.color, border: `1px solid ${sc.border}`, padding: '2px 9px', borderRadius: 20, fontSize: 11, fontWeight: 700 }}>
              <span style={{ width: 5, height: 5, borderRadius: '50%', background: sc.dot }} />{sc.label}
            </span>
            {overdue && <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4, background: 'var(--hf-danger-soft)', color: 'var(--hf-danger-text)', padding: '2px 8px', borderRadius: 20, fontSize: 11, fontWeight: 700 }}><AlertTriangle size={10} /> Overdue</span>}
          </div>
          <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>
            {job.dueDate ? `Due ${fmtDate(job.dueDate)}` : 'No due date'}{job.quotedAmount ? ` · Quoted ${fmtR(job.quotedAmount)}` : ''}
          </div>
        </div>

        <div className="hf-cr-actions" style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
          {primary && (
            <button onClick={() => onAct(primary.action)} disabled={busy} style={btnPrimary}>
              {primary.label} <ChevronRight size={13} />
            </button>
          )}
          {open && (
            <button onClick={onUpload} style={btnSecondary}><Upload size={13} /> Upload proof</button>
          )}
          <div ref={menuRef} style={{ position: 'relative' }}>
            <button aria-label="More actions" aria-haspopup="menu" aria-expanded={menuOpen} onClick={() => setMenuOpen(o => !o)}
              style={{ ...btnSecondary, padding: '8px 9px' }}>
              <MoreHorizontal size={16} />
            </button>
            {menuOpen && (
              <div role="menu" className="hf-cr-menu">
                {others.map(a => (
                  <button key={a.action} role="menuitem" onClick={pick(() => onAct(a.action))}><ChevronRight size={13} /> {a.label}</button>
                ))}
                {job.status === 'APPROVED' && (
                  <button role="menuitem" onClick={pick(onAddDeliverable)}><Package size={13} /> Add deliverable</button>
                )}
                {(others.length > 0 || job.status === 'APPROVED') && <div className="hf-cr-menu-sep" />}
                <button role="menuitem" className="danger" onClick={pick(onDelete)}><Trash2 size={13} /> Delete job</button>
              </div>
            )}
          </div>
        </div>
      </div>

      {/* Progress */}
      <div className="hf-cr-steps" aria-label="Job progress">
        {PIPELINE_STATUSES.map((st, i) => {
          const cfg = STATUS[st]
          const isCurrent = job.status === st
          const isPast = PIPELINE_STATUSES.indexOf(job.status) > i
          return (
            <div key={st} className={`hf-cr-step${isCurrent ? ' current' : isPast ? ' past' : ''}`} aria-current={isCurrent ? 'step' : undefined}>
              <span className="bar" style={isCurrent ? { background: cfg.dot } : undefined} />
              <span className="lbl" style={isCurrent ? { color: cfg.color } : undefined}>{isPast ? '✓ ' : ''}{cfg.label}</span>
            </div>
          )
        })}
      </div>

      <div role="tablist" className="hf-cr-tabs">
        {JOB_TABS.map(t => (
          <button key={t.id} role="tab" aria-selected={tab === t.id} onClick={() => setTab(t.id)} className={tab === t.id ? 'on' : ''}>
            {t.label}{t.id === 'proofs' && proofCount > 0 ? ` (${proofCount})` : ''}
          </button>
        ))}
      </div>
    </div>
  )
}

/** The facts that used to sit in the right column of the old popup. */
function JobSummary({ job, proofCount }: { job: Job; proofCount: number }) {
  const rows: { label: string; value: ReactNode }[] = [
    { label: 'Client',   value: job.clientName },
    { label: 'Email',    value: job.clientEmail ?? '—' },
    { label: 'Priority', value: <span style={{ background: PRIORITY[job.priority]?.bg ?? 'var(--hf-surface-muted)', color: PRIORITY[job.priority]?.color ?? 'var(--hf-text-muted)', padding: '1px 8px', borderRadius: 10, fontSize: 11, fontWeight: 700 }}>{job.priority}</span> },
    { label: 'Due date', value: fmtDate(job.dueDate) },
    { label: 'Budget',   value: fmtR(job.budget) },
    { label: 'Quoted',   value: fmtR(job.quotedAmount) },
    { label: 'Proofs',   value: `${proofCount} ${proofCount === 1 ? 'version' : 'versions'}` },
    { label: 'Created',  value: fmtDate(job.createdAt) },
  ]
  return (
    <aside className="hf-cr-rail" aria-label="Job summary">
      {rows.map(r => (
        <div key={r.label} style={{ minWidth: 0 }}>
          <div style={{ fontSize: 10, color: 'var(--hf-text-faint)', fontWeight: 700, textTransform: 'uppercase', letterSpacing: '0.06em' }}>{r.label}</div>
          <div style={{ fontSize: 13, color: 'var(--hf-text-secondary)', fontWeight: 600, marginTop: 2, overflowWrap: 'anywhere' }}>{r.value}</div>
        </div>
      ))}
    </aside>
  )
}

function JobDetailView({ job, onBack, onRefresh }: { job: Job; onBack: () => void; onRefresh: () => void }) {
  const qc = useQueryClient()
  const [tab, setTab]               = useState<JobTab>('overview')
  const [showUploadProof, setShowUploadProof] = useState(false)
  const [showCompare, setShowCompare] = useState(false)
  const [expandedPreview, setExpandedPreview] = useState<string | null>(null)
  const [tagTimecode, setTagTimecode] = useState(true)
  const videoElRef = useRef<HTMLVideoElement | null>(null)
  const [pendingPin, setPendingPin] = useState<{ x: number; y: number } | null>(null)
  const [highlightedCommentId, setHighlightedCommentId] = useState<string | null>(null)

  // FIX: pendingPin is shared state at the modal level (one JobDetailView
  // handles every proof version), not scoped per-proof — without this, a
  // pin placed while viewing Version 1 would incorrectly still appear if
  // the user then expanded Version 2's preview without submitting first.
  useEffect(() => { setPendingPin(null) }, [expandedPreview])
  const [showSendProof,   setShowSendProof]   = useState<string | null>(null)
  const [showConfigureApprovers, setShowConfigureApprovers] = useState<string | null>(null)
  const [showAddDeliverable, setShowAddDeliverable] = useState(false)
  const [showQuote, setShowQuote] = useState(false)
  const [qLines, setQLines] = useState<QuoteLine[]>([{ description: '', unit: 'each', quantity: '1', unitPrice: '' }])
  const [qIncl, setQIncl] = useState('')
  const [qExcl, setQExcl] = useState('')
  const [qRevs, setQRevs] = useState('2')
  const [showDeleteConfirm, setShowDeleteConfirm]   = useState(false)
  const [newComment, setNewComment]   = useState('')
  const [uploadFile,  setUploadFile]  = useState('')
  const [uploadName,  setUploadName]  = useState('')
  const [uploadType,  setUploadType]  = useState('')
  const [uploadNotes, setUploadNotes] = useState('')
  const [sendEmail,   setSendEmail]   = useState(job.clientEmail ?? '')
  const [sendMessage, setSendMessage] = useState('')
  const [approvalModeSelect, setApprovalModeSelect] = useState<'SEQUENTIAL' | 'PARALLEL'>('SEQUENTIAL')
  const [approverRows, setApproverRows] = useState<{ approverName: string; approverEmail: string }[]>([
    { approverName: '', approverEmail: '' }, { approverName: '', approverEmail: '' },
  ])
  const [delFile,     setDelFile]     = useState('')
  const [delName,     setDelName]     = useState('')
  const [delNotes,    setDelNotes]    = useState('')
  const [error,       setError]       = useState('')

  const { data: proofs = [] } = useQuery<Proof[]>({
    queryKey: ['creative-proofs', job.id],
    queryFn: async () => {
      const r = await apiClient.get(`/api/v1/creative/jobs/${job.id}/proofs`)
      return r.data?.data ?? r.data ?? []
    },
  })

  const { data: deliverables = [] } = useQuery<Deliverable[]>({
    queryKey: ['creative-deliverables', job.id],
    queryFn: async () => {
      const r = await apiClient.get(`/api/v1/creative/jobs/${job.id}/deliverables`)
      return r.data?.data ?? r.data ?? []
    },
  })

  const doAction = useMutation({
    mutationFn: (action: string) => apiClient.post(`/api/v1/creative/jobs/${job.id}/action/${action}`),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['creative-jobs'] }); qc.invalidateQueries({ queryKey: ['creative-summary'] }); onRefresh() },
    onError: (e: any) => setError(e.response?.data?.message || 'Action failed'),
  })

  const uploadProof = useMutation({
    mutationFn: (body: any) => apiClient.post(`/api/v1/creative/jobs/${job.id}/proofs`, body),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['creative-proofs', job.id] }); qc.invalidateQueries({ queryKey: ['creative-jobs'] }); setShowUploadProof(false); setUploadFile(''); setUploadName(''); setError('') },
    onError: (e: any) => setError(e.response?.data?.message || 'Upload failed'),
  })

  const sendProof = useMutation({
    mutationFn: ({ proofId, email, message }: any) =>
      apiClient.post(`/api/v1/creative/jobs/${job.id}/proofs/${proofId}/send`, { email, message }),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['creative-proofs', job.id] }); setShowSendProof(null); setSendMessage(''); setError('') },
    onError: (e: any) => setError(e.response?.data?.message || 'Failed to send proof'),
  })

  const configureApprovers = useMutation({
    mutationFn: ({ proofId, mode, approvers }: any) =>
      apiClient.post(`/api/v1/creative/jobs/${job.id}/proofs/${proofId}/approvers`, { mode, approvers }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['creative-proofs', job.id] })
      setShowConfigureApprovers(null); setError('')
    },
    onError: (e: any) => setError(e.response?.data?.message || 'Failed to configure approval chain'),
  })

  const addComment = useMutation({
    mutationFn: ({ proofId, comment }: any) =>
      apiClient.post(`/api/v1/creative/jobs/${job.id}/proofs/${proofId}/comments`, {
        comment,
        // NEW: same tagging mechanism as the public approval page — staff
        // can tie their own notes to a moment in the video too, not just
        // read the client's.
        timecodeSeconds: tagTimecode && videoElRef.current ? videoElRef.current.currentTime : null,
        anchorX: pendingPin?.x ?? null,
        anchorY: pendingPin?.y ?? null,
      }),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['creative-proofs', job.id] }); setNewComment(''); setPendingPin(null) },
  })

  // Staff download of a final deliverable. Fetched with the signed-in session as a blob, then saved under its own name.
  const { data: jobQuote } = useQuery<JobQuote | null>({
    queryKey: ['creative-quote', job.id, job.quoteId],
    enabled: !!job.quoteId,
    queryFn: async () => { const r = await apiClient.get(`/api/v1/creative/jobs/${job.id}/quote`); return r.data ?? null },
  })
  const createQuote = useMutation({
    mutationFn: (body: Record<string, unknown>) => apiClient.post(`/api/v1/creative/jobs/${job.id}/quote`, body),
    onSuccess: () => { setShowQuote(false); setError(''); qc.invalidateQueries({ queryKey: ['creative-jobs'] }); qc.invalidateQueries({ queryKey: ['creative-quote', job.id] }); onRefresh() },
    onError: (e: { response?: { data?: { message?: string } } }) => setError(e.response?.data?.message || 'The quote could not be created'),
  })
  const [depositPct, setDepositPct] = useState('50')
  const invoiceJob = useMutation({
    mutationFn: (percent: number | null) => apiClient.post(`/api/v1/creative/jobs/${job.id}/invoice`, { percent }),
    onSuccess: () => { setError(''); qc.invalidateQueries({ queryKey: ['creative-jobs'] }); qc.invalidateQueries({ queryKey: ['creative-quote', job.id] }); onRefresh() },
    onError: (e: { response?: { data?: { message?: string } } }) => setError(e.response?.data?.message || 'The invoice could not be created'),
  })
  const quoteLinesValid = qLines.length > 0 && qLines.every(l => l.description.trim() && Number(l.quantity) > 0 && l.unitPrice !== '' && Number(l.unitPrice) >= 0)
  const submitQuote = () => createQuote.mutate({
    lines: qLines.map(l => ({ description: l.description.trim(), unit: l.unit.trim() || 'each', quantity: Number(l.quantity), unitPrice: Number(l.unitPrice) })),
    inclusions: qIncl || null, exclusions: qExcl || null, includedRevisions: qRevs === '' ? null : Number(qRevs),
  })

  const downloadDeliverable = async (d: Deliverable) => {
    try {
      const res = await apiClient.get(`/api/v1/creative/jobs/${job.id}/deliverables/${d.id}/file`, { responseType: 'blob' })
      const url = URL.createObjectURL(res.data)
      const a = document.createElement('a')
      a.href = url; a.download = d.fileName
      document.body.appendChild(a); a.click(); a.remove()
      URL.revokeObjectURL(url)
    } catch {
      setError('The file could not be downloaded')
    }
  }

  const downloadCertificate = async (proofId: string) => {
    try {
      const res = await apiClient.get(`/api/v1/creative/jobs/${job.id}/proofs/${proofId}/certificate`, { responseType: 'blob' })
      const url = URL.createObjectURL(res.data)
      const a = document.createElement('a')
      a.href = url; a.download = 'approval-certificate.pdf'
      document.body.appendChild(a); a.click(); a.remove()
      URL.revokeObjectURL(url)
    } catch {
      setError('The certificate could not be downloaded')
    }
  }

  const addDeliverable = useMutation({
    mutationFn: (body: any) => apiClient.post(`/api/v1/creative/jobs/${job.id}/deliverables`, body),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['creative-deliverables', job.id] }); qc.invalidateQueries({ queryKey: ['creative-jobs'] }); qc.invalidateQueries({ queryKey: ['creative-summary'] }); setShowAddDeliverable(false); setDelFile(''); setDelName(''); setError('') },
    onError: (e: any) => setError(e.response?.data?.message || 'Failed to add deliverable'),
  })

  const deleteJob = useMutation({
    mutationFn: () => apiClient.delete(`/api/v1/creative/jobs/${job.id}`),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['creative-jobs'] }); qc.invalidateQueries({ queryKey: ['creative-summary'] }); onBack() },
  })

  // File input handler — convert to base64
  const handleFileInput = (e: React.ChangeEvent<HTMLInputElement>, onLoad: (b64: string, name: string, type: string) => void) => {
    const file = e.target.files?.[0]
    if (!file) return
    const reader = new FileReader()
    reader.onload = () => {
      const b64 = (reader.result as string).split(',')[1]
      onLoad(b64, file.name, file.type)
    }
    reader.readAsDataURL(file)
  }

  const sc = STATUS[job.status] ?? STATUS.BRIEFING
  const overdue = isOverdue(job.dueDate, job.status)

  const ACTIONS: Record<string, { label: string; action: string; color: string; bg: string; next: string }[]> = {
    BRIEFING:          [{ label: 'Start work', action: 'START', color: 'var(--hf-warning-text)', bg: 'var(--hf-warning-soft)', next: 'IN_PROGRESS' }],
    IN_PROGRESS:       [{ label: 'Send for approval', action: 'SEND', color: 'var(--hf-info-text)', bg: 'var(--hf-info-soft)', next: 'AWAITING_APPROVAL' }],
    AWAITING_APPROVAL: [{ label: 'Mark approved', action: 'APPROVE', color: 'var(--hf-success-text-strong)', bg: 'var(--hf-success-soft-strong)', next: 'APPROVED' }, { label: 'Request revision', action: 'REVISE', color: 'var(--hf-danger-text)', bg: 'var(--hf-danger-soft)', next: 'IN_REVISION' }],
    IN_REVISION:       [{ label: 'Resume work', action: 'START', color: 'var(--hf-warning-text)', bg: 'var(--hf-warning-soft)', next: 'IN_PROGRESS' }],
    APPROVED:          [{ label: 'Mark delivered', action: 'DELIVER', color: 'var(--hf-accent-text)', bg: 'var(--hf-accent-soft)', next: 'DELIVERED' }],
    DELIVERED:         [],
  }
  const currentActions = ACTIONS[job.status] ?? []

  return (
    <div className="hf-cr-page">
      <div className="hf-cr-main">
        <JobHeader job={job} sc={sc} overdue={!!overdue} currentActions={currentActions} proofCount={(proofs as Proof[]).length} tab={tab} setTab={setTab} onAct={a => doAction.mutate(a)} busy={doAction.isPending} onUpload={() => setShowUploadProof(true)} onAddDeliverable={() => setShowAddDeliverable(true)} onDelete={() => setShowDeleteConfirm(true)} onBack={onBack} />
        {/* Body */}
        <div className="hf-cr-body">
          {error && <div style={{ marginBottom: 14, padding: '10px 14px', background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)', borderRadius: 8, fontSize: 13, color: 'var(--hf-danger-text)' }}>{error}</div>}

          {tab === 'overview' && (
            <div style={{ display: 'grid', gap: 18 }}>
              <NextStepCard job={job} proofCount={(proofs as Proof[]).length} onGo={setTab} onAct={a => doAction.mutate(a)} busy={doAction.isPending} />
                {job.description && (
                  <div style={{ marginBottom: 18 }}>
                    <div style={{ fontSize: 12, fontWeight: 700, color: 'var(--hf-text-faint)', textTransform: 'uppercase', letterSpacing: '0.06em', marginBottom: 8 }}>Description</div>
                    <div style={{ fontSize: 14, color: 'var(--hf-text-secondary)', lineHeight: 1.7, background: 'var(--hf-surface-muted)', borderRadius: 9, padding: '12px 14px' }}>{job.description}</div>
                  </div>
                )}
                {job.notes && (
                  <div>
                    <div style={{ fontSize: 12, fontWeight: 700, color: 'var(--hf-text-faint)', textTransform: 'uppercase', letterSpacing: '0.06em', marginBottom: 8 }}>Internal notes</div>
                    <div style={{ fontSize: 13, color: 'var(--hf-text-secondary)', lineHeight: 1.6, background: 'var(--hf-warning-soft)', borderRadius: 9, padding: '12px 14px', border: '1px solid var(--hf-warning-border)' }}>{job.notes}</div>
                  </div>
                )}
            </div>
          )}

          {tab === 'work' && (
            <div style={{ display: 'grid', gap: 28 }}>
              <section><SectionTitle>Plan</SectionTitle><CreativePlanPanel jobId={job.id} /></section>
              <section><SectionTitle>Scope and revisions</SectionTitle><CreativeScopePanel jobId={job.id} /></section>
              <section><SectionTitle>Brief</SectionTitle>
            <div>
              <CreativeBriefForm jobId={job.id} readOnly={['DELIVERED', 'INVOICED', 'CANCELLED'].includes(job.status)} />
              {job.brief && (
                <div style={{ fontSize: 14, color: 'var(--hf-text-secondary)', lineHeight: 1.8, background: 'var(--hf-surface-muted)', borderRadius: 10, padding: '16px 18px', border: '1px solid var(--hf-border)', whiteSpace: 'pre-wrap' as const }}>{job.brief}</div>
              )}
            </div>
              </section>
            </div>
          )}

          {tab === 'proofs' && (
            <div>
              <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginBottom: 14 }}>
                {(proofs as Proof[]).length >= 2 && (
                  <button onClick={() => setShowCompare(true)} style={btnSecondary}>
                    <Layers size={13} /> Compare Versions
                  </button>
                )}
                {!['DELIVERED','INVOICED','CANCELLED'].includes(job.status) && (
                  <button onClick={() => setShowUploadProof(true)} style={btnPrimary}>
                    <Upload size={13} /> Upload New Version
                  </button>
                )}
              </div>
              {(proofs as Proof[]).length === 0 ? (
                <div style={{ textAlign: 'center', padding: '40px', color: 'var(--hf-text-faint)', border: '1.5px dashed var(--hf-border)', borderRadius: 12 }}>
                  <Upload size={32} style={{ marginBottom: 10, opacity: 0.3 }} />
                  <div style={{ fontWeight: 600, color: 'var(--hf-text-tertiary)' }}>No proofs yet</div>
                  <div style={{ fontSize: 13, marginTop: 4 }}>Upload the first proof version to start the approval process.</div>
                </div>
              ) : (
                <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
                  {(proofs as Proof[]).map((proof) => {
                    const ps = proof.status === 'APPROVED' ? { color: 'var(--hf-success-text-strong)', bg: 'var(--hf-success-soft-strong)', label: 'Approved' }
                             : proof.status === 'REJECTED'   ? { color: 'var(--hf-danger-text)', bg: 'var(--hf-danger-soft)', label: 'Changes requested' }
                             : proof.status === 'SUPERSEDED' ? { color: 'var(--hf-text-faint)', bg: 'var(--hf-surface-muted)', label: 'Superseded' }
                             : { color: 'var(--hf-warning-text)', bg: 'var(--hf-warning-soft)', label: 'Pending review' }
                    return (
                      <div key={proof.id} style={{ border: '1px solid var(--hf-border)', borderRadius: 12, padding: '16px 18px', background: proof.status === 'APPROVED' ? 'var(--hf-success-soft)' : 'var(--hf-surface)' }}>
                        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', marginBottom: 12 }}>
                          <div>
                            <div style={{ fontWeight: 700, fontSize: 14, color: 'var(--hf-text)', marginBottom: 4 }}>
                              Version {proof.versionNumber}
                              {proof.title && <span style={{ fontWeight: 400, color: 'var(--hf-text-muted)' }}> — {proof.title}</span>}
                            </div>
                            <div style={{ fontSize: 12, color: 'var(--hf-text-faint)' }}>
                              {proof.fileName ?? 'No file'} · {fmtDate(proof.createdAt)}
                              {proof.sentAt && ` · Sent to ${proof.sentToEmail} on ${fmtDate(proof.sentAt)}`}
                            </div>
                          </div>
                          <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                            {proof.hasFile && (
                              <button onClick={() => setExpandedPreview(expandedPreview === proof.id ? null : proof.id)}
                                style={{ display: 'flex', alignItems: 'center', gap: 4, padding: '3px 9px', background: expandedPreview === proof.id ? 'var(--hf-info-soft)' : 'var(--hf-surface-sunken)', color: expandedPreview === proof.id ? 'var(--hf-info-text)' : 'var(--hf-text-muted)', border: 'none', borderRadius: 20, fontSize: 11, fontWeight: 600, cursor: 'pointer' }}>
                                <Eye size={11} /> {expandedPreview === proof.id ? 'Hide' : 'Preview'}
                              </button>
                            )}
                            <span style={{ background: ps.bg, color: ps.color, padding: '2px 9px', borderRadius: 20, fontSize: 11, fontWeight: 700 }}>{ps.label}</span>
                          </div>
                        </div>

                        {expandedPreview === proof.id && (
                          <div style={{ marginBottom: 12 }}>
                            <ProofFilePreview jobId={job.id} proofId={proof.id} fileType={proof.fileType}
                              onVideoRef={el => { videoElRef.current = el }}
                              onImageClick={(x, y) => setPendingPin({ x, y })}
                              pendingPin={pendingPin}
                              pins={proof.comments
                                .filter(c => c.anchorX != null && c.anchorY != null)
                                .map((c, i) => ({
                                  id: c.id, x: c.anchorX!, y: c.anchorY!,
                                  label: String(i + 1),
                                  color: c.authorType === 'CLIENT' ? 'var(--hf-accent-text)' : 'var(--hf-primary-text)',
                                  onClick: () => {
                                    setHighlightedCommentId(c.id)
                                    document.getElementById(`staff-comment-${c.id}`)?.scrollIntoView({ behavior: 'smooth', block: 'center' })
                                    setTimeout(() => setHighlightedCommentId(null), 2000)
                                  },
                                }))} />
                          </div>
                        )}

                        {proof.status === 'APPROVED' && (
                          <div style={{ padding: '8px 12px', background: 'var(--hf-success-soft-strong)', borderRadius: 8, marginBottom: 12, fontSize: 12, color: 'var(--hf-success-text-strong)', fontWeight: 600, display: 'flex', alignItems: 'center', gap: 6 }}>
                            <CheckCircle size={13} /> Approved by {proof.approvedByName} on {fmtDT(proof.approvedAt)}
                            <button onClick={() => downloadCertificate(proof.id)} style={{ marginLeft: 'auto', fontSize: 12, fontWeight: 700, color: 'var(--hf-success-text-strong)', background: 'none', border: 'none', cursor: 'pointer', textDecoration: 'underline' }}>
                              Download certificate
                            </button>
                          </div>
                        )}

                        {proof.rejectionReason && (
                          <div style={{ padding: '8px 12px', background: 'var(--hf-danger-soft)', borderRadius: 8, marginBottom: 12, fontSize: 12, color: 'var(--hf-danger-text)', display: 'flex', alignItems: 'flex-start', gap: 6 }}>
                            <AlertTriangle size={13} style={{ flexShrink: 0, marginTop: 1 }} /> <span><strong>Changes requested:</strong> {proof.rejectionReason}</span>
                          </div>
                        )}

                        {/* Approval link / chain */}
                        {proof.status === 'PENDING' && !proof.sentAt && proof.approvalMode === 'SINGLE' && (
                          <div style={{ marginBottom: 12 }}>
                            <div style={{ display: 'flex', gap: 8, marginBottom: 6 }}>
                              <button onClick={() => { setShowSendProof(proof.id); setSendEmail(job.clientEmail ?? ''); setError('') }}
                                style={{ display: 'flex', alignItems: 'center', gap: 5, padding: '6px 12px', background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 7, fontSize: 12, fontWeight: 600, cursor: 'pointer' }}>
                                <Send size={11} /> Send to client
                              </button>
                              <button onClick={() => navigator.clipboard.writeText(`${window.location.origin}/creative/approve/${proof.approvalToken}`)}
                                style={{ display: 'flex', alignItems: 'center', gap: 5, padding: '6px 12px', background: 'var(--hf-surface-sunken)', color: 'var(--hf-text-secondary)', border: '1px solid var(--hf-border)', borderRadius: 7, fontSize: 12, cursor: 'pointer' }}>
                                <Link2 size={11} /> Copy link
                              </button>
                            </div>
                            {/* NEW: opt-in entry point to multi-stakeholder approval —
                                everything above stays exactly as it always has for the
                                simple single-approver case. */}
                            <button onClick={() => { setShowConfigureApprovers(proof.id); setError('') }}
                              style={{ background: 'none', border: 'none', padding: 0, color: 'var(--hf-primary-text)', fontSize: 11, fontWeight: 600, cursor: 'pointer', textDecoration: 'underline' }}>
                              Need more than one approver? Configure an approval chain →
                            </button>
                          </div>
                        )}

                        {proof.status === 'PENDING' && !proof.sentAt && proof.approvalMode !== 'SINGLE' && (
                          <div style={{ marginBottom: 12 }}>
                            <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--hf-text-muted)', textTransform: 'uppercase', marginBottom: 6 }}>
                              {proof.approvalMode === 'SEQUENTIAL' ? 'Sequential' : 'Parallel'} approval chain configured
                            </div>
                            <div style={{ display: 'flex', flexDirection: 'column', gap: 4, marginBottom: 8 }}>
                              {proof.approvers.map(a => (
                                <div key={a.id} style={{ fontSize: 12, color: 'var(--hf-text-secondary)' }}>
                                  {a.approvalOrder}. {a.approverName} <span style={{ color: 'var(--hf-text-faint)' }}>({a.approverEmail})</span>
                                </div>
                              ))}
                            </div>
                            <div style={{ display: 'flex', gap: 8 }}>
                              <button onClick={() => sendProof.mutate({ proofId: proof.id, email: proof.approvers[0]?.approverEmail, message: null })}
                                disabled={sendProof.isPending}
                                style={{ display: 'flex', alignItems: 'center', gap: 5, padding: '6px 12px', background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 7, fontSize: 12, fontWeight: 600, cursor: 'pointer' }}>
                                <Send size={11} /> {sendProof.isPending ? 'Sending…' : 'Send for approval'}
                              </button>
                              <button onClick={() => { setShowConfigureApprovers(proof.id); setError('') }}
                                style={{ display: 'flex', alignItems: 'center', gap: 5, padding: '6px 12px', background: 'var(--hf-surface-sunken)', color: 'var(--hf-text-secondary)', border: '1px solid var(--hf-border)', borderRadius: 7, fontSize: 12, cursor: 'pointer' }}>
                                Edit approvers
                              </button>
                            </div>
                          </div>
                        )}

                        {proof.sentAt && proof.approvalMode !== 'SINGLE' && (
                          <div style={{ marginBottom: 12 }}>
                            <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--hf-text-muted)', textTransform: 'uppercase', marginBottom: 6 }}>
                              Approval chain ({proof.approvalMode === 'SEQUENTIAL' ? 'sequential' : 'parallel'})
                            </div>
                            <div style={{ display: 'flex', flexDirection: 'column', gap: 5 }}>
                              {proof.approvers.map(a => {
                                const badge = a.status === 'APPROVED'
                                  ? { bg: 'var(--hf-success-soft-strong)', color: 'var(--hf-success-text-strong)', label: 'Approved' }
                                  : a.status === 'REJECTED'
                                  ? { bg: 'var(--hf-danger-soft)', color: 'var(--hf-danger-text)', label: 'Rejected' }
                                  : a.sentAt
                                  ? { bg: 'var(--hf-info-soft)', color: 'var(--hf-info-text)', label: 'Awaiting review' }
                                  : { bg: 'var(--hf-surface-sunken)', color: 'var(--hf-text-faint)', label: 'Waiting for turn' }
                                return (
                                  <div key={a.id} style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '5px 10px', background: 'var(--hf-surface-muted)', borderRadius: 6 }}>
                                    <span style={{ fontSize: 12, color: 'var(--hf-text-secondary)' }}>{a.approvalOrder}. {a.approverName}</span>
                                    <span style={{ fontSize: 10, fontWeight: 700, padding: '2px 8px', borderRadius: 20, background: badge.bg, color: badge.color }}>{badge.label}</span>
                                  </div>
                                )
                              })}
                            </div>
                          </div>
                        )}

                        {/* Comments */}
                        {proof.comments.length > 0 && (
                          <div style={{ marginTop: 10 }}>
                            <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--hf-text-faint)', textTransform: 'uppercase', letterSpacing: '0.06em', marginBottom: 8 }}>Comments ({proof.comments.length})</div>
                            {proof.comments.map(c => (
                              <div key={c.id} id={`staff-comment-${c.id}`}
                                style={{ display: 'flex', gap: 8, marginBottom: 8, borderRadius: 8, transition: 'background 0.3s',
                                  background: highlightedCommentId === c.id ? 'var(--hf-warning-soft-strong)' : 'transparent', padding: highlightedCommentId === c.id ? 4 : 0 }}>
                                <div style={{ width: 24, height: 24, borderRadius: '50%', background: c.authorType === 'CLIENT' ? 'var(--hf-accent)' : 'var(--hf-primary)', display: 'flex', alignItems: 'center', justifyContent: 'center', fontSize: 10, color: 'var(--hf-text-on-solid)', fontWeight: 700, flexShrink: 0 }}>
                                  {c.authorName.charAt(0).toUpperCase()}
                                </div>
                                <div style={{ flex: 1, background: 'var(--hf-surface-muted)', borderRadius: 8, padding: '8px 12px' }}>
                                  <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 3 }}>
                                    <span style={{ fontSize: 12, fontWeight: 700, color: 'var(--hf-text)' }}>{c.authorName}</span>
                                    <span style={{ fontSize: 10, color: 'var(--hf-text-faint)' }}>{c.authorType === 'CLIENT' ? 'Client' : 'Team'} · {fmtDate(c.createdAt)}</span>
                                  </div>
                                  {c.timecodeSeconds != null && (
                                    <button
                                      onClick={() => { if (videoElRef.current) { videoElRef.current.currentTime = c.timecodeSeconds! } }}
                                      title={expandedPreview === proof.id ? 'Seek video to this moment' : 'Expand the preview above to seek'}
                                      style={{ display: 'inline-flex', alignItems: 'center', gap: 4, marginBottom: 4, marginRight: 4, padding: '1px 7px', background: 'var(--hf-info-soft)', color: 'var(--hf-info-text)', border: 'none', borderRadius: 20, fontSize: 10, fontWeight: 700, cursor: 'pointer' }}>
                                      ⏱ {formatTimecode(c.timecodeSeconds)}
                                    </button>
                                  )}
                                  {c.anchorX != null && (
                                    <span
                                      title={expandedPreview === proof.id ? 'See the pin marker on the image above' : 'Expand the preview above to see the pin'}
                                      style={{ display: 'inline-flex', alignItems: 'center', gap: 4, marginBottom: 4, padding: '1px 7px', background: 'var(--hf-accent-soft)', color: 'var(--hf-accent-text)', borderRadius: 20, fontSize: 10, fontWeight: 700 }}>
                                      📍 Pinned
                                    </span>
                                  )}
                                  <div style={{ fontSize: 13, color: 'var(--hf-text-secondary)' }}>{c.comment}</div>
                                </div>
                              </div>
                            ))}
                          </div>
                        )}

                        {/* Add team comment */}
                        {['PENDING','IN_REVISION'].includes(job.status) && proof.status === 'PENDING' && (
                          <div style={{ marginTop: 10 }}>
                            {proof.fileType?.startsWith('video/') && expandedPreview === proof.id && (
                              <label style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: 11, color: 'var(--hf-text-muted)', marginBottom: 6, cursor: 'pointer' }}>
                                <input type="checkbox" checked={tagTimecode} onChange={e => setTagTimecode(e.target.checked)} />
                                Tag to current moment in video
                              </label>
                            )}
                            {proof.fileType?.startsWith('image/') && expandedPreview === proof.id && pendingPin && (
                              <div style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: 11, color: 'var(--hf-accent-text)', fontWeight: 600, marginBottom: 6 }}>
                                📍 Will pin to that spot on the image
                                <button onClick={() => setPendingPin(null)} style={{ background: 'none', border: 'none', color: 'var(--hf-text-faint)', fontSize: 10, cursor: 'pointer', textDecoration: 'underline', fontWeight: 400 }}>
                                  Clear
                                </button>
                              </div>
                            )}
                            <div style={{ display: 'flex', gap: 8 }}>
                              <input value={newComment} onChange={e => setNewComment(e.target.value)} placeholder="Add internal note..."
                                onKeyDown={e => { if (e.key === 'Enter' && newComment.trim()) { addComment.mutate({ proofId: proof.id, comment: newComment }); }}}
                                style={{ ...inp, flex: 1, fontSize: 13 }} />
                              <button onClick={() => addComment.mutate({ proofId: proof.id, comment: newComment })} disabled={!newComment.trim()}
                                style={{ ...btnPrimary, padding: '8px 12px', opacity: !newComment.trim() ? 0.5 : 1 }}>
                                <MessageSquare size={13} />
                              </button>
                            </div>
                          </div>
                        )}
                      </div>
                    )
                  })}
                </div>
              )}
            </div>
          )}

          {tab === 'delivery' && (
            <div style={{ display: 'grid', gap: 28 }}>
              <section><SectionTitle>Deliverables</SectionTitle>
            <div>
              <div style={{ display: 'flex', justifyContent: 'flex-end', marginBottom: 14 }}>
                {['APPROVED','DELIVERED'].includes(job.status) && (
                  <button onClick={() => setShowAddDeliverable(true)} style={btnPrimary}>
                    <Package size={13} /> Add Deliverable
                  </button>
                )}
              </div>
              {(deliverables as Deliverable[]).length === 0 ? (
                <div style={{ textAlign: 'center', padding: '40px', color: 'var(--hf-text-faint)', border: '1.5px dashed var(--hf-border)', borderRadius: 12 }}>
                  <Package size={32} style={{ marginBottom: 10, opacity: 0.3 }} />
                  <div style={{ fontWeight: 600, color: 'var(--hf-text-tertiary)' }}>No deliverables yet</div>
                  <div style={{ fontSize: 13, marginTop: 4 }}>Upload final files once the proof is approved.</div>
                </div>
              ) : (
                <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
                  {(deliverables as Deliverable[]).map((d) => (
                    <div key={d.id} style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '12px 16px', border: '1px solid var(--hf-border)', borderRadius: 10, background: 'var(--hf-accent-soft)' }}>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                        <div style={{ width: 36, height: 36, borderRadius: 8, background: 'var(--hf-accent)', display: 'flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                          <FileText size={16} style={{ color: 'var(--hf-text-on-solid)' }} />
                        </div>
                        <div>
                          <div style={{ fontWeight: 700, fontSize: 13, color: 'var(--hf-text)' }}>{d.fileName}</div>
                          <div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>
                            {d.fileType ?? ''}{d.fileSize ? ` · ${Math.round(d.fileSize / 1024)}KB` : ''} · {fmtDate(d.createdAt)}
                          </div>
                          {d.notes && <div style={{ fontSize: 11, color: 'var(--hf-text-faint)', marginTop: 1 }}>{d.notes}</div>}
                        </div>
                      </div>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
                        <button onClick={() => downloadDeliverable(d)} title={`Download ${d.fileName}`}
                          style={{ fontSize: 12, fontWeight: 700, color: 'var(--hf-primary-text)', background: 'none', border: 'none', cursor: 'pointer', padding: 0 }}>
                          Download
                        </button>
                        <CheckCircle size={16} style={{ color: 'var(--hf-accent-text)' }} />
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
              </section>
              <section><SectionTitle>Delivery package</SectionTitle><CreativeDeliveryPanel jobId={job.id} /></section>
              <section><SectionTitle>Client page</SectionTitle><CreativePortalPanel jobId={job.id} /></section>
            </div>
          )}

          {tab === 'money' && (
            <div style={{ display: 'grid', gap: 28 }}>
              <section>
                <SectionTitle>Quote and invoicing</SectionTitle>
                <div style={{ marginBottom: 18, border: '1px solid var(--hf-border)', borderRadius: 10, padding: '12px 14px', background: 'var(--hf-surface)' }}>
                  <div style={{ fontSize: 12, fontWeight: 700, color: 'var(--hf-text-faint)', textTransform: 'uppercase', letterSpacing: '0.06em', marginBottom: 8 }}>Quote</div>
                  {job.quoteId ? (
                    <div style={{ fontSize: 13, color: 'var(--hf-text-secondary)', lineHeight: 1.7 }}>
                      <div><strong>{job.quoteNumber}</strong>{jobQuote?.status ? ` · ${jobQuote.status.toLowerCase()}` : ''}</div>
                      <div>Excl. VAT {fmtR(jobQuote?.subtotal ?? job.quotedAmount)}{jobQuote?.total ? ` · incl. VAT ${fmtR(jobQuote.total)}` : ''}</div>
                      {jobQuote?.includedRevisions != null && <div>{jobQuote.includedRevisions} revision round(s) included</div>}
                      {jobQuote?.inclusions && <div><strong>Included:</strong> {jobQuote.inclusions}</div>}
                      {jobQuote?.exclusions && <div><strong>Not included:</strong> {jobQuote.exclusions}</div>}
                      {jobQuote?.billedPercent != null && <div>{Number(jobQuote.billedPercent)}% invoiced · {Number(jobQuote.remainingPercent ?? 0)}% left</div>}
                      {jobQuote?.status === 'ACCEPTED' && Number(jobQuote.remainingPercent ?? 100) > 0 && (
                        <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginTop: 8, flexWrap: 'wrap' }}>
                          <input aria-label="Percent to invoice" type="number" min="1" max="100" value={depositPct} onChange={e => setDepositPct(e.target.value)} style={{ ...inp, width: 70 }} />
                          <button disabled={invoiceJob.isPending || !(Number(depositPct) > 0)} onClick={() => invoiceJob.mutate(Number(depositPct))} style={btnSecondary}>Invoice this % (deposit)</button>
                          <button disabled={invoiceJob.isPending} onClick={() => invoiceJob.mutate(null)} style={btnSecondary}>Invoice what is left</button>
                        </div>
                      )}
                      {error && <div style={{ marginTop: 6, fontSize: 12, color: 'var(--hf-danger-text)' }}>{error}</div>}
                      <div style={{ fontSize: 11, color: 'var(--hf-text-faint)', marginTop: 4 }}>Review and send the quote and invoices from Invoicing. Invoices are created as drafts.</div>
                    </div>
                  ) : job.customerId ? (
                    <button onClick={() => setShowQuote(true)} style={btnPrimary}>Create quote</button>
                  ) : (
                    <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>Link this job to a customer to quote it.</div>
                  )}
                </div>
              </section>
              <section><SectionTitle>Costing</SectionTitle><CreativeCostingPanel jobId={job.id} /></section>
            </div>
          )}
        </div>
      </div>
      <JobSummary job={job} proofCount={(proofs as Proof[]).length} />

      {/* Send Proof Modal */}
      {showSendProof && (
        <div style={{ position: 'fixed', inset: 0, background: 'rgba(15,23,42,0.6)', display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 1100, backdropFilter: 'blur(2px)' }}>
          <div style={{ background: 'var(--hf-surface)', borderRadius: 16, padding: 28, width: 440, boxShadow: '0 20px 60px rgba(0,0,0,0.22)' }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 20 }}>
              <h3 style={{ margin: 0, fontSize: 16, fontWeight: 800 }}>Send proof to client</h3>
              <button onClick={() => setShowSendProof(null)} style={{ background: 'none', border: 'none', cursor: 'pointer', color: 'var(--hf-text-faint)', display: 'flex' }}><X size={18} /></button>
            </div>
            <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
              <div><label style={lbl}>Client email *</label><input type="email" value={sendEmail} onChange={e => setSendEmail(e.target.value)} style={inp} autoFocus /></div>
              <div><label style={lbl}>Custom message (optional)</label><textarea value={sendMessage} onChange={e => setSendMessage(e.target.value)} rows={3} placeholder="Add a personal note to your client..." style={{ ...inp, resize: 'none' as const, fontFamily: 'inherit' }} /></div>
              <div style={{ padding: '10px 12px', background: 'var(--hf-info-soft)', borderRadius: 8, fontSize: 12, color: 'var(--hf-info-text)' }}>
                The client will receive a secure link to view and approve the proof. No HandyFlow account required.
              </div>
              <button onClick={() => { setShowSendProof(null); setShowConfigureApprovers(showSendProof); setError('') }}
                style={{ background: 'none', border: 'none', padding: 0, textAlign: 'left', color: 'var(--hf-primary-text)', fontSize: 11, fontWeight: 600, cursor: 'pointer', textDecoration: 'underline' }}>
                Need more than one approver instead? Configure an approval chain →
              </button>
            </div>
            {error && <div style={{ marginTop: 10, padding: '8px 12px', background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)', borderRadius: 8, fontSize: 13, color: 'var(--hf-danger-text)' }}>{error}</div>}
            <div style={{ display: 'flex', gap: 10, justifyContent: 'flex-end', marginTop: 20 }}>
              <button onClick={() => setShowSendProof(null)} style={btnSecondary}>Cancel</button>
              <button disabled={!sendEmail || sendProof.isPending}
                onClick={() => sendProof.mutate({ proofId: showSendProof, email: sendEmail, message: sendMessage || null })}
                style={{ ...btnPrimary, opacity: !sendEmail ? 0.5 : 1 }}>
                {sendProof.isPending ? 'Sending...' : <><Send size={13} /> Send proof</>}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* NEW: Configure Approval Chain Modal — the actual UI for the
          multi-stakeholder feature. Sequential vs parallel toggle, a
          dynamic list of approver name/email rows, save calls
          configureApprovers which only succeeds on a PENDING, not-yet-sent
          proof (enforced server-side too — this is just keeping the UI
          honest about when the action is available). */}
      {showConfigureApprovers && (
        <div style={{ position: 'fixed', inset: 0, background: 'rgba(15,23,42,0.6)', display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 1100, backdropFilter: 'blur(2px)' }}>
          <div style={{ background: 'var(--hf-surface)', borderRadius: 16, padding: 28, width: 520, maxHeight: '85vh', overflowY: 'auto', boxShadow: '0 20px 60px rgba(0,0,0,0.22)' }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 20 }}>
              <h3 style={{ margin: 0, fontSize: 16, fontWeight: 800 }}>Configure approval chain</h3>
              <button onClick={() => setShowConfigureApprovers(null)} style={{ background: 'none', border: 'none', cursor: 'pointer', color: 'var(--hf-text-faint)', display: 'flex' }}><X size={18} /></button>
            </div>

            <div style={{ marginBottom: 16 }}>
              <label style={lbl}>Approval mode</label>
              <div style={{ display: 'flex', gap: 8 }}>
                {(['SEQUENTIAL', 'PARALLEL'] as const).map(mode => (
                  <button key={mode} onClick={() => setApprovalModeSelect(mode)}
                    style={{
                      flex: 1, padding: '10px', borderRadius: 8, fontSize: 12, fontWeight: 700, cursor: 'pointer',
                      border: approvalModeSelect === mode ? '2px solid var(--hf-primary)' : '1px solid var(--hf-border)',
                      background: approvalModeSelect === mode ? 'var(--hf-info-soft)' : 'var(--hf-surface)',
                      color: approvalModeSelect === mode ? 'var(--hf-primary-text)' : 'var(--hf-text-muted)',
                    }}>
                    {mode === 'SEQUENTIAL' ? 'Sequential — approve in order' : 'Parallel — anyone, any order'}
                  </button>
                ))}
              </div>
              <div style={{ fontSize: 11, color: 'var(--hf-text-faint)', marginTop: 6 }}>
                {approvalModeSelect === 'SEQUENTIAL'
                  ? 'Only approver 1 is notified first — approver 2 is only emailed once approver 1 signs off, and so on.'
                  : 'All approvers are emailed at once — the proof is approved once everyone has said yes, in any order.'}
              </div>
            </div>

            <div style={{ marginBottom: 12 }}>
              <label style={lbl}>Approvers {approvalModeSelect === 'SEQUENTIAL' ? '(in order)' : ''}</label>
              <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                {approverRows.map((row, i) => (
                  <div key={i} style={{ display: 'flex', gap: 6, alignItems: 'center' }}>
                    <span style={{ fontSize: 11, color: 'var(--hf-text-faint)', width: 16, flexShrink: 0 }}>{i + 1}.</span>
                    <input placeholder="Name" value={row.approverName}
                      onChange={e => setApproverRows(rows => rows.map((r, idx) => idx === i ? { ...r, approverName: e.target.value } : r))}
                      style={{ ...inp, flex: 1 }} />
                    <input placeholder="Email" type="email" value={row.approverEmail}
                      onChange={e => setApproverRows(rows => rows.map((r, idx) => idx === i ? { ...r, approverEmail: e.target.value } : r))}
                      style={{ ...inp, flex: 1 }} />
                    {approverRows.length > 1 && (
                      <button onClick={() => setApproverRows(rows => rows.filter((_, idx) => idx !== i))}
                        style={{ background: 'none', border: 'none', color: 'var(--hf-danger-text)', cursor: 'pointer', display: 'flex', flexShrink: 0 }}>
                        <X size={14} />
                      </button>
                    )}
                  </div>
                ))}
              </div>
              <button onClick={() => setApproverRows(rows => [...rows, { approverName: '', approverEmail: '' }])}
                style={{ marginTop: 8, background: 'none', border: 'none', padding: 0, color: 'var(--hf-primary-text)', fontSize: 12, fontWeight: 600, cursor: 'pointer' }}>
                + Add another approver
              </button>
            </div>

            {error && <div style={{ marginTop: 10, padding: '8px 12px', background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)', borderRadius: 8, fontSize: 13, color: 'var(--hf-danger-text)' }}>{error}</div>}

            <div style={{ display: 'flex', gap: 10, justifyContent: 'flex-end', marginTop: 20 }}>
              <button onClick={() => setShowConfigureApprovers(null)} style={btnSecondary}>Cancel</button>
              <button
                disabled={configureApprovers.isPending || approverRows.some(r => !r.approverName.trim() || !r.approverEmail.trim())}
                onClick={() => configureApprovers.mutate({
                  proofId: showConfigureApprovers,
                  mode: approvalModeSelect,
                  approvers: approverRows.map(r => ({ approverName: r.approverName.trim(), approverEmail: r.approverEmail.trim() })),
                })}
                style={btnPrimary}>
                {configureApprovers.isPending ? 'Saving…' : 'Save approval chain'}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Upload Proof Modal */}
      {showUploadProof && (
        <div style={{ position: 'fixed', inset: 0, background: 'rgba(15,23,42,0.6)', display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 1100, backdropFilter: 'blur(2px)' }}>
          <div style={{ background: 'var(--hf-surface)', borderRadius: 16, padding: 28, width: 480, boxShadow: '0 20px 60px rgba(0,0,0,0.22)' }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 20 }}>
              <h3 style={{ margin: 0, fontSize: 16, fontWeight: 800 }}>Upload Proof</h3>
              <button onClick={() => setShowUploadProof(false)} style={{ background: 'none', border: 'none', cursor: 'pointer', color: 'var(--hf-text-faint)', display: 'flex' }}><X size={18} /></button>
            </div>
            <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
              <div>
                <label style={lbl}>Proof file *</label>
                <label style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 8, padding: '28px 20px', border: `2px dashed ${uploadFile ? 'var(--hf-accent)' : 'var(--hf-border)'}`, borderRadius: 10, cursor: 'pointer', background: uploadFile ? 'var(--hf-accent-soft)' : 'var(--hf-surface-muted)', transition: 'all 0.15s' }}>
                  <input type="file" style={{ display: 'none' }} onChange={e => handleFileInput(e, (b64, name, type) => { setUploadFile(b64); setUploadName(name); setUploadType(type) })} />
                  {uploadFile ? <><CheckCircle size={24} style={{ color: 'var(--hf-accent-text)' }} /><span style={{ fontSize: 13, color: 'var(--hf-accent-text)', fontWeight: 600 }}>{uploadName}</span></> : <><Upload size={24} style={{ color: 'var(--hf-text-faint)' }} /><span style={{ fontSize: 13, color: 'var(--hf-text-muted)' }}>Click to select file</span><span style={{ fontSize: 11, color: 'var(--hf-text-faint)' }}>Images, PDFs, videos — up to your storage plan</span></>}
                </label>
              </div>
              <div><label style={lbl}>Version title (optional)</label><input value={uploadNotes} onChange={e => setUploadNotes(e.target.value)} placeholder="e.g. Version 2 — revised colours" style={inp} /></div>
            </div>
            {error && <div style={{ marginTop: 10, padding: '8px 12px', background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)', borderRadius: 8, fontSize: 13, color: 'var(--hf-danger-text)' }}>{error}</div>}
            <div style={{ display: 'flex', gap: 10, justifyContent: 'flex-end', marginTop: 20 }}>
              <button onClick={() => setShowUploadProof(false)} style={btnSecondary}>Cancel</button>
              <button disabled={!uploadFile || uploadProof.isPending}
                onClick={() => uploadProof.mutate({ fileBase64: uploadFile, fileName: uploadName, fileType: uploadType, notes: uploadNotes || null })}
                style={{ ...btnPrimary, opacity: !uploadFile ? 0.5 : 1 }}>
                {uploadProof.isPending ? 'Uploading...' : <><Upload size={13} /> Upload proof</>}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Create Quote Modal */}
      {showQuote && (
        <div style={{ position: 'fixed', inset: 0, background: 'rgba(15,23,42,0.6)', display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 1100, backdropFilter: 'blur(2px)' }}>
          <div style={{ background: 'var(--hf-surface)', borderRadius: 16, padding: 28, width: 640, maxHeight: '90vh', overflowY: 'auto', boxShadow: '0 20px 60px rgba(0,0,0,0.22)' }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 16 }}>
              <h3 style={{ margin: 0, fontSize: 16, fontWeight: 800 }}>Create quote</h3>
              <button onClick={() => setShowQuote(false)} aria-label="Close" style={{ background: 'none', border: 'none', cursor: 'pointer', color: 'var(--hf-text-faint)', display: 'flex' }}><X size={18} /></button>
            </div>
            <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginBottom: 12 }}>Creates a draft quote in Invoicing. VAT is added there from your company's VAT settings. Nothing is sent to the client.</div>
            {qLines.map((l, i) => (
              <div key={i} style={{ display: 'grid', gridTemplateColumns: '1fr 70px 70px 100px 28px', gap: 6, marginBottom: 6 }}>
                <input aria-label="Description" placeholder="Description" value={l.description} onChange={e => setQLines(qLines.map((x, j) => j === i ? { ...x, description: e.target.value } : x))} style={inp} />
                <input aria-label="Unit" placeholder="Unit" value={l.unit} onChange={e => setQLines(qLines.map((x, j) => j === i ? { ...x, unit: e.target.value } : x))} style={inp} />
                <input aria-label="Quantity" type="number" min="0.01" step="0.01" value={l.quantity} onChange={e => setQLines(qLines.map((x, j) => j === i ? { ...x, quantity: e.target.value } : x))} style={inp} />
                <input aria-label="Unit price" type="number" min="0" step="0.01" placeholder="Price" value={l.unitPrice} onChange={e => setQLines(qLines.map((x, j) => j === i ? { ...x, unitPrice: e.target.value } : x))} style={inp} />
                <button aria-label="Remove line" disabled={qLines.length === 1} onClick={() => setQLines(qLines.filter((_, j) => j !== i))} style={{ background: 'none', border: 'none', cursor: 'pointer', color: 'var(--hf-text-faint)' }}><X size={14} /></button>
              </div>
            ))}
            <button onClick={() => setQLines([...qLines, { description: '', unit: 'each', quantity: '1', unitPrice: '' }])} style={{ ...btnSecondary, marginBottom: 14 }}>Add line</button>
            <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
              <div><label style={lbl}>What is included</label><textarea value={qIncl} onChange={e => setQIncl(e.target.value)} rows={2} placeholder="e.g. Three logo concepts, final files" style={{ ...inp, resize: 'vertical' }} /></div>
              <div><label style={lbl}>What is not included</label><textarea value={qExcl} onChange={e => setQExcl(e.target.value)} rows={2} placeholder="e.g. Printing, stock photography" style={{ ...inp, resize: 'vertical' }} /></div>
              <div><label style={lbl}>Revision rounds included</label><input type="number" min="0" max="100" value={qRevs} onChange={e => setQRevs(e.target.value)} style={{ ...inp, width: 100 }} /></div>
            </div>
            {error && <div style={{ marginTop: 10, padding: '8px 12px', background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)', borderRadius: 8, fontSize: 13, color: 'var(--hf-danger-text)' }}>{error}</div>}
            <div style={{ display: 'flex', gap: 10, justifyContent: 'flex-end', marginTop: 20 }}>
              <button onClick={() => setShowQuote(false)} style={btnSecondary}>Cancel</button>
              <button disabled={!quoteLinesValid || createQuote.isPending} onClick={submitQuote} style={{ ...btnPrimary, opacity: quoteLinesValid ? 1 : 0.5 }}>
                {createQuote.isPending ? 'Creating...' : 'Create draft quote'}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Add Deliverable Modal */}
      {showAddDeliverable && (
        <div style={{ position: 'fixed', inset: 0, background: 'rgba(15,23,42,0.6)', display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 1100, backdropFilter: 'blur(2px)' }}>
          <div style={{ background: 'var(--hf-surface)', borderRadius: 16, padding: 28, width: 480, boxShadow: '0 20px 60px rgba(0,0,0,0.22)' }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 20 }}>
              <h3 style={{ margin: 0, fontSize: 16, fontWeight: 800 }}>Add Deliverable</h3>
              <button onClick={() => setShowAddDeliverable(false)} style={{ background: 'none', border: 'none', cursor: 'pointer', color: 'var(--hf-text-faint)', display: 'flex' }}><X size={18} /></button>
            </div>
            <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
              <div>
                <label style={lbl}>Final file *</label>
                <label style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 8, padding: '28px 20px', border: `2px dashed ${delFile ? 'var(--hf-accent)' : 'var(--hf-border)'}`, borderRadius: 10, cursor: 'pointer', background: delFile ? 'var(--hf-accent-soft)' : 'var(--hf-surface-muted)' }}>
                  <input type="file" style={{ display: 'none' }} onChange={e => handleFileInput(e, (b64, name) => { setDelFile(b64); setDelName(name) })} />
                  {delFile ? <><CheckCircle size={24} style={{ color: 'var(--hf-accent-text)' }} /><span style={{ fontSize: 13, color: 'var(--hf-accent-text)', fontWeight: 600 }}>{delName}</span></> : <><Package size={24} style={{ color: 'var(--hf-text-faint)' }} /><span style={{ fontSize: 13, color: 'var(--hf-text-muted)' }}>Click to select final file</span></>}
                </label>
              </div>
              <div><label style={lbl}>Notes (optional)</label><input value={delNotes} onChange={e => setDelNotes(e.target.value)} placeholder="e.g. Final print-ready PDF" style={inp} /></div>
            </div>
            {error && <div style={{ marginTop: 10, padding: '8px 12px', background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)', borderRadius: 8, fontSize: 13, color: 'var(--hf-danger-text)' }}>{error}</div>}
            <div style={{ display: 'flex', gap: 10, justifyContent: 'flex-end', marginTop: 20 }}>
              <button onClick={() => setShowAddDeliverable(false)} style={btnSecondary}>Cancel</button>
              <button disabled={!delFile || addDeliverable.isPending}
                onClick={() => addDeliverable.mutate({ fileBase64: delFile, fileName: delName, fileType: '', fileSize: 0, notes: delNotes || null })}
                style={{ ...btnPrimary, opacity: !delFile ? 0.5 : 1 }}>
                {addDeliverable.isPending ? 'Uploading...' : <><Package size={13} /> Add deliverable</>}
              </button>
            </div>
          </div>
        </div>
      )}

      {showCompare && (
        <CompareVersionsModal jobId={job.id} proofs={proofs as Proof[]} onClose={() => setShowCompare(false)} />
      )}

      {showDeleteConfirm && (
        <ConfirmModal
          title="Delete job?"
          message={`"${job.title}" and all its proofs and comments will be permanently deleted. Deliverables will also be removed.`}
          confirmLabel="Delete job"
          danger
          onConfirm={() => deleteJob.mutate()}
          onCancel={() => setShowDeleteConfirm(false)}
        />
      )}
    </div>
  )
}

// ── Compare Versions Modal ─────────────────────────────────────────────────
// NEW: side-by-side comparison between any two proof versions. No backend
// change needed beyond the file-preview endpoint above — GET .../proofs
// already returns every version, this is purely a view over data that
// already existed.
function CompareVersionsModal({ jobId, proofs, onClose }: {
  jobId: string; proofs: Proof[]; onClose: () => void
}) {
  const sorted = [...proofs].sort((a, b) => b.versionNumber - a.versionNumber)
  const [leftId, setLeftId]   = useState(sorted[1]?.id ?? sorted[0]?.id)
  const [rightId, setRightId] = useState(sorted[0]?.id)

  const left  = proofs.find(p => p.id === leftId)
  const right = proofs.find(p => p.id === rightId)

  const columns = [
    { id: leftId, set: setLeftId, proof: left },
    { id: rightId, set: setRightId, proof: right },
  ]

  return (
    <div style={{ position: 'fixed', inset: 0, background: 'rgba(15,23,42,0.6)', display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 1200, padding: 20, backdropFilter: 'blur(2px)' }}>
      <div style={{ background: 'var(--hf-surface)', borderRadius: 16, padding: 26, width: '100%', maxWidth: 960, maxHeight: '90vh', overflowY: 'auto', boxShadow: '0 25px 80px rgba(0,0,0,0.25)' }} onClick={e => e.stopPropagation()}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 20 }}>
          <h3 style={{ margin: 0, fontSize: 16, fontWeight: 800 }}>Compare Versions</h3>
          <button onClick={onClose} style={{ background: 'none', border: 'none', cursor: 'pointer', color: 'var(--hf-text-faint)', display: 'flex' }}><X size={18} /></button>
        </div>

        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 18 }}>
          {columns.map((col, i) => (
            <div key={i}>
              <select value={col.id} onChange={e => col.set(e.target.value)} style={{ ...inp, marginBottom: 10, fontWeight: 600 }}>
                {sorted.map(p => (
                  <option key={p.id} value={p.id}>
                    Version {p.versionNumber}{p.title ? ` — ${p.title}` : ''}
                  </option>
                ))}
              </select>
              {col.proof && (
                <>
                  <div style={{ fontSize: 11, color: 'var(--hf-text-faint)', marginBottom: 10 }}>
                    {col.proof.fileName ?? 'No file'} · {fmtDate(col.proof.createdAt)}
                    {col.proof.status === 'APPROVED' && (
                      <span style={{ marginLeft: 6, color: 'var(--hf-success-text-strong)', fontWeight: 700 }}>· Approved</span>
                    )}
                  </div>
                  {col.proof.hasFile ? (
                    <ProofFilePreview jobId={jobId} proofId={col.proof.id} fileType={col.proof.fileType} maxHeight={440} />
                  ) : (
                    <div style={{ padding: 24, textAlign: 'center', color: 'var(--hf-text-faint)', fontSize: 12, border: '1px dashed var(--hf-border)', borderRadius: 8 }}>
                      No file on this version
                    </div>
                  )}
                </>
              )}
            </div>
          ))}
        </div>
      </div>
    </div>
  )
}


function CreateJobModal({ onClose, onSaved }: { onClose: () => void; onSaved: () => void }) {
  const [form, setForm] = useState({
    clientName: '', clientEmail: '', title: '', jobType: 'LOGO',
    description: '', brief: '', priority: 'NORMAL',
    dueDate: '', budget: '', quotedAmount: '', notes: '',
  })
  const [error, setError] = useState('')
  const [customer, setCustomer] = useState<Customer | null>(null)
  const f = (k: string, v: string) => setForm(p => ({ ...p, [k]: v }))
  const pickCustomer = (c: Customer | null) => {
    setCustomer(c)
    if (c) setForm(p => ({ ...p, clientName: c.name ?? p.clientName, clientEmail: c.email ?? p.clientEmail }))
  }

  const create = useMutation({
    mutationFn: () => apiClient.post('/api/v1/creative/jobs', {
      customerId: customer?.id ?? null,
      clientName: form.clientName, clientEmail: form.clientEmail || null,
      title: form.title, jobType: form.jobType,
      description: form.description || null, brief: form.brief || null,
      priority: form.priority, dueDate: form.dueDate || null,
      budget: form.budget ? parseFloat(form.budget) : null,
      quotedAmount: form.quotedAmount ? parseFloat(form.quotedAmount) : null,
      notes: form.notes || null,
    }),
    onSuccess: () => { onSaved(); onClose() },
    onError: (e: any) => setError(e.response?.data?.message || 'Failed to create job'),
  })

  return (
    <div style={{ position: 'fixed', inset: 0, background: 'rgba(15,23,42,0.6)', display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 1000, padding: 20, backdropFilter: 'blur(2px)' }}>
      <div style={{ background: 'var(--hf-surface)', borderRadius: 16, padding: 28, width: 640, maxHeight: '92vh', overflowY: 'auto', boxShadow: '0 25px 80px rgba(0,0,0,0.25)' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 22 }}>
          <div>
            <h3 style={{ margin: 0, fontSize: 17, fontWeight: 800 }}>New Creative Job</h3>
            <p style={{ margin: '3px 0 0', fontSize: 13, color: 'var(--hf-text-muted)' }}>Create a job bag to start the creative workflow</p>
          </div>
          <button onClick={onClose} style={{ background: 'none', border: 'none', cursor: 'pointer', color: 'var(--hf-text-faint)', display: 'flex' }}><X size={20} /></button>
        </div>

        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 14 }}>
          <div style={{ gridColumn: '1/-1' }}>
            <label style={lbl}>Job title *</label>
            <input autoFocus value={form.title} onChange={e => f('title', e.target.value)} placeholder="Brand identity for Acme Corp" style={inp} />
          </div>
          <CustomerPicker value={customer} onChange={pickCustomer} label="Existing customer" optional />
          <div>
            <label style={lbl}>Client name *</label>
            <input value={form.clientName} onChange={e => f('clientName', e.target.value)} placeholder="Acme Construction (Pty) Ltd" style={inp} />
          </div>
          <div>
            <label style={lbl}>Client email</label>
            <input type="email" value={form.clientEmail} onChange={e => f('clientEmail', e.target.value)} placeholder="design@client.co.za" style={inp} />
          </div>
          <div>
            <label style={lbl}>Job type *</label>
            <select value={form.jobType} onChange={e => f('jobType', e.target.value)} style={{ ...inp, background: 'var(--hf-surface)' }}>
              {JOB_TYPES.map(t => <option key={t} value={t}>{t.replace('_',' ')}</option>)}
            </select>
          </div>
          <div>
            <label style={lbl}>Priority</label>
            <select value={form.priority} onChange={e => f('priority', e.target.value)} style={{ ...inp, background: 'var(--hf-surface)' }}>
              {['LOW','NORMAL','HIGH','URGENT'].map(p => <option key={p}>{p}</option>)}
            </select>
          </div>
          <div>
            <label style={lbl}>Due date</label>
            <input type="date" value={form.dueDate} onChange={e => f('dueDate', e.target.value)} style={inp} />
          </div>
          <div>
            <label style={lbl}>Budget (R)</label>
            <input type="number" value={form.budget} onChange={e => f('budget', e.target.value)} placeholder="0.00" style={inp} />
          </div>
          <div>
            <label style={lbl}>Quoted amount (R)</label>
            <input type="number" value={form.quotedAmount} onChange={e => f('quotedAmount', e.target.value)} placeholder="0.00" style={inp} />
          </div>
          <div style={{ gridColumn: '1/-1' }}>
            <label style={lbl}>Description</label>
            <textarea value={form.description} onChange={e => f('description', e.target.value)} rows={3} placeholder="Brief overview of the project..." style={{ ...inp, resize: 'vertical' as const, fontFamily: 'inherit' }} />
          </div>
          <div style={{ gridColumn: '1/-1' }}>
            <label style={lbl}>Creative brief (detailed)</label>
            <textarea value={form.brief} onChange={e => f('brief', e.target.value)} rows={4} placeholder="Target audience, brand personality, colour references, competitors to avoid, deliverable specs..." style={{ ...inp, resize: 'vertical' as const, fontFamily: 'inherit' }} />
          </div>
          <div style={{ gridColumn: '1/-1' }}>
            <label style={lbl}>Internal notes</label>
            <input value={form.notes} onChange={e => f('notes', e.target.value)} placeholder="Budget constraints, client quirks, deadline notes..." style={inp} />
          </div>
        </div>

        {error && <div style={{ marginTop: 14, padding: '10px 14px', background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)', borderRadius: 8, fontSize: 13, color: 'var(--hf-danger-text)' }}>{error}</div>}

        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 10, marginTop: 22 }}>
          <button onClick={onClose} style={btnSecondary}>Cancel</button>
          <button onClick={() => create.mutate()} disabled={!form.title || !form.clientName || create.isPending}
            style={{ ...btnPrimary, opacity: (!form.title || !form.clientName) ? 0.5 : 1 }}>
            {create.isPending ? 'Creating...' : <><Plus size={13} /> Create job</>}
          </button>
        </div>
      </div>
    </div>
  )
}

// ── Main Page ──────────────────────────────────────────────────────────────
export function CreativePage() {
  const qc = useQueryClient()
  const { section: routeSection, jobId } = useParams<{ section?: string; jobId?: string }>()
  const navigate = useNavigate()
  const onJobs = !routeSection || routeSection === 'jobs'
  const openJob = !!jobId && onJobs
  const [view,         setView]         = useState<'grid'|'pipeline'>('grid')
  const [statusFilter, setStatusFilter] = useState('')
  const [search,       setSearch]       = useState('')
  const [typeFilter,   setTypeFilter]   = useState('')
  const [showCreate,   setShowCreate]   = useState(false)

  const { data: jobs = [], isLoading } = useQuery<Job[]>({
    queryKey: ['creative-jobs', statusFilter],
    queryFn: async () => {
      const params = new URLSearchParams({ size: '200' })
      if (statusFilter) params.set('status', statusFilter)
      const r = await apiClient.get(`/api/v1/creative/jobs?${params}`)
      const p = r.data?.data ?? r.data
      return p?.content ?? p ?? []
    },
  })

  const { data: summary } = useQuery<Summary>({
    queryKey: ['creative-summary'],
    queryFn: async () => {
      const r = await apiClient.get('/api/v1/creative/summary')
      return r.data?.data ?? r.data
    },
    refetchInterval: 30_000,
  })

  const { data: openedJob, isLoading: jobLoading, isError: jobMissing } = useQuery<Job>({
    queryKey: ['creative-job', jobId],
    enabled: openJob,
    retry: false,
    queryFn: async () => {
      const r = await apiClient.get(`/api/v1/creative/jobs/${jobId}`)
      return r.data?.data ?? r.data
    },
  })
  const refreshJob = () => {
    qc.invalidateQueries({ queryKey: ['creative-job', jobId] })
    qc.invalidateQueries({ queryKey: ['creative-jobs'] })
  }
  const backToJobs = () => navigate('/creative/jobs')

  const filtered = (jobs as Job[]).filter(j => {
    if (search && !j.title.toLowerCase().includes(search.toLowerCase()) &&
        !j.clientName.toLowerCase().includes(search.toLowerCase())) return false
    if (typeFilter && j.jobType !== typeFilter) return false
    return true
  })

  const kpis = [
    { label: 'Briefing',          value: summary?.briefingCount ?? 0,          color: 'var(--hf-violet-text)', bg: 'var(--hf-violet-soft)' },
    { label: 'In Progress',        value: summary?.inProgressCount ?? 0,        color: 'var(--hf-warning-text)', bg: 'var(--hf-warning-soft)' },
    { label: 'Awaiting Approval',  value: summary?.awaitingApprovalCount ?? 0,  color: 'var(--hf-info-text)', bg: 'var(--hf-info-soft)' },
    { label: 'In Revision',        value: summary?.inRevisionCount ?? 0,        color: 'var(--hf-danger-text)', bg: 'var(--hf-danger-soft)' },
    { label: 'Approved',           value: summary?.approvedCount ?? 0,          color: 'var(--hf-success-text-strong)', bg: 'var(--hf-success-soft-strong)' },
    { label: 'Delivered',          value: summary?.deliveredCount ?? 0,         color: 'var(--hf-accent-text)', bg: 'var(--hf-accent-soft)' },
    { label: 'Overdue',            value: summary?.overdueCount ?? 0,           color: summary?.overdueCount ? 'var(--hf-danger-text)' : 'var(--hf-text-faint)', bg: summary?.overdueCount ? 'var(--hf-danger-soft)' : 'var(--hf-surface-muted)' },
  ]

  return (
    <SectionedModulePage config={CREATIVE_SECTIONS}
      subtitle="Design briefs · Proof approvals · Client sign-off portal · Deliverables"
      detail={openJob ? { label: openedJob?.title ?? 'Job', subtitle: openedJob ? `${openedJob.clientName} · ${openedJob.jobType.replace('_', ' ')}` : undefined } : undefined}
      action={!onJobs || openJob ? undefined : (
        <button onClick={() => setShowCreate(true)} style={btnPrimary}><Plus size={14} /> New Job</button>
      )}
      banner={!onJobs || openJob ? undefined : (
        <>
          {/* KPI strip */}
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(7, 1fr)', gap: 10, marginBottom: 22 }}>
            {kpis.map(k => (
              <div key={k.label} onClick={() => setStatusFilter(statusFilter === k.label.toUpperCase().replace(/ /g,'_') ? '' : k.label.toUpperCase().replace(/ /g,'_'))}
                style={{ background: k.bg, border: `1px solid transparent`, borderRadius: 10, padding: '12px 14px', cursor: 'pointer', transition: 'all 0.15s' }}>
                <div style={{ fontSize: 22, fontWeight: 800, color: k.color }}>{k.value}</div>
                <div style={{ fontSize: 10, color: k.color, opacity: 0.8, marginTop: 2 }}>{k.label}</div>
              </div>
            ))}
          </div>
        </>
      )}
      render={id => {
        switch (id) {
          case 'jobs':
            if (openJob) {
              if (jobLoading) return <div style={{ textAlign: 'center', padding: 48, color: 'var(--hf-text-faint)' }}>Loading job...</div>
              if (jobMissing || !openedJob) return (
                <div style={{ textAlign: 'center', padding: '48px 20px' }}>
                  <div style={{ fontWeight: 700, color: 'var(--hf-text-tertiary)', fontSize: 16, marginBottom: 6 }}>This job could not be found</div>
                  <div style={{ fontSize: 13, color: 'var(--hf-text-faint)', marginBottom: 18 }}>It may have been deleted.</div>
                  <button onClick={backToJobs} style={btnSecondary}>Back to all jobs</button>
                </div>
              )
              return <JobDetailView key={openedJob.id} job={openedJob} onBack={backToJobs} onRefresh={refreshJob} />
            }
            return (
            <>
              {/* Toolbar */}
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 20, flexWrap: 'wrap', gap: 10 }}>
                <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'center' }}>
                  <div style={{ position: 'relative' as const }}>
                    <Search size={13} style={{ position: 'absolute' as const, left: 9, top: '50%', transform: 'translateY(-50%)', color: 'var(--hf-text-faint)' }} />
                    <input value={search} onChange={e => setSearch(e.target.value)} placeholder="Search jobs..."
                      style={{ paddingLeft: 28, padding: '7px 10px 7px 28px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, outline: 'none', width: 200 }} />
                  </div>
                  <select value={statusFilter} onChange={e => setStatusFilter(e.target.value)}
                    style={{ padding: '7px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, outline: 'none', background: 'var(--hf-surface)' }}>
                    <option value="">All statuses</option>
                    {Object.entries(STATUS).map(([k, v]) => <option key={k} value={k}>{v.label}</option>)}
                  </select>
                  <select value={typeFilter} onChange={e => setTypeFilter(e.target.value)}
                    style={{ padding: '7px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, outline: 'none', background: 'var(--hf-surface)' }}>
                    <option value="">All types</option>
                    {JOB_TYPES.map(t => <option key={t} value={t}>{t.replace('_',' ')}</option>)}
                  </select>
                  {(search || statusFilter || typeFilter) && (
                    <button onClick={() => { setSearch(''); setStatusFilter(''); setTypeFilter('') }}
                      style={{ display: 'flex', alignItems: 'center', gap: 4, padding: '7px 10px', border: '1px solid var(--hf-border)', borderRadius: 8, fontSize: 12, background: 'var(--hf-surface-muted)', color: 'var(--hf-text-muted)', cursor: 'pointer' }}>
                      <X size={11} /> Clear
                    </button>
                  )}
                </div>
                <div style={{ display: 'flex', gap: 4 }}>
                  {(['grid','pipeline'] as const).map(v => (
                    <button key={v} onClick={() => setView(v)}
                      style={{ padding: '6px 14px', borderRadius: 7, border: '1.5px solid var(--hf-border)', background: view === v ? 'var(--hf-primary)' : 'var(--hf-surface)', color: view === v ? 'var(--hf-text-on-solid)' : 'var(--hf-text-muted)', fontSize: 12, fontWeight: 600, cursor: 'pointer', textTransform: 'capitalize' }}>
                      {v}
                    </button>
                  ))}
                </div>
              </div>

              {isLoading ? (
                <div style={{ textAlign: 'center', padding: 48, color: 'var(--hf-text-faint)' }}>Loading jobs...</div>
              ) : filtered.length === 0 ? (
                <div style={{ textAlign: 'center', padding: '60px 20px' }}>
                  <Palette size={40} style={{ marginBottom: 12, color: 'var(--hf-text-disabled)' }} />
                  <div style={{ fontWeight: 700, color: 'var(--hf-text-tertiary)', fontSize: 16, marginBottom: 6 }}>No creative jobs yet</div>
                  <div style={{ fontSize: 13, color: 'var(--hf-text-faint)', marginBottom: 20 }}>Create your first job bag to start the design workflow.</div>
                  <button onClick={() => setShowCreate(true)} style={btnPrimary}><Plus size={14} /> Create first job</button>
                </div>
              ) : view === 'grid' ? (
                <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(300px, 1fr))', gap: 16 }}>
                  {filtered.map(job => {
                    const cfg  = STATUS[job.status] ?? STATUS.BRIEFING
                    const Icon = TYPE_ICON[job.jobType] ?? Palette
                    const overdue = isOverdue(job.dueDate, job.status)
                    return (
                      <div key={job.id} onClick={() => navigate(`/creative/jobs/${job.id}`)}
                        style={{ border: `1px solid ${overdue ? 'var(--hf-danger-border)' : 'var(--hf-border)'}`, borderLeft: `3px solid ${cfg.dot}`, borderRadius: 12, padding: '18px 20px', cursor: 'pointer', background: 'var(--hf-surface)', transition: 'box-shadow 0.15s' }}
                        onMouseEnter={e => (e.currentTarget as HTMLElement).style.boxShadow = '0 4px 16px rgba(0,0,0,0.08)'}
                        onMouseLeave={e => (e.currentTarget as HTMLElement).style.boxShadow = 'none'}>
                        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', marginBottom: 12 }}>
                          <div style={{ width: 38, height: 38, borderRadius: 9, background: cfg.bg, display: 'flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                            <Icon size={18} style={{ color: cfg.color }} />
                          </div>
                          <div style={{ display: 'flex', gap: 5, alignItems: 'center' }}>
                            {overdue && <AlertTriangle size={12} style={{ color: 'var(--hf-danger-text)' }} />}
                            <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4, background: cfg.bg, color: cfg.color, border: `1px solid ${cfg.border}`, padding: '1px 8px', borderRadius: 20, fontSize: 10, fontWeight: 700 }}>
                              <span style={{ width: 4, height: 4, borderRadius: '50%', background: cfg.dot }} />{cfg.label}
                            </span>
                          </div>
                        </div>
                        <div style={{ fontWeight: 700, fontSize: 14, color: 'var(--hf-text)', marginBottom: 4 }}>{job.title}</div>
                        <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginBottom: 10 }}>
                          {job.clientName} · {job.jobType.replace('_',' ')}
                        </div>
                        {job.description && (
                          <div style={{ fontSize: 12, color: 'var(--hf-text-faint)', lineHeight: 1.4, marginBottom: 10, display: '-webkit-box', WebkitLineClamp: 2, WebkitBoxOrient: 'vertical', overflow: 'hidden' } as any}>
                            {job.description}
                          </div>
                        )}
                        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 11, color: 'var(--hf-text-faint)' }}>
                          <div style={{ display: 'flex', gap: 10 }}>
                            {job.proofCount > 0 && <span style={{ display: 'flex', alignItems: 'center', gap: 3 }}><Eye size={10} />{job.proofCount} proofs</span>}
                            {job.deliverableCount > 0 && <span style={{ display: 'flex', alignItems: 'center', gap: 3, color: 'var(--hf-accent-text)' }}><Package size={10} />{job.deliverableCount} files</span>}
                          </div>
                          {job.dueDate && <span style={{ color: overdue ? 'var(--hf-danger-text)' : 'var(--hf-text-faint)', fontWeight: overdue ? 700 : 400 }}>Due {fmtDate(job.dueDate)}</span>}
                        </div>
                        {job.quotedAmount && (
                          <div style={{ marginTop: 8, fontSize: 12, fontWeight: 700, color: 'var(--hf-accent-text)' }}>{fmtR(job.quotedAmount)}</div>
                        )}
                      </div>
                    )
                  })}
                </div>
              ) : (
                // Pipeline view
                <div style={{ display: 'flex', gap: 14, overflowX: 'auto', paddingBottom: 16, alignItems: 'flex-start' }}>
                  {PIPELINE_STATUSES.map(status => {
                    const cfg  = STATUS[status]
                    const col  = filtered.filter(j => j.status === status)
                    return (
                      <div key={status} style={{ minWidth: 260, maxWidth: 260, flexShrink: 0 }}>
                        <div style={{ display: 'flex', alignItems: 'center', gap: 7, marginBottom: 10, padding: '0 2px' }}>
                          <div style={{ width: 8, height: 8, borderRadius: '50%', background: cfg.dot }} />
                          <span style={{ fontSize: 12, fontWeight: 700, color: 'var(--hf-text-secondary)' }}>{cfg.label}</span>
                          <span style={{ background: 'var(--hf-surface-sunken)', color: 'var(--hf-text-muted)', borderRadius: 20, padding: '1px 7px', fontSize: 11, fontWeight: 700 }}>{col.length}</span>
                        </div>
                        <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                          {col.map(job => (
                            <div key={job.id} onClick={() => navigate(`/creative/jobs/${job.id}`)}
                              style={{ border: '1px solid var(--hf-border)', borderRadius: 9, padding: '12px 14px', cursor: 'pointer', background: 'var(--hf-surface)', transition: 'box-shadow 0.15s' }}
                              onMouseEnter={e => (e.currentTarget as HTMLElement).style.boxShadow = '0 4px 12px rgba(0,0,0,0.08)'}
                              onMouseLeave={e => (e.currentTarget as HTMLElement).style.boxShadow = 'none'}>
                              <div style={{ fontWeight: 700, fontSize: 13, color: 'var(--hf-text)', marginBottom: 3 }}>{job.title}</div>
                              <div style={{ fontSize: 11, color: 'var(--hf-text-faint)', marginBottom: 6 }}>{job.clientName}</div>
                              <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 11 }}>
                                <span style={{ color: 'var(--hf-text-muted)' }}>{job.jobType.replace('_',' ')}</span>
                                {isOverdue(job.dueDate, job.status) && <span style={{ color: 'var(--hf-danger-text)', fontWeight: 700 }}>Overdue</span>}
                                {job.quotedAmount ? <span style={{ color: 'var(--hf-accent-text)', fontWeight: 600 }}>{fmtR(job.quotedAmount)}</span> : null}
                              </div>
                            </div>
                          ))}
                          {col.length === 0 && (
                            <div style={{ padding: '20px', textAlign: 'center', fontSize: 12, color: 'var(--hf-text-disabled)', border: '1.5px dashed var(--hf-border)', borderRadius: 9 }}>No jobs</div>
                          )}
                        </div>
                      </div>
                    )
                  })}
                </div>
              )}
            </>
            )
          case 'enquiries': return (
            <CreativeEnquiriesPanel onJobCreated={() => { qc.invalidateQueries({ queryKey: ['creative-jobs'] }); qc.invalidateQueries({ queryKey: ['creative-summary'] }) }} />
          )
          case 'assets': return <CreativeAssetsPanel />
          case 'workload': return <CreativeWorkloadPanel />
          case 'overview': return <CreativeOverviewPanel />
          case 'retainers': return <CreativeRetainersPanel />
          case 'reports': return <CreativeReportsPanel />
          default: return null
        }
      }}>
      {showCreate && (
        <CreateJobModal onClose={() => setShowCreate(false)}
          onSaved={() => { qc.invalidateQueries({ queryKey: ['creative-jobs'] }); qc.invalidateQueries({ queryKey: ['creative-summary'] }) }} />
      )}
    </SectionedModulePage>
  )
}
