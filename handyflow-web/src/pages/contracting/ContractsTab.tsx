// src/pages/contracting/ContractsTab.tsx
//
// Enhancements over original:
//  • Resend signing link (POST /contracts/{id}/parties/{partyId}/resend)
//  • Contract body preview panel (GET /contracts/{id} returns body field)
//  • Comments thread per contract — view + post comments/amendment requests
//  • Amendment request badge shown on contract row
//  • Correct API unwrap for ContractSummaryResponse (list) vs ContractResponse (detail)
//  • servedByName / staffName wired from TenantContext (no longer hardcoded "Cashier")
//  • Dev OTP auto-fill from GET /dev/otp/{partyId} with amber banner
//  • OTP expiry countdown on party row
//  • Signature canvas for drawn signature
//  • Status filter uses correct backend values
//  • All mutations use ?queryKey invalidation correctly
//  • Send for Signing blocked with friendly message if no parties added
//  • Transaction-level discount field on create form
//  • Contract body rendered as HTML in detail view (not raw tags)

import { sanitizeHtml } from './sanitizeHtml'
import { useState, useRef, useEffect } from 'react'
import { useSearchParams } from 'react-router-dom'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import {
  Plus, X, Download, Send, CheckCircle, Clock, User,
  AlertTriangle, ChevronDown, FileText, PenLine, Search,
  Calendar, MessageSquare, RefreshCw, Eye, EyeOff, LayoutList, LayoutGrid, ArrowUpDown,
} from 'lucide-react'
import { unwrap, fmtR, apiError, type ContractRow, type ContractParty, type ContractComment, type ContractTemplateRow, type SignIcon } from './contractingApi'
import { ContractWizard } from './ContractWizard'
import { WorkspaceHeader } from './WorkspaceHeader'
import { ContractApprovalsPanel } from './ContractApprovalsPanel'
import { WithdrawModal } from './WithdrawModal'
import { withdrawAvailability, canReviseWithdrawn } from './contractWithdraw'
import { approvalState, listOf, type Approval, type PolicyRow } from './approvalsShared'
import type { WorkspaceTab } from './contractWorkspace'
import { ContractSharingSection } from './ContractSharingSection'
import { ContractConfidentialitySection } from './ContractConfidentialitySection'
import { ContractEmailsSection } from './ContractEmailsSection'
import { hiddenWorkspaceTabs, useOffFeatures } from './contractFeatures'
import { ContractRedlineSection } from './ContractRedlineSection'
import { ContractRiskSection } from './ContractRiskSection'
import { ContractNegotiationSection } from './ContractNegotiationSection'
import { linkStatus, LINK_TONE_COLOR } from './signingLink'
import { nextSigningOrder, partyBlocker, orderNote } from './partyRules'
import { usePermissions } from '../../hooks/usePermission'
import { VIEWS, isViewKey, applyRegister, viewCounts, toCsv, daysToEnd, type ViewKey, type Sort, type SortKey } from './contractRegister'

// ─── Constants ────────────────────────────────────────────────────────────────

const fmtDate = (d: string | null | undefined) =>
  d ? new Date(d).toLocaleDateString('en-ZA', { day: 'numeric', month: 'short', year: 'numeric' }) : '—'
const fmtDT = (d: string | null | undefined) =>
  d ? new Date(d).toLocaleString('en-ZA', { dateStyle: 'medium', timeStyle: 'short' }) : '—'

const STATUS_CFG: Record<string, { color: string; bg: string; border: string; label: string }> = {
  DRAFT:        { color: 'var(--hf-text-muted)', bg: 'var(--hf-surface-muted)', border: 'var(--hf-border)', label: 'Draft'         },
  UNDER_REVIEW: { color: 'var(--hf-warning-text)', bg: 'var(--hf-warning-soft)', border: 'var(--hf-warning-border)', label: 'Under Review'  },
  SENT:         { color: 'var(--hf-info-text)', bg: 'var(--hf-info-soft)', border: 'var(--hf-info-border)', label: 'Pending Sign'  },
  SIGNED:       { color: 'var(--hf-success-text-strong)', bg: 'var(--hf-success-soft-strong)', border: 'var(--hf-success-border)', label: 'Signed'        },
  WITHDRAWN:    { color: 'var(--hf-warning-text)', bg: 'var(--hf-warning-soft)', border: 'var(--hf-warning-border)', label: 'Withdrawn'     },
  DECLINED:     { color: 'var(--hf-danger-text)', bg: 'var(--hf-danger-soft)', border: 'var(--hf-danger-border)', label: 'Declined'      },
  TERMINATED:   { color: 'var(--hf-danger-text)', bg: 'var(--hf-danger-soft)', border: 'var(--hf-danger-border)', label: 'Terminated'    },
  EXPIRED:      { color: 'var(--hf-text-faint)', bg: 'var(--hf-surface-sunken)', border: 'var(--hf-border)', label: 'Expired'       },
}

const SIGN_CFG: Record<string, { color: string; Icon: SignIcon }> = {
  PENDING:  { color: 'var(--hf-warning-text)', Icon: Clock          },
  SENT:     { color: 'var(--hf-info-text)', Icon: Send            },
  SIGNED:   { color: 'var(--hf-success-text-strong)', Icon: CheckCircle     },
  DECLINED: { color: 'var(--hf-danger-text)', Icon: AlertTriangle   },
}

const CONTRACT_TYPES = [
  { value: 'SERVICE_AGREEMENT', label: 'Service Agreement'   },
  { value: 'NDA',               label: 'Non-Disclosure Agreement' },
  { value: 'EMPLOYMENT',        label: 'Employment Contract'  },
  { value: 'JOINT_VENTURE',     label: 'Joint Venture'        },
  { value: 'EQUIPMENT_HIRE',    label: 'Equipment Hire'       },
  { value: 'LEASE',             label: 'Lease Agreement'      },
  { value: 'SUPPLY',            label: 'Supply Agreement'     },
  { value: 'SUBCONTRACTOR',     label: 'Subcontractor'        },
  { value: 'SERVICE_LEVEL',     label: 'Service Level Agreement' },
  { value: 'CONSULTING',        label: 'Consulting Agreement' },
  { value: 'RETAINER',          label: 'Retainer Agreement'   },
  { value: 'ACKNOWLEDGMENT_OF_DEBT', label: 'Acknowledgment of Debt' },
  { value: 'OTHER',             label: 'Other'                },
]

// ─── Shared styles ────────────────────────────────────────────────────────────

const inp: React.CSSProperties = {
  width: '100%', padding: '9px 12px',
  border: '1.5px solid var(--hf-border)', borderRadius: 8,
  fontSize: 13, boxSizing: 'border-box', background: 'var(--hf-surface)', outline: 'none',
}
const lbl: React.CSSProperties = {
  display: 'block', fontSize: 12,
  fontWeight: 600, color: 'var(--hf-text-secondary)', marginBottom: 4,
}
const btnP = (bg = 'var(--hf-primary)'): React.CSSProperties => ({
  display: 'flex', alignItems: 'center', gap: 6,
  background: bg, color: 'var(--hf-text-on-solid)', border: 'none',
  borderRadius: 8, padding: '9px 16px',
  fontSize: 13, fontWeight: 600, cursor: 'pointer',
})
const btnS: React.CSSProperties = {
  display: 'flex', alignItems: 'center', gap: 6,
  background: 'var(--hf-surface-muted)', color: 'var(--hf-text-secondary)',
  border: '1px solid var(--hf-border)', borderRadius: 8,
  padding: '9px 14px', fontSize: 13, cursor: 'pointer',
}
const btnC: React.CSSProperties = {
  padding: '9px 16px', border: '1px solid var(--hf-border)',
  borderRadius: 8, background: 'var(--hf-surface)',
  fontSize: 13, cursor: 'pointer', color: 'var(--hf-text-secondary)',
}
const MODAL: React.CSSProperties = {
  position: 'fixed', inset: 0,
  background: 'rgba(15,23,42,0.5)',
  display: 'flex', alignItems: 'center', justifyContent: 'center',
  zIndex: 1000,
}
const mBox = (w = 480): React.CSSProperties => ({
  background: 'var(--hf-surface)', borderRadius: 16,
  padding: 28, width: w,
  maxHeight: '90vh', overflowY: 'auto',
  boxShadow: '0 20px 60px rgba(0,0,0,0.18)',
})

const ErrBox = ({ msg }: { msg: string }) =>
  msg ? (
    <div style={{ marginTop: 12, padding: '9px 12px', background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)', borderRadius: 8, fontSize: 13, color: 'var(--hf-danger-text)' }}>
      {msg}
    </div>
  ) : null

// NEW: shared by humanizeActionError (below) and the edit modal — both
// need the raw {{token}} names still present in some text, just for
// different purposes (formatting a message vs. building edit-form
// fields), so the extraction itself lives in one place.
const extractPlaceholderTokens = (text: string): string[] =>
  Array.from((text ?? '').matchAll(/\{\{([^}]+)\}\}/g))
    .map(m => m[1].split('|')[0].trim())

// NEW: the backend's "Contract has unresolved variables: {{hirer_name}},
// {{equipment_description}}, ..." message is accurate but shows raw
// double-brace placeholder syntax straight to whoever's using the app —
// not something a non-technical user should have to parse. This extracts
// the {{token}} names and rebuilds a plain-English sentence instead.
// Anything that isn't this specific error shape passes through unchanged.
const humanizeActionError = (msg: string): string => {
  if (!msg || !msg.includes('{{')) return msg
  const fields = extractPlaceholderTokens(msg)
    .map(f => f.replace(/_/g, ' '))
    .map(f => f.replace(/\b\w/g, c => c.toUpperCase()))
  if (fields.length === 0) return msg
  return `This contract still has unfilled placeholders: ${fields.join(', ')}. Fill these in before it can be sent for signing.`
}

// ─── Signature canvas ─────────────────────────────────────────────────────────

