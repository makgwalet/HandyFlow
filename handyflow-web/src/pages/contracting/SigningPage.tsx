// src/pages/signing/SigningPage.tsx
//
// Public-facing page opened when an external party clicks their signing link.
// URL format: /sign/{token}
// No HandyFlow account required — all calls go to /api/v1/sign/{token}/...
//
// Steps:
//   1. Load contract from token  (GET  /api/v1/sign/{token}/contract)
//   2. Request OTP               (POST /api/v1/sign/{token}/otp)
//   3. Submit OTP + signature    (POST /api/v1/sign/{token}/submit)
//   4. Show signed confirmation screen
//
// Also supports:
//   • Decline to sign            (POST /api/v1/sign/{token}/decline)
//   • Comment / amendment request (POST /api/v1/sign/{token}/comment)
//   • View comments thread       (GET  /api/v1/sign/{token}/comments)

import { sanitizeHtml } from './sanitizeHtml'
import { progressSteps, waitingOn, turnMessage, linkProblem, codeDestination } from './signerPortal'
import { safeAccent, isDataImage } from './signingBranding'
import { useState, useRef, useEffect } from 'react'
import { useParams } from 'react-router-dom'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import {
  CheckCircle, AlertTriangle, Clock, User,
  MessageSquare, ChevronDown, ChevronUp,
  FileText, Shield, Send, X,
} from 'lucide-react'

// ─── Types ────────────────────────────────────────────────────────────────────

interface PublicContractView {
  contractId: string
  contractNumber: string
  title: string
  contractType: string
  status: string
  bodyHtml: string
  startDate: string | null
  endDate: string | null
  valueAmount: number | null
  currency: string
  notes: string | null
  myDetails: {
    partyId: string
    fullName: string
    partyRole: string
    partyType: string
    companyName: string | null
    email: string | null
    phoneMasked: string | null
    signingOrder: number
    signingStatus: string
  }
  otherParties: {
    fullName: string
    partyRole: string
    companyName: string | null
    signingOrder: number
    signingStatus: string
    signedAt: string | null
  }[]
  alreadySigned: boolean
  signedAt: string | null
  tokenExpiresAt: string
  bodyHash: string | null
  senderName?: string | null
  senderAccent?: string | null
  senderLogo?: string | null
  comments: Comment[]
}

interface Comment {
  id: string
  authorName: string
  authorRole: string
  isAmendmentRequest: boolean
  comment: string
  clauseRef: string | null
  resolved: boolean
  createdAt: string
}

interface SigningResult {
  contractId: string
  contractNumber: string
  title: string
  fullyExecuted: boolean
  partyName: string
  signedAt: string
  message: string
}

// ─── Helpers ──────────────────────────────────────────────────────────────────

const fmtDate = (d: string | null) =>
  d ? new Date(d).toLocaleDateString('en-ZA', { day: 'numeric', month: 'long', year: 'numeric' }) : '—'

const fmtDT = (d: string) =>
  new Date(d).toLocaleString('en-ZA', { dateStyle: 'medium', timeStyle: 'short' })

const fmtR = (n: number | null, currency = 'ZAR') =>
  n ? `${currency} ${n.toLocaleString('en-ZA', { minimumFractionDigits: 2 })}` : null

const TYPE_LABEL: Record<string, string> = {
  SERVICE_AGREEMENT: 'Service Agreement', NDA: 'Non-Disclosure Agreement',
  EMPLOYMENT: 'Employment Contract', JOINT_VENTURE: 'Joint Venture',
  EQUIPMENT_HIRE: 'Equipment Hire', LEASE: 'Lease Agreement',
  SUPPLY: 'Supply Agreement', SUBCONTRACTOR: 'Subcontractor Agreement',
  SERVICE_LEVEL: 'Service Level Agreement', CONSULTING: 'Consulting Agreement',
  RETAINER: 'Retainer Agreement', OTHER: 'Contract',
}

// ─── Signature canvas ─────────────────────────────────────────────────────────

