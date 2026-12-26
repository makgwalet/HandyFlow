// src/pages/billing/RemoveModulePage.tsx — removing a module in three screens: what stops, take your data, confirm. The reason is asked afterwards and may be left empty.
import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { useMutation } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { usePermission } from '../../hooks/usePermission'
import { MODULE_ROUTES } from '../../navigation/modules'
import { useCatalogue, useConfirm, usePreview, useRemovalImpact, useUndo, type ChangeResult } from './billing.api'
import { dateText, dayBefore, impactLines, rand } from './billing.format'
import { ButtonLink, Failure, Loaded, MoneyTable, NoRight, Notice, StepHeading } from './parts'

export function RemoveModulePage() {
  const { moduleKey = '' } = useParams()
  const canManage = usePermission('BILLING_MANAGE'), catalogue = useCatalogue(), impact = useRemovalImpact(moduleKey), confirm = useConfirm()
  const preview = usePreview({ kind: 'REMOVE_MODULE', moduleKey }, canManage && !confirm.isSuccess)
  const [step, setStep] = useState(1)
  const name = catalogue.data?.modules.find(m => m.key === moduleKey)?.shortName ?? impact.data?.moduleName ?? moduleKey
  const keep = <ButtonLink to="/billing/applications">Keep {name}</ButtonLink>

  if (!canManage) return <NoRight what={`remove ${name}`} />
  if (confirm.data) return <Removed r={confirm.data} name={name} />

  return (
    <section className="hf-bill-panel">
      <p className="hf-bill-muted" style={{ marginBottom: 6 }}>Remove {name}, step {step} of 3</p>
      <Loaded query={preview} what="what this changes">{r => {
        const last = r.changes[0] && dayBefore(r.changes[0].effectiveOn)   // the last day it can be used
        if (step === 1) return (
          <>
            <StepHeading key="1">What stops</StepHeading>
            {last && <p style={{ marginBottom: 12 }}>You can use {name} as usual until {dateText(last)}. After that it closes, and nothing more is charged for it.</p>}
            <Loaded query={impact} what="what it touches">{i => <ul className="hf-bill-list">{impactLines(i, name).map(l => <li key={l}>{l}</li>)}</ul>}</Loaded>
            <p style={{ marginTop: 12 }}>Nothing is deleted. Your records come back if you add {name} again.</p>
            <div className="hf-bill-actions" style={{ marginTop: 16, justifyContent: 'flex-end' }}>{keep}<button type="button" className="hf-btn primary" onClick={() => setStep(2)}>Continue</button></div>
          </>
        )
        if (step === 2) return (
          <>
            <StepHeading key="2">Take a copy, if you want one</StepHeading>
            <p style={{ marginBottom: 12 }}>You do not have to: your records are kept either way. If you want your own copy, open {name} and use Export on its lists and reports{last ? ` by ${dateText(last)}` : ''}.</p>
            {MODULE_ROUTES[moduleKey] && <p><Link to={MODULE_ROUTES[moduleKey].route} target="_blank" rel="noopener">Open {name} in a new tab</Link></p>}
            <div className="hf-bill-actions" style={{ marginTop: 16, justifyContent: 'flex-end' }}><button type="button" className="hf-btn secondary" onClick={() => setStep(1)}>Back</button>{keep}<button type="button" className="hf-btn primary" onClick={() => setStep(3)}>Continue</button></div>
          </>
        )
        return (
          <>
            <StepHeading key="3">Remove {name}{last ? ` after ${dateText(last)}` : ''}?</StepHeading>
            <MoneyTable result={r} vatPercent={catalogue.data?.vatPercent} />
            <p className="hf-bill-muted" style={{ marginTop: 12 }}>There is no refund for days already paid. You can change your mind until {last ? dateText(last) : 'it closes'}.</p>
            {confirm.isError && <div style={{ marginTop: 12 }}><Failure error={confirm.error} /><button type="button" className="hf-btn secondary" onClick={() => { confirm.reset(); void preview.refetch() }}>Look again</button></div>}
            <div className="hf-bill-actions" style={{ marginTop: 16, justifyContent: 'flex-end' }}><button type="button" className="hf-btn secondary" onClick={() => setStep(2)}>Back</button>{keep}<button type="button" className="hf-btn danger" disabled={confirm.isPending || preview.isFetching} onClick={() => confirm.mutate(r.quoteId)}>{confirm.isPending ? 'Removing' : `Remove ${name}`}</button></div>
          </>
        )
      }}</Loaded>
    </section>
  )
}

function Removed({ r, name }: { r: ChangeResult; name: string }) {
  const change = r.changes[0], undo = useUndo()
  const [reason, setReason] = useState('')
  const send = useMutation({ mutationFn: () => apiClient.post(`/api/v1/billing/changes/${change.id}/reason`, { reason: reason.trim() }) })
  if (undo.isSuccess) return <section className="hf-bill-panel"><StepHeading key="stays">{name} stays</StepHeading><Notice tone="ok" role="status"><span>The removal was taken back. Nothing changes.</span></Notice><ButtonLink to="/billing/applications" kind="primary">Back to your applications</ButtonLink></section>
  return (
    <section className="hf-bill-panel">
      <StepHeading>{name} ends on {dateText(dayBefore(change.effectiveOn))}</StepHeading>
      <Notice tone="ok" role="status"><span>Until then you can use it as usual. Next month comes to {rand(r.next.incVat)} incl. VAT ({rand(r.next.exVat)} excl. VAT).</span></Notice>
      <Failure error={undo.error} />
      <div className="hf-bill-actions" style={{ marginBottom: 20 }}>
        {change.status === 'SCHEDULED' && <button type="button" className="hf-btn secondary" disabled={undo.isPending} onClick={() => undo.mutate(change.id)}>Undo</button>}
        <ButtonLink to="/billing/applications" kind="primary">Back to your applications</ButtonLink>
      </div>
      {send.isSuccess ? <p role="status">Thank you. We read every answer.</p> : (
        <form onSubmit={e => { e.preventDefault(); send.mutate() }}>
          <label className="hf-bill-field"><span>Why did you remove it? You do not have to say.</span><textarea rows={3} maxLength={500} value={reason} onChange={e => setReason(e.target.value)} /></label>
          <Failure error={send.error} />
          <div className="hf-bill-actions" style={{ marginTop: 10 }}><button type="submit" className="hf-btn secondary" disabled={!reason.trim() || send.isPending}>Send</button></div>
        </form>
      )}
    </section>
  )
}