function SignatureCanvas({ onCapture }: { onCapture: (data: string | null) => void }) {
  const canvasRef = useRef<HTMLCanvasElement>(null)
  const drawing   = useRef(false)
  const [has, setHas] = useState(false)

  const start = (e: React.MouseEvent<HTMLCanvasElement>) => {
    drawing.current = true
    const ctx = canvasRef.current!.getContext('2d')!
    const r   = canvasRef.current!.getBoundingClientRect()
    ctx.beginPath()
    ctx.moveTo(e.clientX - r.left, e.clientY - r.top)
  }
  const move = (e: React.MouseEvent<HTMLCanvasElement>) => {
    if (!drawing.current) return
    const ctx = canvasRef.current!.getContext('2d')!
    const r   = canvasRef.current!.getBoundingClientRect()
    ctx.lineTo(e.clientX - r.left, e.clientY - r.top)
    // Canvas: needs a literal colour, and the drawn signature is saved as an image,
    // so it must not follow the theme.
    ctx.strokeStyle = '#1B3A6B'; ctx.lineWidth = 2
    ctx.lineCap = 'round'; ctx.lineJoin = 'round'
    ctx.stroke()
    setHas(true)
  }
  const end = () => {
    drawing.current = false
    if (has && canvasRef.current) onCapture(canvasRef.current.toDataURL())
  }
  const clear = () => {
    canvasRef.current!.getContext('2d')!.clearRect(0, 0, 440, 100)
    setHas(false)
    onCapture(null)
  }

  return (
    <div>
      <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginBottom: 5 }}>
        Draw your signature below (optional — the one-time code is what confirms who is signing)
      </div>
      <div style={{ border: '1.5px solid var(--hf-border)', borderRadius: 8, background: 'var(--hf-surface-muted)', position: 'relative' }}>
        <canvas ref={canvasRef} width={440} height={100}
          onMouseDown={start} onMouseMove={move}
          onMouseUp={end} onMouseLeave={end}
          style={{ display: 'block', cursor: 'crosshair', borderRadius: 8 }} />
        {has && (
          <button onClick={clear} style={{ position: 'absolute', top: 6, right: 8, background: 'none', border: 'none', fontSize: 11, color: 'var(--hf-text-faint)', cursor: 'pointer' }}>
            Clear
          </button>
        )}
      </div>
    </div>
  )
}

// ─── Section wrapper for create modal ────────────────────────────────────────

function Sect({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <div style={{ marginBottom: 20 }}>
      <div style={{ fontSize: 10, fontWeight: 700, color: 'var(--hf-text-faint)', textTransform: 'uppercase', letterSpacing: '0.07em', marginBottom: 12, paddingBottom: 8, borderBottom: '1px solid var(--hf-border-subtle)' }}>
        {title}
      </div>
      {children}
    </div>
  )
}

// ═══════════════════════════════════════════════════════════════════════════════
// ContractsTab
// ═══════════════════════════════════════════════════════════════════════════════