function SignatureCanvas({ onCapture }: { onCapture: (data: string | null) => void }) {
  const ref     = useRef<HTMLCanvasElement>(null)
  const drawing = useRef(false)
  const [has, setHas] = useState(false)

  const start = (e: React.MouseEvent | React.TouchEvent) => {
    drawing.current = true
    const ctx  = ref.current!.getContext('2d')!
    const rect = ref.current!.getBoundingClientRect()
    const x    = 'touches' in e ? e.touches[0].clientX - rect.left : (e as React.MouseEvent).clientX - rect.left
    const y    = 'touches' in e ? e.touches[0].clientY - rect.top  : (e as React.MouseEvent).clientY - rect.top
    ctx.beginPath(); ctx.moveTo(x, y)
  }
  const move = (e: React.MouseEvent | React.TouchEvent) => {
    if (!drawing.current) return
    e.preventDefault()
    const ctx  = ref.current!.getContext('2d')!
    const rect = ref.current!.getBoundingClientRect()
    const x    = 'touches' in e ? e.touches[0].clientX - rect.left : (e as React.MouseEvent).clientX - rect.left
    const y    = 'touches' in e ? e.touches[0].clientY - rect.top  : (e as React.MouseEvent).clientY - rect.top
    ctx.lineTo(x, y)
    // Canvas: needs a literal colour, and the drawn signature is saved as an image,
    // so it must not follow the theme.
    ctx.strokeStyle = '#1B3A6B'; ctx.lineWidth = 2.5
    ctx.lineCap = 'round'; ctx.lineJoin = 'round'
    ctx.stroke(); setHas(true)
  }
  const end = () => {
    drawing.current = false
    if (has && ref.current) onCapture(ref.current.toDataURL())
  }
  const clear = () => {
    ref.current!.getContext('2d')!.clearRect(0, 0, 500, 120)
    setHas(false); onCapture(null)
  }

  return (
    <div>
      <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginBottom: 5 }}>
        Draw your signature below (optional — the one-time code is what confirms who is signing)
      </div>
      <div style={{ border: '1.5px solid var(--hf-border-strong)', borderRadius: 10, background: 'var(--hf-surface-muted)', position: 'relative', touchAction: 'none' }}>
        <canvas
          ref={ref} width={500} height={120}
          onMouseDown={start} onMouseMove={move} onMouseUp={end} onMouseLeave={end}
          onTouchStart={start} onTouchMove={move} onTouchEnd={end}
          style={{ display: 'block', cursor: 'crosshair', borderRadius: 10, width: '100%' }}
        />
        {has && (
          <button onClick={clear} style={{ position: 'absolute', top: 8, right: 10, background: 'none', border: 'none', fontSize: 11, color: 'var(--hf-text-faint)', cursor: 'pointer' }}>
            Clear
          </button>
        )}
        {!has && (
          <div style={{ position: 'absolute', top: '50%', left: '50%', transform: 'translate(-50%,-50%)', color: 'var(--hf-text-disabled)', fontSize: 13, pointerEvents: 'none' }}>
            Sign here
          </div>
        )}
      </div>
    </div>
  )
}

// ═══════════════════════════════════════════════════════════════════════════════
// SigningPage
// ═══════════════════════════════════════════════════════════════════════════════

type SigningStep = 'loading' | 'review' | 'otp' | 'sign' | 'done' | 'declined' | 'error'

