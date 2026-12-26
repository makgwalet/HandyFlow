import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { accountApi, type Consent } from '../../api/account.api'
import { Wrong } from '../../pages/auth/parts'

const KEY = ['marketing-consents'] as const

/** News from HandyFlow, by channel. A tick is saved at once, and taking it away is as easy as giving it. */
export function ConsentCard() {
  const qc = useQueryClient()
  const { data } = useQuery<Consent[]>({ queryKey: KEY, queryFn: accountApi.consents })
  const save = useMutation({ mutationFn: accountApi.setConsents, onSuccess: r => qc.setQueryData(KEY, r) })
  return (
    <div className="hf-form">
      <p className="hint">Messages about your account, such as invoices and security, do not depend on this.</p>
      {(Array.isArray(data) ? data : []).map(c => (
        <label key={c.channel} className="hf-tick"><input type="checkbox" checked={c.granted} disabled={save.isPending} onChange={e => save.mutate({ [c.channel]: e.target.checked })} /><span>{c.wording}</span></label>
      ))}
      <span role="status" className="hint">{save.isSuccess ? 'Saved' : ''}</span>
      <Wrong error={save.error} />
    </div>
  )
}