export default function ContractsTab() {
  const qc = useQueryClient()
  // Mirrors the server's @PreAuthorize so buttons that would be refused are not shown (the server still enforces).
  const canManage    = usePermissions(['CONTRACTS_MANAGE'], 'any')
  const offFeatures  = useOffFeatures(true)
  const canTerminate = usePermissions(['CONTRACTS_ADMIN'], 'any')
  const canSign       = usePermissions(['CONTRACTS_SIGN', 'CONTRACTS_MANAGE'], 'any')

  // ── UI state ─────────────────────────────────────────────────────────────────
  // The register's view lives in the address (?view=expiring) so a dashboard figure can open exactly those contracts and the link can be shared.
  const [params, setParams] = useSearchParams()
  const viewParam = params.get('view')
  const view: ViewKey = isViewKey(viewParam) ? viewParam : 'all'
  const setView = (v: ViewKey) => setParams(prev => { const n = new URLSearchParams(prev); if (v === 'all') n.delete('view'); else n.set('view', v); return n }, { replace: true })
  const [typeFilter, setTypeFilter] = useState('')
  const [sort, setSort] = useState<Sort>({ key: 'end', dir: 'asc' })
  const [layout, setLayout] = useState<'table' | 'cards'>('table')
  const [search,       setSearch]       = useState('')
  const [expanded,     setExpanded]     = useState<string | null>(null)
  const [tabState, setTabState] = useState<{ id: string; tab: WorkspaceTab }>({ id: '', tab: 'overview' })
  const [showBodyId,   setShowBodyId]   = useState<string | null>(null)
  const [showCreate,   setShowCreate]   = useState(false)
  const [showParty,    setShowParty]    = useState<string | null>(null)
  const [editPartyId,  setEditPartyId]  = useState<string | null>(null)
  const [showTerminate,setShowTerminate]= useState<string | null>(null)
  // NEW: drives the edit modal for filling in remaining {{variables}} and
  // other peripheral fields on a DRAFT/UNDER_REVIEW contract.
  const [showEditContract, setShowEditContract] = useState<string | null>(null)
  const [editForm, setEditForm] = useState({
    valueAmount: '', startDate: '', endDate: '',
    autoRenew: false, renewalNoticeDays: '30', notes: '',
    variables: {} as Record<string, string>,
  })
  const ef = (k: string, v: string | boolean | Record<string, string>) => setEditForm(p => ({ ...p, [k]: v }))
  const [showOtp,      setShowOtp]      = useState<{ contractId: string; partyId: string; name: string; isResend: boolean } | null>(null)
  const [showSign,     setShowSign]     = useState<{ contractId: string; partyId: string } | null>(null)
  const [showComments, setShowComments] = useState<string | null>(null)
  const [signatureData,setSignatureData]= useState<string | null>(null)
  const [otpCode,      setOtpCode]      = useState('')
  const [devOtp,       setDevOtp]       = useState(false)
  const [terminateReason, setTerminateReason] = useState('')
  const [showWithdraw, setShowWithdraw] = useState<string | null>(null)
  const [commentText,  setCommentText]  = useState('')
  const [isAmendment,  setIsAmendment]  = useState(false)
  const [clauseRef,    setClauseRef]    = useState('')
  const [error,        setError]        = useState('')
  const [partyForm, setPartyForm] = useState({
    partyType: 'INDIVIDUAL', partyRole: 'COUNTERPARTY',
    fullName: '', email: '', phone: '', companyName: '',
    idNumber: '', signingOrder: '1',
  })
  const spf = (k: string, v: string) => setPartyForm(p => ({ ...p, [k]: v }))

  // ── Queries ──────────────────────────────────────────────────────────────────

  // What is typed also goes to the server (after a short pause), so a search finds contracts older than the 100 most recent.
  const [typedSearch, setTypedSearch] = useState('')
  useEffect(() => {
    const t = window.setTimeout(() => setTypedSearch(search.trim().length >= 2 ? search.trim() : ''), 350)
    return () => window.clearTimeout(t)
  }, [search])
  const { data: contracts = [], isLoading } = useQuery<ContractRow[]>({
    queryKey: ['contracts', 'register', typedSearch],
    placeholderData: prev => prev,
    queryFn: async () => unwrap<ContractRow>(await apiClient.get(`/api/v1/contracts?size=100${typedSearch ? `&search=${encodeURIComponent(typedSearch)}` : ''}`)),
  })

  const { data: contractDetail } = useQuery<ContractRow>({
    queryKey: ['contract-detail', expanded],
    queryFn: async () => {
      const r = await apiClient.get(`/api/v1/contracts/${expanded}`)
      return r.data?.data ?? r.data
    },
    enabled: !!expanded,
    staleTime: 10_000,
  })

  // Approvals feed the workspace's next-required-action; same cache keys as the Approvals screen.
  const { data: approvalList = [] } = useQuery<Approval[]>({
    queryKey: ['contract-approvals', 'list'],
    queryFn: async () => listOf(await apiClient.get('/api/v1/contracts/approvals')),
    enabled: !!expanded,
  })
  const { data: approvalPolicy = [] } = useQuery<PolicyRow[]>({
    queryKey: ['contract-approvals', 'policy'],
    queryFn: async () => listOf(await apiClient.get('/api/v1/contracts/approvals/policy')),
    enabled: !!expanded,
  })

  // Signing in person for a party can be put behind a second person's approval (off unless the tenant switches it on).
  const signGate = (partyId: string) => ({
    required: approvalPolicy.find(p => p.action === 'SIGN_ON_BEHALF')?.required ?? false,
    state: approvalState(approvalList, 'SIGN_ON_BEHALF', partyId),
  })
  const askSignApproval = useMutation({
    mutationFn: (partyId: string) => apiClient.post('/api/v1/contracts/approvals', { action: 'SIGN_ON_BEHALF', subjectId: partyId, note: null }),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['contract-approvals'] }); setError('') },
    onError: (e: unknown) => setError(apiError(e, 'Could not ask for approval')),
  })

  // Withdrawing a contract that was sent for signing can be put behind a second person's approval (on by default).
  const withdrawGate = {
    required: approvalPolicy.find(p => p.action === 'WITHDRAW')?.required ?? true,
    state: approvalState(approvalList, 'WITHDRAW', showWithdraw ?? expanded ?? ''),
  }
  const askWithdrawApproval = useMutation({
    mutationFn: (contractId: string) => apiClient.post('/api/v1/contracts/approvals', { action: 'WITHDRAW', subjectId: contractId, note: null }),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['contract-approvals'] }); setError('') },
    onError: (e: unknown) => setError(apiError(e, 'Could not ask for approval')),
  })
  const expandedStatus = contracts.find(c0 => c0.id === expanded)?.status
  const { data: withdrawal } = useQuery<{ withdrawnAt: string; reason: string; partiesSigned: number; partiesTotal: number; revisionContractId: string | null } | null>({
    queryKey: ['contract-withdrawal', expanded],
    queryFn: async () => {
      try { return (await apiClient.get(`/api/v1/contracts/${expanded}/withdrawal`)).data?.data ?? null } catch { return null }
    },
    enabled: !!expanded && expandedStatus === 'WITHDRAWN',
  })

  const { data: templates = [] } = useQuery<ContractTemplateRow[]>({
    queryKey: ['contract-templates'],
    queryFn: async () => unwrap<ContractTemplateRow>(await apiClient.get('/api/v1/contracts/templates')),
  })

  // ── Mutations ────────────────────────────────────────────────────────────────

  const invalidate = () => {
    qc.invalidateQueries({ queryKey: ['contracts'] })
    qc.invalidateQueries({ queryKey: ['contract-detail'] })
  }

  const contractAction = useMutation({
    mutationFn: ({ id, action, body }: { id: string; action: string; body?: Record<string, unknown> }) =>
      apiClient.post(`/api/v1/contracts/${id}/${action}`, body ?? {}),
    onSuccess: () => { invalidate(); setShowTerminate(null); setTerminateReason(''); setShowWithdraw(null); setError('') },
    onError: (e: unknown) => setError(apiError(e, 'Action failed')),
  })

  // NEW: fills in remaining {{variables}} and/or updates dates, value,
  // notes, auto-renew on a DRAFT/UNDER_REVIEW contract.
  const updateContract = useMutation({
    mutationFn: ({ id, body }: { id: string; body: Record<string, unknown> }) =>
      apiClient.put(`/api/v1/contracts/${id}`, body),
    onSuccess: () => { invalidate(); setShowEditContract(null); setError('') },
    onError: (e: unknown) => setError(apiError(e, 'Failed to update contract')),
  })

  const addParty = useMutation({
    mutationFn: ({ id, body }: { id: string; body: Record<string, unknown> }) =>
      apiClient.post(`/api/v1/contracts/${id}/parties`, body),
    onSuccess: () => {
      invalidate()
      qc.invalidateQueries({ queryKey: ['contract-detail'] })
      setShowParty(null); setEditPartyId(null); setError('')
      setPartyForm({ partyType: 'INDIVIDUAL', partyRole: 'COUNTERPARTY', fullName: '', email: '', phone: '', companyName: '', idNumber: '', signingOrder: '1' })
    },
    onError: (e: unknown) => setError(apiError(e, 'Failed to add party')),
  })

  const saveParty = useMutation({
    mutationFn: ({ id, partyId, body }: { id: string; partyId: string; body: Record<string, unknown> }) =>
      apiClient.put(`/api/v1/contracts/${id}/parties/${partyId}`, body),
    onSuccess: () => {
      invalidate()
      qc.invalidateQueries({ queryKey: ['contract-detail'] })
      setShowParty(null); setEditPartyId(null); setError('')
    },
    onError: (e: unknown) => setError(apiError(e, 'Failed to update party')),
  })

  const removeParty = useMutation({
    mutationFn: ({ id, partyId }: { id: string; partyId: string }) =>
      apiClient.delete(`/api/v1/contracts/${id}/parties/${partyId}`),
    onSuccess: () => { invalidate(); qc.invalidateQueries({ queryKey: ['contract-detail'] }); setError('') },
    onError: (e: unknown) => setError(apiError(e, 'Failed to remove party')),
  })

  const requestOtp = useMutation({
    mutationFn: ({ contractId, partyId }: { contractId: string; partyId: string }) =>
      apiClient.post(`/api/v1/contracts/${contractId}/parties/${partyId}/request-otp`),
    onSuccess: async (_, vars) => {
      setShowOtp(null)
      setShowSign({ contractId: vars.contractId, partyId: vars.partyId })
      setOtpCode(''); setDevOtp(false); setError('')
      // Dev mode: auto-fetch OTP so the flow can be tested without SMS
      try {
        const res = await apiClient.get(`/api/v1/dev/otp/${vars.partyId}`)
        const otp = res.data?.data ?? res.data
        if (otp && typeof otp === 'string' && /^\d{6}$/.test(otp)) {
          setOtpCode(otp); setDevOtp(true)
        }
      } catch { /* production: endpoint disabled */ }
    },
    onError: (e: unknown) => setError(apiError(e, 'Failed to send OTP')),
  })

  const resendLink = useMutation({
    mutationFn: ({ contractId, partyId }: { contractId: string; partyId: string }) =>
      apiClient.post(`/api/v1/contracts/${contractId}/parties/${partyId}/resend`),
    onSuccess: () => { invalidate(); setError('') },
    onError: (e: unknown) => setError(apiError(e, 'Failed to resend')),
  })

  const signContract = useMutation({
    mutationFn: ({ contractId, partyId }: { contractId: string; partyId: string }) =>
      apiClient.post(`/api/v1/contracts/${contractId}/parties/${partyId}/sign`, {
        otpCode, signatureData,
      }),
    onSuccess: () => { invalidate(); setShowSign(null); setOtpCode(''); setSignatureData(null); setError('') },
    onError: (e: unknown) => setError(apiError(e, 'Incorrect OTP — please try again')),
  })

  const postComment = useMutation({
    mutationFn: ({ contractId, body }: { contractId: string; body: Record<string, unknown> }) =>
      apiClient.post(`/api/v1/contracts/${contractId}/comments`, body),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['contract-detail'] })
      setCommentText(''); setIsAmendment(false); setClauseRef(''); setError('')
    },
    onError: (e: unknown) => setError(apiError(e, 'Failed to post comment')),
  })

  const downloadPdf = async (id: string, number: string) => {
    try {
      const res = await apiClient.get(`/api/v1/contracts/${id}/pdf`, { responseType: 'blob' })
      const url = URL.createObjectURL(new Blob([res.data], { type: 'application/pdf' }))
      const a   = document.createElement('a')
      a.href = url; a.download = `contract-${number}.pdf`; a.click()
      URL.revokeObjectURL(url)
    } catch { alert('Failed to download PDF') }
  }

  const getNextActions = (status: string) => {
    if (status === 'DRAFT')        return [{ label: 'Submit for Review', action: 'submit-for-review', color: 'var(--hf-info-text)', bg: 'var(--hf-info-soft)' }]
    if (status === 'UNDER_REVIEW') return [{ label: 'Send for Signing',  action: 'send-for-signing',  color: 'var(--hf-success-text-strong)', bg: 'var(--hf-success-soft-strong)' }]
    if (status === 'SENT')         return [{ label: 'Withdraw',          action: 'withdraw',           color: 'var(--hf-danger-text)', bg: 'var(--hf-danger-soft)' }]
    if (canReviseWithdrawn(status, canManage)) return [{ label: 'New draft revision', action: 'new-revision', color: 'var(--hf-info-text)', bg: 'var(--hf-info-soft)' }]
    if (status === 'SIGNED')       return [{ label: 'Terminate',         action: 'terminate',          color: 'var(--hf-danger-text)', bg: 'var(--hf-danger-soft)' }]
    return []
  }

  const typeLabel = (t: string) => CONTRACT_TYPES.find(x => x.value === t)?.label ?? t
  const filtered = applyRegister(contracts, { view, search, type: typeFilter, sort }, typeLabel)
  const counts = viewCounts(contracts)
  const toggleSort = (key: SortKey) => setSort(s0 => s0.key === key ? { key, dir: s0.dir === 'asc' ? 'desc' : 'asc' } : { key, dir: key === 'value' ? 'desc' : 'asc' })
  // In the table layout one contract at a time opens below the table, in the same detail panel the cards use.
  const detailRows = layout === 'cards' ? filtered : filtered.filter(c => c.id === expanded)
  const exportCsv = () => {
    const url = URL.createObjectURL(new Blob([toCsv(filtered, typeLabel)], { type: 'text/csv;charset=utf-8' }))
    const a = document.createElement('a'); a.href = url; a.download = 'contracts.csv'; a.click(); URL.revokeObjectURL(url)
  }

  // ─── Render ──────────────────────────────────────────────────────────────────

  return (
    <div>
      {/* Toolbar */}
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 18, gap: 10, flexWrap: 'wrap' }}>
        <div style={{ display: 'flex', gap: 5, flexWrap: 'wrap', alignItems: 'center' }} role="tablist" aria-label="Saved views">
          {VIEWS.map(v => (
            <button key={v.key} role="tab" aria-selected={view === v.key} title={v.hint} onClick={() => setView(v.key)} style={{
              padding: '5px 12px', borderRadius: 20, fontSize: 12, cursor: 'pointer',
              border: 'none', fontWeight: view === v.key ? 600 : 400,
              background: view === v.key ? 'var(--hf-primary)' : 'var(--hf-surface-sunken)',
              color: view === v.key ? 'var(--hf-text-on-solid)' : 'var(--hf-text-muted)',
            }}>
              {v.label} <span style={{ opacity: 0.7 }}>{counts[v.key]}</span>
            </button>
          ))}
          <select aria-label="Contract type" value={typeFilter} onChange={e => setTypeFilter(e.target.value)}
            style={{ padding: '6px 8px', border: '1px solid var(--hf-border)', borderRadius: 8, fontSize: 12, background: 'var(--hf-surface)' }}>
            <option value="">All types</option>
            {CONTRACT_TYPES.map(t => <option key={t.value} value={t.value}>{t.label}</option>)}
          </select>
          <div style={{ position: 'relative' }}>
            <Search size={12} style={{ position: 'absolute', left: 9, top: '50%', transform: 'translateY(-50%)', color: 'var(--hf-text-faint)' }} />
            <input value={search} onChange={e => setSearch(e.target.value)} placeholder="Search contracts…"
              style={{ paddingLeft: 28, padding: '7px 10px 7px 28px', border: '1px solid var(--hf-border)', borderRadius: 8, fontSize: 12, outline: 'none', width: 190 }} />
          </div>
        </div>
        <div style={{ display: 'flex', gap: 8 }}>
          <button onClick={() => setLayout(layout === 'table' ? 'cards' : 'table')} style={{ ...btnS, padding: '9px 11px' }} title={layout === 'table' ? 'Show as cards' : 'Show as table'} aria-label={layout === 'table' ? 'Show as cards' : 'Show as table'}>
            {layout === 'table' ? <LayoutGrid size={13} /> : <LayoutList size={13} />}
          </button>
          <button onClick={exportCsv} disabled={filtered.length === 0} style={{ ...btnS, padding: '9px 11px' }} title="Export what is shown as CSV" aria-label="Export CSV"><Download size={13} /></button>
          <button onClick={() => qc.invalidateQueries({ queryKey: ['contracts'] })} style={{ ...btnS, padding: '9px 11px' }} title="Refresh">
            <RefreshCw size={13} />
          </button>
          {canManage && <button onClick={() => { setShowCreate(true); setError('') }} style={btnP()}>
            <Plus size={14} /> New Contract
          </button>}
        </div>
      </div>

      {/* Contract list */}
      {isLoading ? (
        <div style={{ textAlign: 'center', padding: 40, color: 'var(--hf-text-faint)' }}>Loading contracts…</div>
      ) : filtered.length === 0 ? (
        <div style={{ textAlign: 'center', padding: '50px 20px', color: 'var(--hf-text-faint)' }}>
          <FileText size={36} style={{ marginBottom: 12, opacity: 0.3 }} />
          {contracts.length === 0 ? (
            <>
              <div style={{ fontWeight: 600, color: 'var(--hf-text-tertiary)' }}>No contracts yet</div>
              <div style={{ fontSize: 13, marginTop: 4 }}>Create your first contract from a template or from scratch.</div>
            </>
          ) : (
            <>
              <div style={{ fontWeight: 600, color: 'var(--hf-text-tertiary)' }}>No contracts match</div>
              <div style={{ fontSize: 13, marginTop: 4 }}>{VIEWS.find(v => v.key === view)?.hint}{search || typeFilter ? ', with the search and type you chose' : ''}.</div>
              <button onClick={() => { setView('all'); setSearch(''); setTypeFilter('') }} style={{ ...btnS, marginTop: 10 }}>Clear filters</button>
            </>
          )}
        </div>
      ) : (
        <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
          {layout === 'table' && (
            <div style={{ overflowX: 'auto', border: '1px solid var(--hf-border)', borderRadius: 10 }}>
              <table style={{ width: '100%', borderCollapse: 'collapse', fontSize: 13 }}>
                <thead>
                  <tr style={{ background: 'var(--hf-surface-muted)', textAlign: 'left' }}>
                    {([['title', 'Contract'], ['status', 'Status'], ['value', 'Value'], ['end', 'Ends']] as [SortKey, string][]).map(([k, label]) => (
                      <th key={k} aria-sort={sort.key === k ? (sort.dir === 'asc' ? 'ascending' : 'descending') : 'none'} style={{ padding: '9px 12px', fontSize: 11, textTransform: 'uppercase', color: 'var(--hf-text-muted)' }}>
                        <button onClick={() => toggleSort(k)} style={{ all: 'unset', cursor: 'pointer', display: 'inline-flex', gap: 4, alignItems: 'center' }}>{label}<ArrowUpDown size={10} /></button>
                      </th>
                    ))}
                    <th style={{ padding: '9px 12px', fontSize: 11, textTransform: 'uppercase', color: 'var(--hf-text-muted)' }}>Signed</th>
                  </tr>
                </thead>
                <tbody>
                  {filtered.map(c => {
                    const cfg = STATUS_CFG[c.status] ?? STATUS_CFG.DRAFT
                    const left = daysToEnd(c.endDate)
                    return (
                      <tr key={c.id} data-testid="register-row" tabIndex={0} aria-expanded={expanded === c.id}
                        onClick={() => { setExpanded(expanded === c.id ? null : c.id); setError('') }}
                        onKeyDown={e => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); setExpanded(expanded === c.id ? null : c.id); setError('') } }}
                        style={{ cursor: 'pointer', borderTop: '1px solid var(--hf-border)', background: expanded === c.id ? 'var(--hf-surface-muted)' : undefined }}>
                        <td style={{ padding: '10px 12px' }}>
                          <div style={{ fontWeight: 600, color: 'var(--hf-text)' }}>{c.title}</div>
                          <div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>{c.contractNumber} · {typeLabel(c.contractType)}</div>
                        </td>
                        <td style={{ padding: '10px 12px' }}><span style={{ background: cfg.bg, color: cfg.color, padding: '1px 8px', borderRadius: 20, fontSize: 11, fontWeight: 700 }}>{cfg.label}</span></td>
                        <td style={{ padding: '10px 12px' }}>{(c.valueAmount ?? 0) > 0 ? fmtR(c.valueAmount) : '—'}</td>
                        <td style={{ padding: '10px 12px', color: left != null && left < 0 ? 'var(--hf-danger-text)' : left != null && left <= 30 && c.status === 'SIGNED' ? 'var(--hf-warning-text)' : undefined }}>
                          {fmtDate(c.endDate)}{c.status === 'SIGNED' && left != null && left >= 0 && left <= 30 ? ` (${left}d)` : ''}
                        </td>
                        <td style={{ padding: '10px 12px' }}>{c.totalPartyCount ? `${c.signedPartyCount ?? 0}/${c.totalPartyCount}` : '—'}</td>
                      </tr>
                    )
                  })}
                </tbody>
              </table>
            </div>
          )}
          {contracts.length >= 100 && <div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>{typedSearch ? 'Showing the first 100 matches. Type more to narrow the search.' : 'Showing the 100 most recent contracts. Type in the search box to look further back.'}</div>}
          {detailRows.map(c => {
            const cfg    = STATUS_CFG[c.status] ?? STATUS_CFG.DRAFT
            const isOpen = expanded === c.id
            const tab: WorkspaceTab = tabState.id === c.id ? tabState.tab : 'overview'
            const canPdf = c.status === 'SIGNED' || c.status === 'TERMINATED'
            const unresolvedAmendments = (c.comments ?? []).filter(cm => cm.isAmendmentRequest && !cm.resolved).length

            return (
              <div key={c.id} style={{ border: `1px solid ${cfg.border}`, borderLeft: `3px solid ${cfg.color}`, borderRadius: 10, overflow: 'hidden' }}>
                {/* Row header */}
                <div onClick={() => { setExpanded(isOpen ? null : c.id); setError('') }} style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '13px 18px', cursor: 'pointer', background: isOpen ? 'var(--hf-surface-muted)' : 'var(--hf-surface)' }}>
                  <div style={{ flex: 1 }}>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 7, marginBottom: 4, flexWrap: 'wrap' }}>
                      <span style={{ fontWeight: 700, fontSize: 14, color: 'var(--hf-text)' }}>{c.title}</span>
                      <span style={{ background: cfg.bg, color: cfg.color, padding: '1px 8px', borderRadius: 20, fontSize: 11, fontWeight: 700 }}>{cfg.label}</span>
                      <span style={{ background: 'var(--hf-surface-muted)', color: 'var(--hf-text-muted)', padding: '1px 7px', borderRadius: 20, fontSize: 11, border: '1px solid var(--hf-border)' }}>
                        {CONTRACT_TYPES.find(t => t.value === c.contractType)?.label ?? c.contractType}
                      </span>
                      {unresolvedAmendments > 0 && (
                        <span style={{ background: 'var(--hf-warning-soft-strong)', color: 'var(--hf-warning-text)', padding: '1px 8px', borderRadius: 20, fontSize: 10, fontWeight: 700 }}>
                          ✎ {unresolvedAmendments} amendment{unresolvedAmendments > 1 ? 's' : ''}
                        </span>
                      )}
                    </div>
                    <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', display: 'flex', gap: 12, flexWrap: 'wrap' }}>
                      <span>{c.contractNumber}</span>
                      {c.startDate && <span><Calendar size={10} style={{ verticalAlign: 'middle', marginRight: 2 }} />{fmtDate(c.startDate)} → {fmtDate(c.endDate)}</span>}
                      {(c.valueAmount ?? 0) > 0 && <span style={{ fontWeight: 700, color: 'var(--hf-accent-text)' }}>{fmtR(c.valueAmount)}</span>}
                      {(c.parties?.length ?? c.signedPartyCount != null) && (
                        <span>{c.signedPartyCount ?? 0}/{c.totalPartyCount ?? c.parties?.length ?? 0} signed</span>
                      )}
                    </div>
                  </div>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 7, flexShrink: 0, marginLeft: 12 }}>
                    {canPdf && (
                      <button onClick={e => { e.stopPropagation(); downloadPdf(c.id, c.contractNumber) }}
                        style={{ display: 'flex', alignItems: 'center', gap: 4, padding: '5px 10px', background: 'var(--hf-info-soft)', color: 'var(--hf-info-text)', border: '1px solid var(--hf-info-border)', borderRadius: 6, fontSize: 11, fontWeight: 600, cursor: 'pointer' }}>
                        <Download size={11} /> PDF
                      </button>
                    )}
                    <ChevronDown size={15} style={{ color: 'var(--hf-text-faint)', transform: isOpen ? 'rotate(180deg)' : 'none', transition: 'transform 0.15s' }} />
                  </div>
                </div>

                {/* Expanded detail */}
                {isOpen && (
                  <div style={{ borderTop: `1px solid ${cfg.border}`, padding: '16px 18px', background: 'var(--hf-surface-muted)' }}>
                    {tab === 'overview' && (<>
                    {!offFeatures.includes('CONFIDENTIALITY') && <ContractConfidentialitySection contractId={c.id} />}
                    <ContractEmailsSection contractId={c.id} canManage={canManage} />
                    <WorkspaceHeader
                      hiddenTabs={hiddenWorkspaceTabs(offFeatures)}
                      contract={c}
                      parties={(contractDetail?.id === c.id ? contractDetail?.parties : c.parties) ?? []}
                      unresolvedAmendments={unresolvedAmendments}
                      canManage={canManage}
                      tab={tab}
                      onTab={t => setTabState({ id: c.id, tab: t })}
                      busy={contractAction.isPending}
                      sendApproval={{ required: approvalPolicy.find(p => p.action === 'SEND_FOR_SIGNING')?.required ?? false, state: approvalState(approvalList, 'SEND_FOR_SIGNING', c.id) }}
                      onAction={a => contractAction.mutate({ id: c.id, action: a })}
                    />
                    {/* Metadata grid */}
                    <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, 1fr)', gap: 8, marginBottom: 16 }}>
                      {[
                        { l: 'Start date',  v: fmtDate(c.startDate)                          },
                        { l: 'End date',    v: fmtDate(c.endDate)                            },
                        { l: 'Value',       v: fmtR(c.valueAmount)                          },
                        { l: 'Auto-renew',  v: c.autoRenew ? `Yes (${c.renewalNoticeDays ?? 30}d notice)` : 'No' },
                        c.sentAt   && { l: 'Sent',    v: fmtDT(c.sentAt)   },
                        c.signedAt && { l: 'Signed',  v: fmtDT(c.signedAt) },
                      ].filter((item): item is { l: string; v: string } => !!item).map(item => (
                        <div key={item.l} style={{ background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 7, padding: '8px 12px' }}>
                          <div style={{ fontSize: 9, fontWeight: 700, color: 'var(--hf-text-faint)', textTransform: 'uppercase', marginBottom: 2 }}>{item.l}</div>
                          <div style={{ fontSize: 12, fontWeight: 600, color: 'var(--hf-text)' }}>{item.v}</div>
                        </div>
                      ))}
                    </div>

                    {c.notes && (
                      <div style={{ marginBottom: 14, padding: '9px 12px', background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 7, fontSize: 13, color: 'var(--hf-text-tertiary)' }}>
                        {c.notes}
                      </div>
                    )}

                    </>)}
                    {tab === 'document' && (<>
                    {/* Contract body preview */}
                    <div style={{ marginBottom: 14 }}>
                      <button onClick={() => setShowBodyId(showBodyId === c.id ? null : c.id)}
                        style={{ display: 'flex', alignItems: 'center', gap: 5, background: 'none', border: 'none', cursor: 'pointer', color: 'var(--hf-primary-text)', fontSize: 12, fontWeight: 600, marginBottom: 8 }}>
                        {showBodyId === c.id ? <EyeOff size={13} /> : <Eye size={13} />}
                        {showBodyId === c.id ? 'Hide contract body' : 'Preview contract body'}
                      </button>
                      {showBodyId === c.id && (
                        <div style={{ border: '1px solid var(--hf-border)', borderRadius: 8, padding: '14px 16px', background: 'var(--hf-surface)', maxHeight: 320, overflowY: 'auto', fontSize: 13, lineHeight: 1.8, color: 'var(--hf-text-secondary)' }}
                          dangerouslySetInnerHTML={{ __html: sanitizeHtml((contractDetail?.id === c.id ? contractDetail?.body : null) ?? c.body ?? '<p style="color:var(--hf-text-faint)">Loading body…</p>') }}
                        />
                      )}
                    </div>

                    <ContractRedlineSection contractId={c.id} status={c.status} />
                    </>)}
                    {tab === 'negotiation' && (<>
                    <ContractNegotiationSection contractId={c.id} status={c.status} parties={(c.parties ?? []).map(p => ({ id: p.id, fullName: p.fullName }))} />
                    </>)}
                    {tab === 'overview' && (<>
                    {!offFeatures.includes('RISK') && <ContractRiskSection contractId={c.id} />}
                    </>)}
                    {tab === 'overview' && (<>
                    {/* Secure sharing of the signed contract (executed copy) */}
                    {!offFeatures.includes('SHARING') && ['SIGNED', 'EXPIRED', 'TERMINATED', 'ARCHIVED'].includes(c.status) && <ContractSharingSection contractId={c.id} />}
                    </>)}
                    {tab === 'parties' && (<>
                    {/* Parties */}
                    <div style={{ marginBottom: 14 }}>
                      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 10 }}>
                        <div style={{ fontSize: 10, fontWeight: 700, color: 'var(--hf-text-muted)', textTransform: 'uppercase', letterSpacing: '0.06em' }}>
                          Parties & Signing
                        </div>
                        {canManage && (c.status === 'DRAFT' || c.status === 'UNDER_REVIEW') && (
                          <button onClick={() => { setEditPartyId(null); setShowParty(c.id); setError(''); setPartyForm(p => ({ ...p, signingOrder: String(nextSigningOrder((contractDetail?.id === c.id ? contractDetail?.parties : c.parties) ?? [])) })) }}
                            style={{ display: 'flex', alignItems: 'center', gap: 4, padding: '4px 10px', background: 'var(--hf-surface-muted)', border: '1px solid var(--hf-border)', borderRadius: 6, fontSize: 12, fontWeight: 600, cursor: 'pointer', color: 'var(--hf-text-secondary)' }}>
                            <Plus size={11} /> Add Party
                          </button>
                        )}
                      </div>

                      {(() => {
                        // Use detail endpoint parties (has full data) — summary only has counts
                        const parties = contractDetail?.id === c.id
                          ? (contractDetail?.parties ?? [])
                          : (c.parties ?? [])
                        const totalCount = c.totalPartyCount ?? parties.length ?? 0
                        return totalCount === 0 && parties.length === 0 ? (
                          <div style={{ fontSize: 13, color: 'var(--hf-text-faint)', padding: '10px 0' }}>
                            No parties added yet. Add at least one before sending for signing.
                          </div>
                        ) : parties.length === 0 ? (
                          <div style={{ fontSize: 13, color: 'var(--hf-text-faint)', padding: '10px 0' }}>
                            Loading parties… ({totalCount} expected)
                          </div>
                        ) : (
                          <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
                          {parties.map((party: ContractParty) => {
                            const sCfg = SIGN_CFG[party.signingStatus] ?? SIGN_CFG.PENDING
                            const SIcon = sCfg.Icon
                            const otpExpired = party.signingStatus === 'SENT' && party.otpSentAt
                              ? (new Date(party.otpSentAt).getTime() + 10 * 60_000) < Date.now()
                              : false
                            const minsLeft = party.signingStatus === 'SENT' && party.otpSentAt
                              ? Math.max(0, Math.ceil((new Date(party.otpSentAt).getTime() + 10 * 60_000 - Date.now()) / 60_000))
                              : null

                            return (
                              <div key={party.id} style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '10px 14px', background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 8 }}>
                                <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                                  <div style={{ width: 32, height: 32, borderRadius: '50%', background: 'var(--hf-info-soft)', display: 'flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                                    <User size={14} style={{ color: 'var(--hf-info-text)' }} />
                                  </div>
                                  <div>
                                    <div style={{ fontWeight: 600, fontSize: 13, color: 'var(--hf-text)' }}>
                                      {party.fullName}
                                      <span style={{ marginLeft: 6, fontSize: 10, color: 'var(--hf-text-faint)', fontWeight: 400 }}>
                                        order {party.signingOrder}
                                      </span>
                                    </div>
                                    <div style={{ fontSize: 11, color: 'var(--hf-text-faint)' }}>
                                      {party.partyRole} · {party.partyType}
                                      {party.companyName && ` · ${party.companyName}`}
                                      {party.email && ` · ${party.email}`}
                                    </div>
                                    {c.status !== 'DRAFT' && (() => {
                                      const ls = linkStatus(party, fmtDT)
                                      return <div style={{ fontSize: 11, color: LINK_TONE_COLOR[ls.tone] }}>{ls.text}</div>
                                    })()}
                                  </div>
                                </div>

                                <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexShrink: 0 }}>
                                  <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                                    <SIcon size={13} style={{ color: sCfg.color }} />
                                    <span style={{ fontSize: 12, color: sCfg.color, fontWeight: 700 }}>
                                      {party.signingStatus === 'SENT' ? 'OTP SENT' : party.signingStatus}
                                    </span>
                                  </div>
                                  {party.signedAt && <span style={{ fontSize: 11, color: 'var(--hf-text-faint)' }}>{fmtDT(party.signedAt)}</span>}

                                  {/* OTP expiry countdown */}
                                  {party.signingStatus === 'SENT' && minsLeft !== null && (
                                    <span style={{ fontSize: 10, color: otpExpired ? 'var(--hf-danger-text)' : 'var(--hf-warning-text)', fontWeight: 600 }}>
                                      {otpExpired ? 'OTP EXPIRED' : `~${minsLeft}m left`}
                                    </span>
                                  )}

                                  {/* Action buttons based on party state */}
                                  {canSign && c.status === 'SENT' && (party.signingStatus === 'PENDING' || party.signingStatus === 'SENT') && signGate(party.id).required && signGate(party.id).state !== 'APPROVED' && (
                                    signGate(party.id).state === 'NONE'
                                      ? <button onClick={() => askSignApproval.mutate(party.id)} disabled={askSignApproval.isPending}
                                          style={{ ...btnP(), padding: '5px 10px', fontSize: 11 }}>Ask approval to sign for {party.fullName}</button>
                                      : <span style={{ fontSize: 11, color: 'var(--hf-warning-text)' }}>Waiting for approval to sign for {party.fullName}</span>
                                  )}
                                  {canSign && c.status === 'SENT' && party.signingStatus === 'PENDING' && !(signGate(party.id).required && signGate(party.id).state !== 'APPROVED') && (
                                    <button
                                      onClick={() => { setShowOtp({ contractId: c.id, partyId: party.id, name: party.fullName, isResend: false }); setError('') }}
                                      style={{ ...btnP(), padding: '5px 10px', fontSize: 11 }}>
                                      <Send size={11} /> Send OTP
                                    </button>
                                  )}

                                  {canSign && c.status === 'SENT' && party.signingStatus === 'SENT' && !(signGate(party.id).required && signGate(party.id).state !== 'APPROVED') && (
                                    <button
                                      onClick={() => { setShowOtp({ contractId: c.id, partyId: party.id, name: party.fullName, isResend: true }); setError('') }}
                                      style={{ display: 'flex', alignItems: 'center', gap: 4, padding: '5px 10px', background: otpExpired ? 'var(--hf-danger-soft)' : 'var(--hf-warning-soft)', color: otpExpired ? 'var(--hf-danger-text)' : 'var(--hf-warning-text)', border: `1px solid ${otpExpired ? 'var(--hf-danger-border)' : 'var(--hf-warning-border)'}`, borderRadius: 6, fontSize: 11, fontWeight: 600, cursor: 'pointer' }}>
                                      <RefreshCw size={11} />
                                      {otpExpired ? 'Resend OTP' : 'Resend OTP'}
                                    </button>
                                  )}

                                  {/* Change or remove a party: anything in a draft; only email/phone of an unsigned signer once sent */}
                                  {canManage && (c.status === 'DRAFT' || c.status === 'UNDER_REVIEW' || (c.status === 'SENT' && (party.signingStatus === 'PENDING' || party.signingStatus === 'SENT'))) && (
                                    <button
                                      onClick={() => {
                                        setEditPartyId(party.id); setShowParty(c.id); setError('')
                                        setPartyForm({ partyType: party.partyType, partyRole: party.partyRole, fullName: party.fullName, email: party.email ?? '', phone: party.phone ?? '', companyName: party.companyName ?? '', idNumber: '', signingOrder: String(party.signingOrder) })
                                      }}
                                      title={c.status === 'SENT' ? 'Correct email or phone' : 'Edit party'}
                                      style={{ ...btnS, padding: '5px 9px', fontSize: 11 }}>
                                      Edit
                                    </button>
                                  )}
                                  {canManage && (c.status === 'DRAFT' || c.status === 'UNDER_REVIEW') && (
                                    <button
                                      onClick={() => { if (window.confirm(`Remove ${party.fullName} from this contract?`)) removeParty.mutate({ id: c.id, partyId: party.id }) }}
                                      disabled={removeParty.isPending}
                                      title="Remove party"
                                      style={{ ...btnS, padding: '5px 9px', fontSize: 11, color: 'var(--hf-danger-text)' }}>
                                      Remove
                                    </button>
                                  )}

                                  {/* Resend signing link */}
                                  {canManage && c.status === 'SENT' && (party.signingStatus === 'PENDING' || party.signingStatus === 'SENT') && (
                                    <button
                                      onClick={() => resendLink.mutate({ contractId: c.id, partyId: party.id })}
                                      disabled={resendLink.isPending}
                                      title="Resend signing link email"
                                      style={{ ...btnS, padding: '5px 9px', fontSize: 11 }}>
                                      <RefreshCw size={11} /> Link
                                    </button>
                                  )}
                                </div>
                              </div>
                            )
                          })}
                          </div>
                        )
                      })()}
                    </div>

                    </>)}
                    {tab === 'approvals' && <ContractApprovalsPanel contractId={c.id} status={c.status} canManage={canManage} />}
                    {tab === 'activity' && (<>
                    {/* Comments thread */}
                    <div style={{ marginBottom: 14 }}>
                      <button onClick={() => { setShowComments(showComments === c.id ? null : c.id); setError('') }}
                        style={{ display: 'flex', alignItems: 'center', gap: 5, background: 'none', border: 'none', cursor: 'pointer', color: 'var(--hf-text-muted)', fontSize: 12, fontWeight: 500, marginBottom: showComments === c.id ? 10 : 0 }}>
                        <MessageSquare size={13} />
                        {showComments === c.id ? 'Hide comments' : `Comments${(c.comments?.length ?? 0) > 0 ? ` (${c.comments?.length})` : ''}`}
                      </button>

                      {showComments === c.id && (
                        <div>
                          {/* Existing comments */}
                          {(contractDetail?.comments ?? c.comments ?? []).length === 0 ? (
                            <div style={{ fontSize: 13, color: 'var(--hf-text-faint)', padding: '10px 0' }}>No comments yet.</div>
                          ) : (
                            <div style={{ display: 'flex', flexDirection: 'column', gap: 8, marginBottom: 14 }}>
                              {(contractDetail?.comments ?? c.comments ?? []).map((cm: ContractComment) => (
                                <div key={cm.id} style={{ padding: '10px 14px', background: cm.isAmendmentRequest ? 'var(--hf-warning-soft)' : 'var(--hf-surface-muted)', border: `1px solid ${cm.isAmendmentRequest ? 'var(--hf-warning-border)' : 'var(--hf-border)'}`, borderRadius: 8 }}>
                                  <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 4 }}>
                                    <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                                      <span style={{ fontWeight: 600, fontSize: 12, color: 'var(--hf-text)' }}>{cm.authorName ?? 'Internal'}</span>
                                      <span style={{ fontSize: 10, color: 'var(--hf-text-faint)' }}>{cm.authorRole}</span>
                                      {cm.isAmendmentRequest && (
                                        <span style={{ background: 'var(--hf-warning-soft-strong)', color: 'var(--hf-warning-text)', padding: '1px 7px', borderRadius: 20, fontSize: 10, fontWeight: 700 }}>
                                          Amendment request
                                        </span>
                                      )}
                                      {cm.resolved && (
                                        <span style={{ background: 'var(--hf-success-soft-strong)', color: 'var(--hf-success-text-strong)', padding: '1px 7px', borderRadius: 20, fontSize: 10, fontWeight: 600 }}>
                                          Resolved
                                        </span>
                                      )}
                                    </div>
                                    <span style={{ fontSize: 11, color: 'var(--hf-text-faint)' }}>{fmtDT(cm.createdAt)}</span>
                                  </div>
                                  {cm.clauseRef && (
                                    <div style={{ fontSize: 11, color: 'var(--hf-text-muted)', marginBottom: 4 }}>Re: {cm.clauseRef}</div>
                                  )}
                                  <div style={{ fontSize: 13, color: 'var(--hf-text-secondary)', lineHeight: 1.6 }}>{cm.comment}</div>
                                </div>
                              ))}
                            </div>
                          )}

                          {/* Post new comment (internal — admin/owner) */}
                          {canManage && <div style={{ background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 8, padding: '12px 14px' }}>
                            <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--hf-text-secondary)', marginBottom: 8 }}>Post internal comment</div>
                            <textarea
                              value={commentText}
                              onChange={e => setCommentText(e.target.value)}
                              rows={2}
                              placeholder="Write a comment or note…"
                              style={{ ...inp, resize: 'vertical', marginBottom: 8 }}
                            />
                            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8, marginBottom: 8 }}>
                              <div>
                                <label style={lbl}>Clause reference (optional)</label>
                                <input value={clauseRef} onChange={e => setClauseRef(e.target.value)} placeholder="e.g. Clause 3.2" style={inp} />
                              </div>
                              <div style={{ display: 'flex', alignItems: 'flex-end', paddingBottom: 2 }}>
                                <label style={{ display: 'flex', alignItems: 'center', gap: 7, fontSize: 12, fontWeight: 500, color: 'var(--hf-text-secondary)', cursor: 'pointer' }}>
                                  <input type="checkbox" checked={isAmendment} onChange={e => setIsAmendment(e.target.checked)} />
                                  Flag as amendment request
                                </label>
                              </div>
                            </div>
                            <div style={{ display: 'flex', justifyContent: 'flex-end' }}>
                              <button
                                disabled={!commentText.trim() || postComment.isPending}
                                onClick={() => postComment.mutate({ contractId: c.id, body: { comment: commentText, clauseRef: clauseRef || null, isAmendmentRequest: isAmendment } })}
                                style={{ ...btnP(), fontSize: 12, padding: '7px 14px' }}>
                                {postComment.isPending ? 'Posting…' : 'Post Comment'}
                              </button>
                            </div>
                          </div>}
                        </div>
                      )}
                    </div>

                    </>)}
                    {/* Action bar stays in view while scrolling long tabs */}
                    <div data-testid="action-bar" style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, position: 'sticky', bottom: 0, padding: '10px 0', background: 'var(--hf-surface-muted)', borderTop: '1px solid var(--hf-border)' }}>
                      {/* NEW: previously no way to fill in remaining
                          {{variables}} or edit anything after creation —
                          only visible for DRAFT/UNDER_REVIEW, matching
                          Contract.assertEditable()'s backend guard exactly. */}
                      {canManage && (c.status === 'DRAFT' || c.status === 'UNDER_REVIEW') && (
                        <button
                          onClick={() => {
                            setEditForm({
                              valueAmount: c.valueAmount != null ? String(c.valueAmount) : '',
                              startDate: c.startDate ?? '',
                              endDate: c.endDate ?? '',
                              autoRenew: !!c.autoRenew,
                              renewalNoticeDays: c.renewalNoticeDays != null ? String(c.renewalNoticeDays) : '30',
                              notes: c.notes ?? '',
                              variables: {},
                            })
                            setShowEditContract(c.id)
                            setError('')
                          }}
                          style={{ padding: '8px 16px', borderRadius: 7, fontSize: 13, cursor: 'pointer', border: '1px solid var(--hf-border)', fontWeight: 600, background: 'var(--hf-surface-muted)', color: 'var(--hf-text-secondary)' }}>
                          Edit
                        </button>
                      )}
                      {getNextActions(c.status)
                        .filter(a => a.action === 'terminate' ? canTerminate : canManage)
                        .filter(a => a.action !== 'withdraw' || withdrawAvailability(c.status, (contractDetail?.id === c.id ? contractDetail?.parties : c.parties) ?? []).available)
                        .map(({ label, action, color, bg }) => (
                        <button key={action}
                          onClick={() => {
                            if (action === 'terminate') { setShowTerminate(c.id); setTerminateReason(''); setError(''); return }
                            if (action === 'withdraw') { setShowWithdraw(c.id); setError(''); return }
                            contractAction.mutate({ id: c.id, action })
                          }}
                          disabled={contractAction.isPending}
                          style={{ padding: '8px 16px', borderRadius: 7, fontSize: 13, cursor: 'pointer', border: `1px solid color-mix(in srgb, ${color} 25%, transparent)`, fontWeight: 600, background: bg, color }}>
                          {label}
                        </button>
                      ))}
                    </div>
                    {/* NEW: previously nothing rendered here at all — a failed
                        Send for Signing / Submit for Review set the error
                        state but had no ErrBox to show it, so it was
                        silently invisible unless some unrelated modal
                        happened to also be open. humanizeActionError turns
                        the raw "unresolved variables: {{token}}, ..."
                        message into a readable field list. */}
                    <ErrBox msg={humanizeActionError(error)} />

                    {c.status === 'WITHDRAWN' && withdrawal && (
                      <div style={{ marginTop: 10, padding: '9px 12px', background: 'var(--hf-warning-soft)', border: '1px solid var(--hf-warning-border)', borderRadius: 7, fontSize: 12, color: 'var(--hf-warning-text)' }}>
                        <strong>Signing was withdrawn:</strong> {withdrawal.reason} · {fmtDT(withdrawal.withdrawnAt)}
                        {withdrawal.partiesSigned > 0 && ` · ${withdrawal.partiesSigned} of ${withdrawal.partiesTotal} had signed (kept on record, not treated as executed)`}
                        {withdrawal.revisionContractId && ' · A new draft has been made from it.'}
                      </div>
                    )}
                    {c.terminationReason && (
                      <div style={{ marginTop: 10, padding: '9px 12px', background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)', borderRadius: 7, fontSize: 12, color: 'var(--hf-danger-text)' }}>
                        <strong>Termination reason:</strong> {c.terminationReason}
                        {c.terminatedAt && ` · ${fmtDT(c.terminatedAt)}`}
                      </div>
                    )}
                  </div>
                )}
              </div>
            )
          })}
        </div>
      )}

      {/* ══════════════════════════════════════════════════════════════════════ */}
      {/* MODALS                                                                */}
      {/* ══════════════════════════════════════════════════════════════════════ */}

      {/* Create contract modal */}
      {showCreate && (
        <ContractWizard templates={templates} onClose={() => setShowCreate(false)} onCreated={id => setExpanded(id)} />
      )}

      {/* Add party modal */}
      {showParty && (
        <div style={MODAL}>
          <div style={mBox(520)}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 22 }}>
              <h3 style={{ margin: 0, fontSize: 17, fontWeight: 700, color: 'var(--hf-text)' }}>{editPartyId ? 'Edit Party' : 'Add Party'}</h3>
              <button onClick={() => setShowParty(null)} style={{ background: 'none', border: 'none', cursor: 'pointer', display: 'flex' }}><X size={20} style={{ color: 'var(--hf-text-faint)' }} /></button>
            </div>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 14 }}>
              <div>
                <label style={lbl}>Party Type</label>
                <select value={partyForm.partyType} onChange={e => spf('partyType', e.target.value)} style={{ ...inp, background: 'var(--hf-surface)' }}>
                  <option value="INDIVIDUAL">Individual</option>
                  <option value="COMPANY">Company</option>
                  <option value="TRUST">Trust</option>
                  <option value="GOVERNMENT">Government</option>
                </select>
              </div>
              <div>
                <label style={lbl}>Role</label>
                <select value={partyForm.partyRole} onChange={e => spf('partyRole', e.target.value)} style={{ ...inp, background: 'var(--hf-surface)' }}>
                  <option value="COUNTERPARTY">Counterparty</option>
                  <option value="WITNESS">Witness</option>
                  <option value="GUARANTOR">Guarantor</option>
                  <option value="BENEFICIARY">Beneficiary</option>
                  <option value="SERVICE_PROVIDER">Service Provider</option>
                  <option value="CLIENT">Client</option>
                </select>
              </div>
              <div style={{ gridColumn: '1/-1' }}>
                <label style={lbl}>Full Name *</label>
                <input autoFocus value={partyForm.fullName} onChange={e => spf('fullName', e.target.value)} placeholder="Jane Smith" style={inp} />
              </div>
              {partyForm.partyType === 'COMPANY' && (
                <div style={{ gridColumn: '1/-1' }}>
                  <label style={lbl}>Company Name</label>
                  <input value={partyForm.companyName} onChange={e => spf('companyName', e.target.value)} placeholder="Acme (Pty) Ltd" style={inp} />
                </div>
              )}
              <div>
                <label style={lbl}>Email</label>
                <input type="email" value={partyForm.email} onChange={e => spf('email', e.target.value)} placeholder="jane@example.com" style={inp} />
              </div>
              <div>
                <label style={lbl}>Phone (required for OTP signing)</label>
                <input value={partyForm.phone} onChange={e => spf('phone', e.target.value)} placeholder="+27 82 123 4567" style={inp} />
              </div>
              <div>
                <label style={lbl}>SA ID / Passport</label>
                <input value={partyForm.idNumber} onChange={e => spf('idNumber', e.target.value)} placeholder="Optional — for audit trail" style={inp} />
              </div>
              <div>
                <label style={lbl}>Signing Order</label>
                <input type="number" min="1" value={partyForm.signingOrder} onChange={e => spf('signingOrder', e.target.value)} style={inp} />
                <div style={{ fontSize: 11, color: 'var(--hf-text-faint)', marginTop: 3 }}>
                  {orderNote(parseInt(partyForm.signingOrder) || 1, contractDetail?.parties ?? [])}
                </div>
              </div>
            </div>
            <ErrBox msg={humanizeActionError(error)} />
            <div style={{ display: 'flex', gap: 10, justifyContent: 'flex-end', marginTop: 20 }}>
              <button onClick={() => { setShowParty(null); setEditPartyId(null) }} style={btnC}>Cancel</button>
              <button
                disabled={!partyForm.fullName || addParty.isPending || saveParty.isPending}
                onClick={() => {
                  const order = parseInt(partyForm.signingOrder) || 1
                  const blocker = partyBlocker(partyForm)
                  if (blocker) { setError(blocker); return }
                  const body = {
                    ...partyForm,
                    email: partyForm.email.trim() || null,
                    signingOrder: order,
                    idNumber:    partyForm.idNumber    || null,
                    companyName: partyForm.companyName || null,
                  }
                  if (editPartyId) saveParty.mutate({ id: showParty, partyId: editPartyId, body })
                  else addParty.mutate({ id: showParty, body })
                }}
                style={btnP()}>
                {editPartyId ? (saveParty.isPending ? 'Saving…' : 'Save changes') : addParty.isPending ? 'Adding…' : 'Add Party'}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* OTP request modal */}
      {showOtp && (
        <div style={MODAL}>
          <div style={mBox(440)}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 18 }}>
              <h3 style={{ margin: 0, fontSize: 17, fontWeight: 700, color: 'var(--hf-text)' }}>
                {showOtp.isResend ? 'Resend OTP' : 'Send OTP to Signer'}
              </h3>
              <button onClick={() => setShowOtp(null)} style={{ background: 'none', border: 'none', cursor: 'pointer', display: 'flex' }}><X size={20} style={{ color: 'var(--hf-text-faint)' }} /></button>
            </div>

            <div style={{ padding: '12px 14px', background: showOtp.isResend ? 'var(--hf-warning-soft)' : 'var(--hf-info-soft)', border: `1px solid ${showOtp.isResend ? 'var(--hf-warning-border)' : 'var(--hf-info-border)'}`, borderRadius: 8, fontSize: 13, color: showOtp.isResend ? 'var(--hf-warning-text-deep)' : 'var(--hf-info-text)', marginBottom: 16 }}>
              {showOtp.isResend
                ? <>The previous OTP for <strong>{showOtp.name}</strong> may have expired. A new 6-digit code will be generated and sent to their registered phone. The old OTP is invalidated.</>
                : <>A 6-digit OTP will be sent via SMS to <strong>{showOtp.name}</strong>'s registered phone. The code expires in 10 minutes.</>
              }
            </div>

            <div style={{ padding: '10px 14px', background: 'var(--hf-warning-soft)', border: '1px solid var(--hf-warning-border)', borderRadius: 8, fontSize: 12, color: 'var(--hf-warning-text-deep)', marginBottom: 18 }}>
              Signatures are confirmed with a one-time code. IP address, user-agent, phone last-4 and timestamp are captured in the audit trail.
            </div>

            <ErrBox msg={humanizeActionError(error)} />
            <div style={{ display: 'flex', gap: 10, justifyContent: 'flex-end', marginTop: 18 }}>
              <button onClick={() => setShowOtp(null)} style={btnC}>Cancel</button>
              <button
                disabled={requestOtp.isPending}
                onClick={() => requestOtp.mutate({ contractId: showOtp.contractId, partyId: showOtp.partyId })}
                style={btnP()}>
                <Send size={14} />
                {requestOtp.isPending ? 'Sending…' : showOtp.isResend ? 'Resend OTP' : 'Send OTP'}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Sign contract modal */}
      {showSign && (
        <div style={MODAL}>
          <div style={mBox(500)}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginBottom: 20 }}>
              <div style={{ width: 40, height: 40, borderRadius: '50%', background: 'var(--hf-success-soft-strong)', display: 'flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                <PenLine size={18} style={{ color: 'var(--hf-success-text-strong)' }} />
              </div>
              <div>
                <h3 style={{ margin: 0, fontSize: 17, fontWeight: 700, color: 'var(--hf-text)' }}>Sign Contract</h3>
                <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>OTP sent — enter the 6-digit code to sign</div>
              </div>
              <button onClick={() => { setShowSign(null); setOtpCode(''); setSignatureData(null); setError('') }} style={{ background: 'none', border: 'none', cursor: 'pointer', marginLeft: 'auto', display: 'flex' }}>
                <X size={20} style={{ color: 'var(--hf-text-faint)' }} />
              </button>
            </div>

            {/* OTP input */}
            <div style={{ marginBottom: 18 }}>
              <label style={lbl}>6-Digit OTP Code *</label>
              <input
                autoFocus
                value={otpCode}
                onChange={e => setOtpCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
                placeholder="000000"
                maxLength={6}
                style={{ ...inp, fontSize: 24, letterSpacing: '0.35em', textAlign: 'center', fontWeight: 700, padding: '14px' }}
              />
              <div style={{ fontSize: 12, color: 'var(--hf-text-faint)', marginTop: 5, textAlign: 'center' }}>
                OTP expires in 10 minutes. Request a new one if needed.
              </div>
              {devOtp && (
                <div style={{ marginTop: 8, padding: '6px 10px', background: 'var(--hf-warning-soft)', border: '1px solid var(--hf-warning-border)', borderRadius: 6, fontSize: 11, color: 'var(--hf-warning-text-deep)', fontWeight: 600, textAlign: 'center' }}>
                  Dev mode — OTP auto-filled (SMS not yet configured)
                </div>
              )}
            </div>

            {/* Drawn signature */}
            <div style={{ marginBottom: 18 }}>
              <SignatureCanvas onCapture={setSignatureData} />
            </div>

            <div style={{ padding: '10px 14px', background: 'var(--hf-surface-muted)', border: '1px solid var(--hf-border)', borderRadius: 8, fontSize: 12, color: 'var(--hf-text-muted)', marginBottom: 16, lineHeight: 1.6 }}>
              By entering the OTP you confirm you have read and agree to be legally bound by this contract
              under the Electronic Communications and Transactions Act 25 of 2002.
            </div>

            <ErrBox msg={humanizeActionError(error)} />
            <div style={{ display: 'flex', gap: 10, justifyContent: 'flex-end' }}>
              <button onClick={() => { setShowSign(null); setOtpCode(''); setSignatureData(null); setError('') }} style={btnC}>Cancel</button>
              <button
                disabled={otpCode.length < 6 || signContract.isPending}
                onClick={() => signContract.mutate({ contractId: showSign.contractId, partyId: showSign.partyId })}
                style={{ ...btnP(otpCode.length >= 6 ? 'var(--hf-success-solid-strong)' : 'var(--hf-text-faint)'), cursor: otpCode.length >= 6 ? 'pointer' : 'not-allowed' }}>
                <CheckCircle size={14} />
                {signContract.isPending ? 'Signing…' : 'Sign Contract'}
              </button>
            </div>
          </div>
        </div>
      )}

      {showWithdraw && (() => {
        const wc = contracts.find(x => x.id === showWithdraw)
        const wp = ((contractDetail?.id === showWithdraw ? contractDetail?.parties : wc?.parties) ?? []).filter(p => p.partyRole !== 'WITNESS')
        return (
          <WithdrawModal
            contractNumber={wc?.contractNumber ?? ''}
            signedCount={wp.filter(p => p.signingStatus === 'SIGNED').length}
            totalSigners={wp.length}
            required={withdrawGate.required}
            state={withdrawGate.state}
            busy={contractAction.isPending || askWithdrawApproval.isPending}
            error={humanizeActionError(error)}
            onAsk={() => askWithdrawApproval.mutate(showWithdraw)}
            onWithdraw={reason => contractAction.mutate({ id: showWithdraw, action: 'withdraw', body: { reason } })}
            onClose={() => { setShowWithdraw(null); setError('') }}
          />
        )
      })()}

      {/* Terminate modal */}
      {showTerminate && (
        <div style={MODAL}>
          <div style={mBox(440)}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 14 }}>
              <h3 style={{ margin: 0, fontSize: 17, fontWeight: 700, color: 'var(--hf-danger-text)' }}>Terminate Contract</h3>
              <button onClick={() => setShowTerminate(null)} style={{ background: 'none', border: 'none', cursor: 'pointer', display: 'flex' }}><X size={20} style={{ color: 'var(--hf-text-faint)' }} /></button>
            </div>
            <div style={{ marginBottom: 16, padding: '10px 14px', background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)', borderRadius: 8, fontSize: 13, color: 'var(--hf-danger-text-strong)' }}>
              This permanently terminates the contract. A reason is required for the audit trail.
            </div>
            <div style={{ marginBottom: 14 }}>
              <label style={lbl}>Reason for termination *</label>
              <textarea autoFocus value={terminateReason} onChange={e => setTerminateReason(e.target.value)} rows={3}
                placeholder="e.g. Mutual agreement — services no longer required"
                style={{ ...inp, resize: 'vertical' }} />
            </div>
            <ErrBox msg={humanizeActionError(error)} />
            <div style={{ display: 'flex', gap: 10, justifyContent: 'flex-end' }}>
              <button onClick={() => setShowTerminate(null)} style={btnC}>Cancel</button>
              <button
                disabled={!terminateReason || contractAction.isPending}
                onClick={() => contractAction.mutate({ id: showTerminate, action: 'terminate', body: { reason: terminateReason } })}
                style={btnP('var(--hf-danger)')}>
                {contractAction.isPending ? 'Terminating…' : 'Terminate'}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* NEW: Edit Contract modal — there was previously no path back to a
          contract once it had blanks left in it at creation time. Shows
          whichever {{tokens}} are still actually present in the loaded
          contract's body (not a static template schema, since some
          variables may already be resolved and gone), plus the same
          peripheral fields the create flow collects. */}
      {showEditContract && (
        <div style={MODAL}>
          <div style={mBox(620)}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 18 }}>
              <h3 style={{ margin: 0, fontSize: 17, fontWeight: 700, color: 'var(--hf-text)' }}>Edit Contract</h3>
              <button onClick={() => setShowEditContract(null)} style={{ background: 'none', border: 'none', cursor: 'pointer', display: 'flex' }}><X size={20} style={{ color: 'var(--hf-text-faint)' }} /></button>
            </div>

            {(() => {
              const isCurrent = contractDetail && contractDetail.id === showEditContract
              const remainingTokens = isCurrent ? extractPlaceholderTokens(contractDetail.body ?? '') : []
              // NEW: cross-reference the contract's own template (now that
              // ContractResponse exposes templateId) for each remaining
              // field's REAL declared type, instead of guessing from the
              // key name — the guess missed "hire_start"/"hire_end" (no
              // "_date" suffix) on a custom template, which let a raw
              // string get typed into a date field on a contract that was
              // then actually signed. Falls back to the same heuristic as
              // before only if the template can't be found (deleted since,
              // or the contract was never created from a template at all).
              const sourceTemplate = isCurrent
                ? templates.find(t => t.id === contractDetail.templateId)
                : null
              const fieldType = (key: string): 'date' | 'number' | 'text' => {
                const declared = sourceTemplate?.variables?.[key]
                if (declared === 'date' || declared === 'number' || declared === 'text') return declared
                if (/date/i.test(key)) return 'date'
                if (/amount|price|rate|fee|deposit|total|salary|pct|percentage/i.test(key)) return 'number'
                return 'text'
              }
              return (
                <>
                  {remainingTokens.length > 0 && (
                    <Sect title="Remaining Placeholders">
                      <div style={{ marginBottom: 10, padding: '9px 12px', background: 'var(--hf-warning-soft)', border: '1px solid var(--hf-warning-border)', borderRadius: 8, fontSize: 12, color: 'var(--hf-warning-text-deep)' }}>
                        Still blank in the contract body. Leave any blank to fill in later — only the ones you enter here get updated.
                      </div>
                      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 14 }}>
                        {remainingTokens.map(key => (
                          <div key={key}>
                            <label style={lbl}>{key.replace(/_/g, ' ')}</label>
                            <input
                              type={fieldType(key)}
                              value={editForm.variables[key] ?? ''}
                              onChange={e => ef('variables', { ...editForm.variables, [key]: e.target.value })}
                              placeholder={`Enter ${key.replace(/_/g, ' ')}`}
                              style={inp}
                            />
                          </div>
                        ))}
                      </div>
                    </Sect>
                  )}

                  <Sect title="Contract Details">
                    <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 14 }}>
                      <div>
                        <label style={lbl}>Value (R)</label>
                        <input type="number" value={editForm.valueAmount} onChange={e => ef('valueAmount', e.target.value)} style={inp} />
                      </div>
                      <div>
                        <label style={lbl}>Start Date</label>
                        <input type="date" value={editForm.startDate} onChange={e => ef('startDate', e.target.value)} style={inp} />
                      </div>
                      <div>
                        <label style={lbl}>End Date</label>
                        <input type="date" value={editForm.endDate} min={editForm.startDate} onChange={e => ef('endDate', e.target.value)} style={inp} />
                      </div>
                      <div style={{ gridColumn: '1/-1' }}>
                        <label style={lbl}>Notes</label>
                        <textarea value={editForm.notes} onChange={e => ef('notes', e.target.value)} rows={2} style={{ ...inp, resize: 'vertical' }} />
                      </div>
                      <div style={{ gridColumn: '1/-1', display: 'flex', alignItems: 'center', gap: 14 }}>
                        <label style={{ display: 'flex', alignItems: 'center', gap: 7, fontSize: 13, fontWeight: 500, color: 'var(--hf-text-secondary)', cursor: 'pointer' }}>
                          <input type="checkbox" checked={editForm.autoRenew} onChange={e => ef('autoRenew', e.target.checked)} />
                          Auto-renew on expiry
                        </label>
                        {editForm.autoRenew && (
                          <div style={{ display: 'flex', alignItems: 'center', gap: 7 }}>
                            <span style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>Renewal notice</span>
                            <input type="number" value={editForm.renewalNoticeDays} onChange={e => ef('renewalNoticeDays', e.target.value)} style={{ ...inp, width: 70 }} />
                            <span style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>days</span>
                          </div>
                        )}
                      </div>
                    </div>
                  </Sect>
                </>
              )
            })()}

            <ErrBox msg={humanizeActionError(error)} />
            <div style={{ display: 'flex', gap: 10, justifyContent: 'flex-end', marginTop: 20 }}>
              <button onClick={() => setShowEditContract(null)} style={btnC}>Cancel</button>
              <button
                disabled={updateContract.isPending}
                onClick={() => {
                  // Only send variables actually typed into — an omitted
                  // key leaves that {{token}} untouched for a future edit
                  // rather than baking in an empty string, same
                  // leave-blank semantics as contract creation.
                  const filledVars = Object.fromEntries(
                    Object.entries(editForm.variables as Record<string, string>).filter(([, v]) => (v ?? '').trim() !== '')
                  )
                  updateContract.mutate({
                    id: showEditContract,
                    body: {
                      variables: Object.keys(filledVars).length ? filledVars : null,
                      valueAmount: editForm.valueAmount !== '' ? parseFloat(editForm.valueAmount) : null,
                      startDate: editForm.startDate || null,
                      endDate: editForm.endDate || null,
                      notes: editForm.notes || null,
                      autoRenew: editForm.autoRenew,
                      renewalNoticeDays: editForm.autoRenew ? (Number(editForm.renewalNoticeDays) || 30) : null,
                    },
                  })
                }}
                style={btnP()}>
                {updateContract.isPending ? 'Saving…' : 'Save Changes'}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
