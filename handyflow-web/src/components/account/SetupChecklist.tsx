// src/components/account/SetupChecklist.tsx — the first things to do for a new company. What is on it depends on its size and modules; the server decides.
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Circle, CircleCheck, CircleMinus } from 'lucide-react'
import { CHECKLIST_KEY, signupApi, type SetupChecklist as List, type StepState } from '../../api/account.api'
import { usePermission } from '../../hooks/usePermission'
import { errorMessage } from '../../store/toast.store'
import '../../pages/billing/billing.css'
import '../../pages/auth/auth.css'

const MARK = { OPEN: Circle, DONE: CircleCheck, SKIPPED: CircleMinus }
const FEW = 5

export function SetupChecklist() {
  const may = usePermission('ONBOARDING_MANAGE')
  const qc = useQueryClient()
  const { data } = useQuery<List>({ queryKey: CHECKLIST_KEY, queryFn: signupApi.checklist, enabled: may, retry: false })
  const [all, setAll] = useState(false)
  const set = useMutation({ mutationFn: (v: { key: string; state: StepState }) => signupApi.setStep(v.key, v.state), onSuccess: l => qc.setQueryData(CHECKLIST_KEY, l) })

  const items = Array.isArray(data?.items) ? data.items : []
  const open = items.filter(i => i.state === 'OPEN')
  if (!data || open.length === 0) return null   // nothing to set up, or all of it is done
  const shown = all ? items : open.slice(0, FEW)
  return (
    <section className="hf-setup" aria-labelledby="setup-title">
      <div className="hf-setup-head">
        <h2 id="setup-title">Set up your business</h2>
        <span className="hint">{data.done} of {data.total} done</span>
      </div>
      <progress className="hf-progress" max={data.total} value={data.done} aria-label="Setup progress" />
      {set.isError && <div role="alert" className="hf-say bad">{errorMessage(set.error)}</div>}
      <ul>
        {shown.map(i => {
          const Mark = MARK[i.state]
          return (
            <li key={i.key} className={i.state}>
              <span className="mark"><Mark size={20} aria-hidden="true" /><span className="hf-sr-only">{i.state === 'DONE' ? 'Done:' : i.state === 'SKIPPED' ? 'Skipped:' : 'To do:'}</span></span>
              <span><strong>{i.title}</strong>
                {i.state === 'OPEN' && <span className="hint">{i.why}{!i.mine && ' Someone with more rights has to do this.'}{!i.must && ' Optional.'}</span>}</span>
              <span className="do">
                {i.state === 'OPEN' && i.mine && <Link to={i.path} className="hf-btn primary">Start<span className="hf-sr-only">: {i.title}</span></Link>}
                {i.state === 'OPEN' && i.canSkip && <button type="button" className="hf-btn secondary" disabled={set.isPending} onClick={() => set.mutate({ key: i.key, state: 'SKIPPED' })}>Skip<span className="hf-sr-only">: {i.title}</span></button>}
                {i.state !== 'OPEN' && !i.seen && <button type="button" className="hf-btn secondary" disabled={set.isPending} onClick={() => set.mutate({ key: i.key, state: 'OPEN' })}>Put back<span className="hf-sr-only">: {i.title}</span></button>}
              </span>
            </li>
          )
        })}
      </ul>
      {(open.length > FEW || items.length > open.length) && <button type="button" className="hf-btn secondary" aria-expanded={all} onClick={() => setAll(v => !v)}>{all ? 'Show less' : `Show all ${items.length} steps`}</button>}
    </section>
  )
}
