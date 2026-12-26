// src/components/account/AccountNotices.tsx — what still waits for this person: their address, two-step sign-in, a new version of the documents.
// Shown on the dashboard and in the shell. A failure shows nothing: it must never stand in the way of the work.
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ATTENTION_KEY, accountApi, legalApi, type Attention } from '../../api/account.api'
import { errorMessage } from '../../store/toast.store'
import '../../pages/billing/billing.css'
import '../../pages/auth/auth.css'

/** Five minutes old at most; cleared when an address is confirmed, a document accepted or two-step sign-in changes. */
export function useAttention() {
  const q = useQuery<Attention>({ queryKey: ATTENTION_KEY, queryFn: accountApi.attention, staleTime: 5 * 60 * 1000, retry: false })
  // A mocked client in another page's test may answer with something else.
  return { ...q, data: Array.isArray(q.data?.documents) && q.data.twoStep ? q.data : undefined }
}

export const day = (iso: string) => new Date(iso).toLocaleDateString('en-ZA', { day: 'numeric', month: 'long', year: 'numeric' })

export function AccountNotices() {
  const qc = useQueryClient()
  const { data: a } = useAttention()
  const send = useMutation({ mutationFn: accountApi.sendVerification })
  const accept = useMutation({ mutationFn: (ids: string[]) => legalApi.accept(ids), onSuccess: () => qc.invalidateQueries({ queryKey: ATTENTION_KEY }) })
  const [now] = useState(() => Date.now())
  if (!a) return null
  const later = a.emailCheckFrom && new Date(a.emailCheckFrom).getTime() > now ? a.emailCheckFrom : null
  return (
    <div className="hf-notices">
      {!a.emailVerified && (
        <div className="hf-say warn">
          <span role="status">{send.isSuccess ? 'We sent you a new link. Look in your spam folder too.' : send.isError ? errorMessage(send.error) : later
            ? `Please confirm your email address before ${day(later)}. From then on you need it to invite people, send documents to customers and pay.`
            : 'Confirm your email address to invite people, send documents to customers and pay. The link is in our welcome email.'}</span>
          {!send.isSuccess && <button type="button" className="hf-btn secondary" disabled={send.isPending} onClick={() => send.mutate()}>{send.isPending ? 'Sending…' : 'Send a new link'}</button>}
        </div>
      )}
      {a.twoStep.required && !a.twoStep.on && (
        <div className="hf-say info">
          <span>{a.twoStep.due ? `Your role needs two-step sign-in from ${day(a.twoStep.due)}. It takes about two minutes.` : 'Protect your account with two-step sign-in. You can manage people or money, so a password alone is thin.'}</span>
          <Link to="/profile#two-step" className="hf-btn secondary">Set it up</Link>
        </div>
      )}
      {a.twoStep.on && a.twoStep.recoveryCodesLeft <= 2 && (
        <div className="hf-say warn"><span>You have {a.twoStep.recoveryCodesLeft === 0 ? 'no recovery codes' : a.twoStep.recoveryCodesLeft === 1 ? 'one recovery code' : 'two recovery codes'} left.</span><Link to="/profile#two-step" className="hf-btn secondary">Make new ones</Link></div>
      )}
      {a.documents.length > 0 && (
        <div className="hf-say info">
          <span>{accept.isError ? errorMessage(accept.error) : <>We published {a.documents.length > 1 ? 'new versions of our ' : 'a new version of our '}
            {a.documents.map((d, i) => <span key={d.id}>{i > 0 && ' and our '}<Link to={d.type === 'TERMS' ? '/terms' : '/privacy'} target="_blank">{d.title}<span className="hf-sr-only"> (opens in a new tab)</span></Link></span>)}. Please read {a.documents.length > 1 ? 'them' : 'it'}.</>}</span>
          <button type="button" className="hf-btn secondary" disabled={accept.isPending} onClick={() => accept.mutate(a.documents.map(d => d.id))}>I accept</button>
        </div>
      )}
    </div>
  )
}