function apiMessage(e: unknown, fallback: string): string {
  return (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? fallback
}

export default function SigningPage() {
  const { token } = useParams<{ token: string }>()

  // What the user has done (requested a code, signed, declined). Until they do something the step follows the loaded contract.
  const [stepOverride, setStep] = useState<SigningStep | null>(null)
  const [otpCode,       setOtpCode]      = useState('')
  const [signatureData, setSignatureData] = useState<string | null>(null)
  const [devOtp,        setDevOtp]       = useState(false)
  const [consent,       setConsent]      = useState(false)
  const [showBody,      setShowBody]     = useState(false)
  const [showComments,  setShowComments] = useState(false)
  const [declineReason, setDeclineReason]= useState('')
  const [showDecline,   setShowDecline]  = useState(false)
  const [commentText,   setCommentText]  = useState('')
  const [clauseRef,     setClauseRef]    = useState('')
  const [isAmendment,   setIsAmendment]  = useState(false)
  const [errMsg,        setErrMsg]       = useState('')
  const [result,        setResult]       = useState<SigningResult | null>(null)

  // Token expiry countdown: the clock ticks from an interval callback, the text is derived from it
  const [now, setNow] = useState(() => Date.now())

  // ── Load contract ─────────────────────────────────────────────────────────────

  const { data: contract, isError, error: loadError } = useQuery<PublicContractView>({
    queryKey: ['public-contract', token],
    queryFn: async () => {
      const r = await apiClient.get(`/api/v1/sign/${token}/contract`)
      return r.data?.data ?? r.data
    },
    enabled: !!token,
    retry: false,
  })

  // FIX: needed by postCommentMut below — previously this file never
  // imported/used useQueryClient at all, so a successfully posted comment
  // had no way to make its way back into the visible contract.comments
  // list short of a manual page reload.
  const queryClient = useQueryClient()

  const loadStep: SigningStep = isError ? 'error'
    : !contract ? 'loading'
    : contract.alreadySigned ? 'done'
    : contract.status !== 'SENT' ? 'error'
    : 'review'
  const step: SigningStep = stepOverride ?? loadStep
  const loadErrMsg = isError ? apiMessage(loadError, 'This signing link is invalid, expired, or has already been used.')
    : loadStep === 'error' ? 'This contract is no longer open for signing.' : ''
  const problem = linkProblem(loadErrMsg)

  const hasContract = !!contract
  useEffect(() => {
    if (!hasContract) return
    const timer = setInterval(() => setNow(Date.now()), 60_000)
    return () => clearInterval(timer)
  }, [hasContract])

  const timeLeft = (() => {
    if (!contract) return ''
    const diff = Math.max(0, new Date(contract.tokenExpiresAt).getTime() - now)
    const h = Math.floor(diff / 3600000), m = Math.floor((diff % 3600000) / 60000)
    return diff === 0 ? 'Expired' : `${h}h ${m}m remaining`
  })()

  // ── Mutations ─────────────────────────────────────────────────────────────────

  const requestOtpMut = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/sign/${token}/otp`),
    onSuccess: async () => {
      setStep('sign'); setOtpCode(''); setDevOtp(false); setErrMsg('')
      // Dev mode auto-fill
      try {
        const res = await apiClient.get(`/api/v1/dev/otp/${contract?.myDetails.partyId}`)
        const otp = res.data?.data ?? res.data
        if (otp && typeof otp === 'string' && /^\d{6}$/.test(otp)) { setOtpCode(otp); setDevOtp(true) }
      } catch { /* production: endpoint not available */ }
    },
    onError: (e: unknown) => setErrMsg(apiMessage(e, 'Could not send the code. The sender may need to add your phone number or email address.')),
  })

  const downloadCopy = async () => {
    try {
      const r = await apiClient.get(`/api/v1/sign/${token}/pdf`, { responseType: 'blob' })
      const url = URL.createObjectURL(r.data as Blob)
      const a = document.createElement('a'); a.href = url; a.download = `${contract?.contractNumber ?? 'contract'}.pdf`; a.click()
      URL.revokeObjectURL(url)
    } catch (e) { setErrMsg(apiMessage(e, 'Could not download the PDF.')) }
  }

  const submitMut = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/sign/${token}/submit`, { otpCode, signatureData, consent }),
    onSuccess: (r) => { setResult(r.data?.data ?? r.data); setStep('done') },
    onError: (e: unknown) => setErrMsg(apiMessage(e, 'Incorrect OTP — please try again or request a new one.')),
  })

  const declineMut = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/sign/${token}/decline`, { reason: declineReason }),
    onSuccess: () => setStep('declined'),
    onError: (e: unknown) => setErrMsg(apiMessage(e, 'Failed to record declination')),
  })

  const postCommentMut = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/sign/${token}/comment`, {
      comment: commentText, clauseRef: clauseRef || null, isAmendmentRequest: isAmendment,
    }),
    onSuccess: () => {
      setCommentText(''); setClauseRef(''); setIsAmendment(false); setErrMsg('')
      // FIX: was missing entirely — the comment saved correctly on the
      // backend (confirmed by the 200 response reaching here at all) but
      // the on-screen comments list is just a snapshot from the initial
      // GET /contract fetch, which nothing was ever telling to refresh.
      // Without this, a genuinely successful post looked indistinguishable
      // from a silently swallowed failure until the page was manually reloaded.
      queryClient.invalidateQueries({ queryKey: ['public-contract', token] })
    },
    onError: (e: unknown) => setErrMsg(apiMessage(e, 'Failed to post comment')),
  })

  // ─── Shared styles ─────────────────────────────────────────────────────────────

  const inp: React.CSSProperties = { width: '100%', padding: '10px 14px', border: '1.5px solid var(--hf-border)', borderRadius: 10, fontSize: 14, boxSizing: 'border-box', background: 'var(--hf-surface)', outline: 'none' }

  // ─── Loading ──────────────────────────────────────────────────────────────────

  if (step === 'loading' && !isError) {
    return (
      <div style={{ minHeight: '100vh', background: 'var(--hf-surface-muted)', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
        <div style={{ textAlign: 'center', color: 'var(--hf-text-faint)' }}>
          <div style={{ width: 40, height: 40, border: '3px solid var(--hf-border)', borderTopColor: 'var(--hf-primary)', borderRadius: '50%', animation: 'spin 0.8s linear infinite', margin: '0 auto 16px' }} />
          <div>Loading your contract…</div>
          <style>{`@keyframes spin { to { transform: rotate(360deg) } }`}</style>
        </div>
      </div>
    )
  }

  // ─── Error state ──────────────────────────────────────────────────────────────

  if (step === 'error') {
    return (
      <div style={{ minHeight: '100vh', background: 'var(--hf-surface-muted)', display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 20 }}>
        <div style={{ maxWidth: 480, textAlign: 'center' }}>
          <div style={{ width: 60, height: 60, borderRadius: '50%', background: 'var(--hf-danger-soft)', display: 'flex', alignItems: 'center', justifyContent: 'center', margin: '0 auto 20px' }}>
            <AlertTriangle size={28} style={{ color: 'var(--hf-danger-text)' }} />
          </div>
          <h2 style={{ fontSize: 20, fontWeight: 700, color: 'var(--hf-text)', marginBottom: 8 }}>{problem.title}</h2>
          <p style={{ fontSize: 14, color: 'var(--hf-text-muted)', lineHeight: 1.7 }}>{problem.advice}</p>
        </div>
      </div>
    )
  }

  // ─── Declined state ───────────────────────────────────────────────────────────

  if (step === 'declined') {
    return (
      <div style={{ minHeight: '100vh', background: 'var(--hf-surface-muted)', display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 20 }}>
        <div style={{ maxWidth: 480, textAlign: 'center' }}>
          <div style={{ width: 60, height: 60, borderRadius: '50%', background: 'var(--hf-warning-soft)', display: 'flex', alignItems: 'center', justifyContent: 'center', margin: '0 auto 20px' }}>
            <X size={28} style={{ color: 'var(--hf-warning-text)' }} />
          </div>
          <h2 style={{ fontSize: 20, fontWeight: 700, color: 'var(--hf-text)', marginBottom: 8 }}>Declination recorded</h2>
          <p style={{ fontSize: 14, color: 'var(--hf-text-muted)', lineHeight: 1.7 }}>
            Your decision has been recorded and the contract sender has been notified.
            {declineReason && <><br /><br /><strong>Your reason:</strong> {declineReason}</>}
          </p>
        </div>
      </div>
    )
  }

  // ─── Done / fully signed ─────────────────────────────────────────────────────

  if (step === 'done') {
    const isFullyExecuted = result?.fullyExecuted ?? contract?.alreadySigned
    return (
      <div style={{ minHeight: '100vh', background: 'var(--hf-surface-muted)', display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 20 }}>
        <div style={{ maxWidth: 540, width: '100%' }}>
          <div style={{ background: 'var(--hf-surface)', borderRadius: 16, padding: 36, textAlign: 'center', border: '1px solid var(--hf-border)', boxShadow: '0 4px 24px rgba(0,0,0,0.06)' }}>
            <div style={{ width: 64, height: 64, borderRadius: '50%', background: 'var(--hf-success-soft-strong)', display: 'flex', alignItems: 'center', justifyContent: 'center', margin: '0 auto 20px' }}>
              <CheckCircle size={32} style={{ color: 'var(--hf-success-text-strong)' }} />
            </div>
            <h2 style={{ fontSize: 22, fontWeight: 800, color: 'var(--hf-text)', marginBottom: 8 }}>
              {contract?.alreadySigned && !result ? 'Already signed' : 'Contract signed'}
            </h2>
            <p style={{ fontSize: 14, color: 'var(--hf-text-muted)', lineHeight: 1.7, marginBottom: 20 }}>
              {result?.message ?? 'Your signature has been recorded.'}
            </p>

            {isFullyExecuted ? (
              <div style={{ padding: '14px 18px', background: 'var(--hf-success-soft)', border: '1px solid var(--hf-success-border)', borderRadius: 10, fontSize: 14, color: 'var(--hf-success-text-strong)', fontWeight: 600, marginBottom: 20 }}>
                ✓ All parties have signed — the contract is fully executed.
              </div>
            ) : (
              <div style={{ padding: '14px 18px', background: 'var(--hf-info-soft)', border: '1px solid var(--hf-info-border)', borderRadius: 10, fontSize: 14, color: 'var(--hf-info-text)', marginBottom: 20 }}>
                Awaiting the remaining parties to sign.
              </div>
            )}

            <div style={{ background: 'var(--hf-surface-muted)', borderRadius: 10, padding: '14px 18px', textAlign: 'left', fontSize: 13 }}>
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(160px, 1fr))', gap: 8 }}>
                {[
                  { l: 'Contract',   v: contract?.title        },
                  { l: 'Reference',  v: contract?.contractNumber },
                  { l: 'Signed by',  v: result?.partyName ?? contract?.myDetails?.fullName },
                  { l: 'Signed at',  v: result?.signedAt ? fmtDT(result.signedAt) : contract?.signedAt ? fmtDT(contract.signedAt) : '—' },
                ].map(({ l, v }) => (
                  <div key={l}>
                    <div style={{ fontSize: 10, color: 'var(--hf-text-faint)', fontWeight: 700, textTransform: 'uppercase', marginBottom: 2 }}>{l}</div>
                    <div style={{ fontWeight: 600, color: 'var(--hf-text)' }}>{v}</div>
                  </div>
                ))}
              </div>
            </div>

            <p style={{ fontSize: 12, color: 'var(--hf-text-faint)', marginTop: 20 }}>
              Your signature, the time, your IP address and your device are recorded in the contract's audit trail.
            </p>
          </div>
        </div>
      </div>
    )
  }

  if (!contract) return null

  const turnNote = turnMessage(waitingOn(contract.myDetails, contract.otherParties))
  const dest = codeDestination(contract.myDetails.phoneMasked, contract.myDetails.email)

  // ─── Main signing flow ────────────────────────────────────────────────────────

  return (
    <div style={{ minHeight: '100vh', background: 'var(--hf-surface-muted)' }}>
      {/* Top bar: the company that sent the contract, so the signer knows who is asking */}
      <div style={{ background: safeAccent(contract.senderAccent) ?? 'var(--hf-primary)', padding: '14px 20px', display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: 6 }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
          {isDataImage(contract.senderLogo)
            ? <img src={contract.senderLogo!} alt={contract.senderName ?? 'Company logo'} style={{ height: 32, maxWidth: 160, objectFit: 'contain' }} />
            : <FileText size={20} style={{ color: 'var(--hf-text-on-solid)' }} />}
          <span style={{ fontSize: 16, fontWeight: 700, color: 'var(--hf-text-on-solid)' }}>{contract.senderName ?? 'HandyFlow'}</span>
          <span style={{ fontSize: 12, color: 'var(--hf-on-brand-muted)', marginLeft: 8 }}>{contract.senderName ? 'Secure signing with HandyFlow' : 'Secure signing'}</span>
        </div>
        <div style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: 12, color: 'var(--hf-on-brand-muted)' }}>
          <Clock size={13} />
          <span>{timeLeft}</span>
        </div>
      </div>

      {/* Content */}
      <div style={{ maxWidth: 760, margin: '0 auto', padding: '28px 20px' }}>

        {/* Where you are */}
        <ol aria-label="Signing progress" style={{ display: 'flex', gap: 8, listStyle: 'none', margin: '0 0 16px', padding: 0, flexWrap: 'wrap' }}>
          {progressSteps(step).map((it, i) => (
            <li key={it.id} aria-current={it.state === 'current' ? 'step' : undefined}
              style={{ flex: '1 1 140px', display: 'flex', alignItems: 'center', gap: 8, padding: '8px 12px', borderRadius: 10, fontSize: 13, fontWeight: 600,
                background: it.state === 'current' ? 'var(--hf-info-soft)' : 'var(--hf-surface)', border: '1px solid var(--hf-border)',
                color: it.state === 'done' ? 'var(--hf-success-text-strong)' : it.state === 'current' ? 'var(--hf-info-text)' : 'var(--hf-text-faint)' }}>
              <span style={{ width: 22, height: 22, borderRadius: '50%', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', fontSize: 12, border: '1.5px solid currentColor' }}>
                {it.state === 'done' ? '✓' : i + 1}
              </span>
              {it.label}
            </li>
          ))}
        </ol>

        {/* Contract header card */}
        <div style={{ background: 'var(--hf-surface)', borderRadius: 14, border: '1px solid var(--hf-border)', padding: '22px 24px', marginBottom: 16 }}>
          <div style={{ display: 'flex', alignItems: 'flex-start', justifyContent: 'space-between', marginBottom: 12, flexWrap: 'wrap', gap: 8 }}>
            <div>
              <div style={{ fontSize: 20, fontWeight: 800, color: 'var(--hf-text)', marginBottom: 4 }}>{contract.title}</div>
              <div style={{ fontSize: 13, color: 'var(--hf-text-muted)' }}>
                {contract.contractNumber} · {TYPE_LABEL[contract.contractType] ?? contract.contractType}
              </div>
            </div>
            <div style={{ background: 'var(--hf-info-soft)', color: 'var(--hf-info-text)', padding: '5px 12px', borderRadius: 20, fontSize: 12, fontWeight: 700, flexShrink: 0 }}>
              Pending your signature
            </div>
          </div>

          {/* Contract metadata */}
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(150px, 1fr))', gap: 10, marginBottom: 14 }}>
            {[
              { l: 'Start date', v: fmtDate(contract.startDate) },
              { l: 'End date',   v: fmtDate(contract.endDate)   },
              { l: 'Value',      v: fmtR(contract.valueAmount, contract.currency) ?? '—' },
            ].map(({ l, v }) => (
              <div key={l} style={{ background: 'var(--hf-surface-muted)', borderRadius: 8, padding: '8px 12px' }}>
                <div style={{ fontSize: 10, color: 'var(--hf-text-faint)', fontWeight: 700, textTransform: 'uppercase', marginBottom: 2 }}>{l}</div>
                <div style={{ fontSize: 13, fontWeight: 600, color: 'var(--hf-text)' }}>{v}</div>
              </div>
            ))}
          </div>

          {/* Contract body toggle */}
          <button onClick={() => setShowBody(!showBody)} style={{ display: 'flex', alignItems: 'center', gap: 6, background: 'none', border: 'none', cursor: 'pointer', color: 'var(--hf-primary-text)', fontSize: 13, fontWeight: 600, padding: 0 }}>
            {showBody ? <ChevronUp size={15} /> : <ChevronDown size={15} />}
            {showBody ? 'Hide contract body' : 'Read the full contract'}
          </button>

          {showBody && (
            <div style={{ marginTop: 14, border: '1px solid var(--hf-border)', borderRadius: 10, padding: '18px 20px', maxHeight: 480, overflowY: 'auto', fontSize: 14, lineHeight: 1.9, color: 'var(--hf-text-secondary)' }}
              dangerouslySetInnerHTML={{ __html: sanitizeHtml(contract.bodyHtml) }}
            />
          )}

          {contract.bodyHash && (
            <div style={{ marginTop: 10, fontSize: 11, color: 'var(--hf-text-faint)', fontFamily: 'monospace' }}>
              Body hash (SHA-256): {contract.bodyHash.slice(0, 20)}…
            </div>
          )}
        </div>

        {/* Parties card */}
        <div style={{ background: 'var(--hf-surface)', borderRadius: 14, border: '1px solid var(--hf-border)', padding: '22px 24px', marginBottom: 16 }}>
          <div style={{ fontWeight: 700, fontSize: 15, color: 'var(--hf-text)', marginBottom: 14 }}>Signing Parties</div>

          {/* My details */}
          <div style={{ marginBottom: 12, padding: '12px 16px', background: 'var(--hf-info-soft)', border: '1px solid var(--hf-info-border)', borderRadius: 10 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
              <div style={{ width: 34, height: 34, borderRadius: '50%', background: 'var(--hf-info)', display: 'flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                <User size={16} style={{ color: 'var(--hf-text-on-solid)' }} />
              </div>
              <div style={{ flex: 1 }}>
                <div style={{ fontWeight: 700, fontSize: 14, color: 'var(--hf-text)' }}>
                  {contract.myDetails.fullName}
                  <span style={{ marginLeft: 6, background: 'var(--hf-info-soft-strong)', color: 'var(--hf-info-text)', padding: '1px 8px', borderRadius: 20, fontSize: 10, fontWeight: 700 }}>You</span>
                </div>
                <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>
                  {contract.myDetails.partyRole}
                  {contract.myDetails.companyName && ` · ${contract.myDetails.companyName}`}
                  {dest.channel !== 'NONE' && ` · code to ${dest.channel === 'SMS' ? contract.myDetails.phoneMasked : 'your email'}`}
                </div>
              </div>
              <div style={{ fontSize: 12, fontWeight: 700, color: contract.myDetails.signingStatus === 'SIGNED' ? 'var(--hf-success-text-strong)' : 'var(--hf-warning-text)' }}>
                {contract.myDetails.signingStatus === 'SIGNED' ? '✓ Signed' : 'Awaiting your signature'}
              </div>
            </div>
          </div>

          {/* Other parties */}
          {contract.otherParties.map((p, i) => (
            <div key={i} style={{ padding: '10px 16px', border: '1px solid var(--hf-border)', borderRadius: 10, marginBottom: 8, display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                <div style={{ width: 32, height: 32, borderRadius: '50%', background: 'var(--hf-surface-sunken)', display: 'flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                  <User size={14} style={{ color: 'var(--hf-text-muted)' }} />
                </div>
                <div>
                  <div style={{ fontWeight: 600, fontSize: 13, color: 'var(--hf-text)' }}>
                    {p.fullName}
                    {p.companyName && <span style={{ fontSize: 11, color: 'var(--hf-text-faint)', marginLeft: 5 }}>({p.companyName})</span>}
                  </div>
                  <div style={{ fontSize: 11, color: 'var(--hf-text-faint)' }}>
                    {p.partyRole} · sign order {p.signingOrder}
                  </div>
                </div>
              </div>
              <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                {p.signingStatus === 'SIGNED' ? (
                  <>
                    <CheckCircle size={13} style={{ color: 'var(--hf-success-text-strong)' }} />
                    <span style={{ fontSize: 12, color: 'var(--hf-success-text-strong)', fontWeight: 600 }}>Signed</span>
                    {p.signedAt && <span style={{ fontSize: 11, color: 'var(--hf-text-faint)' }}>{fmtDT(p.signedAt)}</span>}
                  </>
                ) : (
                  <>
                    <Clock size={13} style={{ color: 'var(--hf-warning-text)' }} />
                    <span style={{ fontSize: 12, color: 'var(--hf-warning-text)', fontWeight: 600 }}>Pending</span>
                  </>
                )}
              </div>
            </div>
          ))}
        </div>

        {/* Comments card */}
        <div style={{ background: 'var(--hf-surface)', borderRadius: 14, border: '1px solid var(--hf-border)', padding: '22px 24px', marginBottom: 16 }}>
          <button onClick={() => setShowComments(!showComments)} style={{ display: 'flex', alignItems: 'center', gap: 7, background: 'none', border: 'none', cursor: 'pointer', color: 'var(--hf-text-secondary)', fontSize: 14, fontWeight: 600, padding: 0, width: '100%', justifyContent: 'space-between' }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 7 }}>
              <MessageSquare size={15} style={{ color: 'var(--hf-primary-text)' }} />
              Comments & Amendment Requests
              {contract.comments.length > 0 && (
                <span style={{ background: 'var(--hf-indigo-soft)', color: 'var(--hf-primary-text)', padding: '1px 8px', borderRadius: 20, fontSize: 11, fontWeight: 700 }}>
                  {contract.comments.length}
                </span>
              )}
            </div>
            {showComments ? <ChevronUp size={14} style={{ color: 'var(--hf-text-faint)' }} /> : <ChevronDown size={14} style={{ color: 'var(--hf-text-faint)' }} />}
          </button>

          {showComments && (
            <div style={{ marginTop: 16 }}>
              {/* Existing comments */}
              {contract.comments.length > 0 && (
                <div style={{ display: 'flex', flexDirection: 'column', gap: 8, marginBottom: 16 }}>
                  {contract.comments.map(cm => (
                    <div key={cm.id} style={{ padding: '10px 14px', background: cm.isAmendmentRequest ? 'var(--hf-warning-soft)' : 'var(--hf-surface-muted)', border: `1px solid ${cm.isAmendmentRequest ? 'var(--hf-warning-border)' : 'var(--hf-border)'}`, borderRadius: 8 }}>
                      <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 4 }}>
                        <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                          <span style={{ fontWeight: 600, fontSize: 12, color: 'var(--hf-text)' }}>{cm.authorName}</span>
                          <span style={{ fontSize: 10, color: 'var(--hf-text-faint)' }}>{cm.authorRole}</span>
                          {cm.isAmendmentRequest && <span style={{ background: 'var(--hf-warning-soft-strong)', color: 'var(--hf-warning-text)', padding: '1px 7px', borderRadius: 20, fontSize: 10, fontWeight: 700 }}>Amendment request</span>}
                        </div>
                        <span style={{ fontSize: 11, color: 'var(--hf-text-faint)' }}>{fmtDT(cm.createdAt)}</span>
                      </div>
                      {cm.clauseRef && <div style={{ fontSize: 11, color: 'var(--hf-text-muted)', marginBottom: 3 }}>Re: {cm.clauseRef}</div>}
                      <div style={{ fontSize: 13, color: 'var(--hf-text-secondary)', lineHeight: 1.6 }}>{cm.comment}</div>
                    </div>
                  ))}
                </div>
              )}

              {/* Post comment form */}
              <div style={{ border: '1px solid var(--hf-border)', borderRadius: 10, padding: '14px 16px' }}>
                <div style={{ fontSize: 13, fontWeight: 600, color: 'var(--hf-text-secondary)', marginBottom: 10 }}>Post a comment or request an amendment</div>
                <textarea value={commentText} onChange={e => setCommentText(e.target.value)} rows={3}
                  placeholder="Write your comment or describe the amendment you are requesting…"
                  style={{ ...inp, resize: 'vertical', marginBottom: 10 }} />
                <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(200px, 1fr))', gap: 10, marginBottom: 10 }}>
                  <div>
                    <label style={{ display: 'block', fontSize: 12, fontWeight: 600, color: 'var(--hf-text-secondary)', marginBottom: 3 }}>Clause reference (optional)</label>
                    <input value={clauseRef} onChange={e => setClauseRef(e.target.value)} placeholder="e.g. Clause 4.1" style={inp} />
                  </div>
                  <div style={{ display: 'flex', alignItems: 'flex-end', paddingBottom: 2 }}>
                    <label style={{ display: 'flex', alignItems: 'center', gap: 7, fontSize: 13, fontWeight: 500, color: 'var(--hf-text-secondary)', cursor: 'pointer' }}>
                      <input type="checkbox" checked={isAmendment} onChange={e => setIsAmendment(e.target.checked)} />
                      Flag as amendment request
                    </label>
                  </div>
                </div>
                <div style={{ display: 'flex', justifyContent: 'flex-end' }}>
                  <button disabled={!commentText.trim() || postCommentMut.isPending} onClick={() => postCommentMut.mutate()}
                    style={{ display: 'flex', alignItems: 'center', gap: 6, background: !commentText.trim() ? 'var(--hf-text-faint)' : 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 8, padding: '9px 18px', fontSize: 13, fontWeight: 600, cursor: 'pointer' }}>
                    <Send size={13} />{postCommentMut.isPending ? 'Posting…' : 'Post Comment'}
                  </button>
                </div>
              </div>
            </div>
          )}
        </div>

        {/* Signing action card */}
        {!contract.alreadySigned && (
          <div style={{ background: 'var(--hf-surface)', borderRadius: 14, border: '1px solid var(--hf-border)', padding: '24px', marginBottom: 16 }}>
            {step === 'review' && (
              <>
                <div style={{ fontWeight: 700, fontSize: 16, color: 'var(--hf-text)', marginBottom: 6 }}>Ready to sign?</div>
                <p style={{ fontSize: 13, color: 'var(--hf-text-muted)', marginBottom: 16, lineHeight: 1.7 }}>
                  Review the contract above, then click <strong>Sign with a code</strong>. A 6-digit code will be sent to <strong>{dest.text || 'you'}</strong>.
                  {' '}<button type="button" onClick={downloadCopy} style={{ background: 'none', border: 'none', padding: 0, cursor: 'pointer', color: 'var(--hf-primary-text)', textDecoration: 'underline', fontSize: 13 }}>Download a PDF copy</button>
                </p>
                {turnNote && (
                  <div role="note" style={{ marginBottom: 16, padding: '10px 14px', background: 'var(--hf-warning-soft)', border: '1px solid var(--hf-warning-border)', borderRadius: 8, fontSize: 13, color: 'var(--hf-warning-text-deep)' }}>
                    {turnNote}
                  </div>
                )}
                {errMsg && <div style={{ marginBottom: 14, padding: '10px 12px', background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)', borderRadius: 8, fontSize: 13, color: 'var(--hf-danger-text)' }}>{errMsg}</div>}
                <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap' }}>
                  <button onClick={() => requestOtpMut.mutate()} disabled={requestOtpMut.isPending || !!turnNote || dest.channel === 'NONE'}
                    style={{ flex: '1 1 200px', display: 'flex', alignItems: 'center', justifyContent: 'center', gap: 8, background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 10, padding: '14px', fontSize: 15, fontWeight: 700, cursor: turnNote ? 'not-allowed' : 'pointer', opacity: turnNote ? 0.55 : 1 }}>
                    <Shield size={18} />{requestOtpMut.isPending ? 'Sending code…' : 'Sign with a code'}
                  </button>
                  <button onClick={() => setShowDecline(true)}
                    style={{ padding: '14px 20px', background: 'var(--hf-surface)', color: 'var(--hf-danger-text)', border: '1px solid var(--hf-danger-border)', borderRadius: 10, fontSize: 14, fontWeight: 600, cursor: 'pointer' }}>
                    Decline
                  </button>
                </div>
              </>
            )}

            {step === 'sign' && (
              <>
                <div style={{ fontWeight: 700, fontSize: 16, color: 'var(--hf-text)', marginBottom: 6 }}>Enter your OTP</div>
                <p style={{ fontSize: 13, color: 'var(--hf-text-muted)', marginBottom: 18, lineHeight: 1.7 }}>
                  A 6-digit code was sent to <strong>{dest.text}</strong>. Enter it below to sign. The code expires in 10 minutes.
                </p>

                <div style={{ marginBottom: 20 }}>
                  <input
                    autoFocus value={otpCode}
                    onChange={e => setOtpCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
                    placeholder="000000" maxLength={6}
                    style={{ ...inp, fontSize: 28, letterSpacing: '0.4em', textAlign: 'center', fontWeight: 700, padding: '16px' }}
                  />
                  {devOtp && (
                    <div style={{ marginTop: 8, padding: '6px 12px', background: 'var(--hf-warning-soft)', border: '1px solid var(--hf-warning-border)', borderRadius: 7, fontSize: 12, color: 'var(--hf-warning-text-deep)', fontWeight: 600, textAlign: 'center' }}>
                      Dev mode — OTP auto-filled (SMS not yet configured)
                    </div>
                  )}
                </div>

                <div style={{ marginBottom: 20 }}>
                  <SignatureCanvas onCapture={setSignatureData} />
                </div>

                <label style={{ display: 'flex', gap: 10, alignItems: 'flex-start', padding: '12px 16px', background: 'var(--hf-surface-muted)', border: '1px solid var(--hf-border)', borderRadius: 8, fontSize: 13, color: 'var(--hf-text)', marginBottom: 18, lineHeight: 1.6, cursor: 'pointer' }}>
                  <input type="checkbox" checked={consent} onChange={e => setConsent(e.target.checked)} aria-label="I agree to sign electronically" style={{ marginTop: 3 }} />
                  <span>I have read this contract and I agree to sign it electronically with this code and my signature.</span>
                </label>

                {errMsg && <div style={{ marginBottom: 14, padding: '10px 12px', background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)', borderRadius: 8, fontSize: 13, color: 'var(--hf-danger-text)' }}>{errMsg}</div>}

                <div style={{ display: 'flex', gap: 10 }}>
                  <button onClick={() => { setStep('review'); setErrMsg('') }} style={{ padding: '13px 20px', background: 'var(--hf-surface)', color: 'var(--hf-text-secondary)', border: '1px solid var(--hf-border)', borderRadius: 10, fontSize: 14, cursor: 'pointer' }}>
                    Back
                  </button>
                  <button disabled={otpCode.length < 6 || !consent || submitMut.isPending} onClick={() => submitMut.mutate()}
                    style={{ flex: 1, display: 'flex', alignItems: 'center', justifyContent: 'center', gap: 8, background: otpCode.length >= 6 && consent ? 'var(--hf-success-solid-strong)' : 'var(--hf-text-faint)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 10, padding: '13px', fontSize: 15, fontWeight: 700, cursor: otpCode.length >= 6 && consent ? 'pointer' : 'not-allowed' }}>
                    <CheckCircle size={18} />{submitMut.isPending ? 'Signing…' : 'Confirm & Sign'}
                  </button>
                </div>
                <div style={{ textAlign: 'center', marginTop: 12 }}>
                  <button onClick={() => requestOtpMut.mutate()} disabled={requestOtpMut.isPending}
                    style={{ background: 'none', border: 'none', cursor: 'pointer', fontSize: 12, color: 'var(--hf-text-muted)', textDecoration: 'underline' }}>
                    Resend code
                  </button>
                </div>
              </>
            )}
          </div>
        )}

        {/* Footer */}
        <div style={{ textAlign: 'center', fontSize: 11, color: 'var(--hf-text-faint)', lineHeight: 1.6 }}>
          <Shield size={12} style={{ verticalAlign: 'middle', marginRight: 4 }} />
          Secured by HandyFlow · Every signature is recorded in the contract's audit trail
        </div>
      </div>

      {/* Decline modal */}
      {showDecline && (
        <div style={{ position: 'fixed', inset: 0, background: 'rgba(15,23,42,0.5)', display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 1000, padding: 20 }}>
          <div style={{ background: 'var(--hf-surface)', borderRadius: 16, padding: 28, width: '100%', maxWidth: 440, boxShadow: '0 20px 60px rgba(0,0,0,0.18)' }}>
            <h3 style={{ margin: '0 0 12px', fontSize: 17, fontWeight: 700, color: 'var(--hf-danger-text)' }}>Decline to Sign</h3>
            <div style={{ marginBottom: 16, padding: '10px 14px', background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)', borderRadius: 8, fontSize: 13, color: 'var(--hf-danger-text-strong)' }}>
              This will formally record your refusal. The contract sender will be notified.
            </div>
            <div style={{ marginBottom: 18 }}>
              <label style={{ display: 'block', fontSize: 12, fontWeight: 600, color: 'var(--hf-text-secondary)', marginBottom: 4 }}>Reason (optional but recommended)</label>
              <textarea autoFocus value={declineReason} onChange={e => setDeclineReason(e.target.value)} rows={3}
                placeholder="e.g. Terms in Clause 4 are unacceptable. Please revise and resend."
                style={{ ...inp, resize: 'vertical' }} />
            </div>
            {errMsg && <div style={{ marginBottom: 12, padding: '9px 12px', background: 'var(--hf-danger-soft)', borderRadius: 8, fontSize: 13, color: 'var(--hf-danger-text)' }}>{errMsg}</div>}
            <div style={{ display: 'flex', gap: 10, justifyContent: 'flex-end' }}>
              <button onClick={() => setShowDecline(false)} style={{ padding: '9px 18px', border: '1px solid var(--hf-border)', borderRadius: 9, background: 'var(--hf-surface)', fontSize: 13, cursor: 'pointer', color: 'var(--hf-text-secondary)' }}>Cancel</button>
              <button disabled={declineMut.isPending} onClick={() => declineMut.mutate()}
                style={{ padding: '9px 22px', background: 'var(--hf-danger)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 9, fontSize: 14, fontWeight: 700, cursor: 'pointer' }}>
                {declineMut.isPending ? 'Declining…' : 'Confirm Decline'}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
