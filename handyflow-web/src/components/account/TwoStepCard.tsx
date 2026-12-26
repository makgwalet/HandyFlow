// src/components/account/TwoStepCard.tsx — two-step sign-in on the profile page: turn on, move to another phone, new recovery codes, turn off.
import { useState } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { ATTENTION_KEY, CHECKLIST_KEY, accountApi, type TwoStepSecret } from '../../api/account.api'
import { PasswordField, TextField } from '../ui/fields'
import { StepTitle, Wrong } from '../../pages/auth/parts'
import { RecoveryCodes, ScanAndConfirm } from '../../pages/auth/TwoStep'
import { day, useAttention } from './AccountNotices'

type Task = 'on' | 'move' | 'codes' | 'off'
const ASK: Record<Task, { title: string; button: string }> = {
  on: { title: 'First, your password', button: 'Continue' }, move: { title: 'Move to another phone', button: 'Continue' },
  codes: { title: 'Make new recovery codes', button: 'Make new codes' }, off: { title: 'Turn off two-step sign-in', button: 'Turn off' },
}

export function TwoStepCard() {
  const qc = useQueryClient()
  const { data } = useAttention()
  const [task, setTask] = useState<Task | null>(null)
  const [secret, setSecret] = useState<TwoStepSecret | null>(null)
  const [codes, setCodes] = useState<string[] | null>(null)
  const [password, setPassword] = useState('')
  const [code, setCode] = useState('')
  const [said, setSaid] = useState('')

  const refresh = () => { void qc.invalidateQueries({ queryKey: ATTENTION_KEY }); void qc.invalidateQueries({ queryKey: CHECKLIST_KEY }) }
  const close = (words = '') => { setTask(null); setSecret(null); setCodes(null); setPassword(''); setCode(''); go.reset(); confirm.reset(); setSaid(words) }
  const go = useMutation({
    mutationFn: async () => {
      if (task === 'codes') setCodes(await accountApi.newCodes(password, code))
      else if (task === 'off') await accountApi.twoStepOff(password, code)
      else setSecret(await accountApi.twoStepSetup(password, task === 'move' ? code : undefined))
    },
    onSuccess: () => { if (task === 'off') close('Two-step sign-in is off.'); if (task === 'off' || task === 'codes') refresh() },
  })
  const confirm = useMutation({ mutationFn: (c: string) => accountApi.twoStepConfirm(c), onSuccess: r => { setSecret(null); setCodes(r); refresh() } })

  const s = data?.twoStep
  if (codes) return <RecoveryCodes level={2} codes={codes} done={() => close('Two-step sign-in is on.')} />
  if (secret) return <ScanAndConfirm level={2} secret={secret} busy={confirm.isPending} error={confirm.error} confirm={c => confirm.mutate(c)} />
  if (task) return (
    <form className="hf-form" onSubmit={e => { e.preventDefault(); go.mutate() }}>
      <StepTitle level={2}>{ASK[task].title}</StepTitle>
      <PasswordField label="Your password" autoComplete="current-password" value={password} onChange={setPassword} required />
      {task !== 'on' && <TextField label="Code from the app, or a recovery code" value={code} onChange={setCode} autoComplete="one-time-code" maxLength={14} required />}
      <Wrong error={go.error} />
      <div className="hf-form-actions"><button type="button" className="hf-btn secondary" onClick={() => close()}>Cancel</button><button type="submit" className="hf-btn primary" disabled={go.isPending || !password || (task !== 'on' && !code.trim())}>{go.isPending ? 'One moment…' : ASK[task].button}</button></div>
    </form>
  )
  return (
    <div className="hf-form">
      <p role="status">{said || (s ? s.on ? 'On. You need a code from your authenticator app to sign in.' : 'Off. Only your password protects your account.' : 'Loading…')}</p>
      {s && !s.on && s.required && <p className="hint">Your role needs it{s.due ? ` from ${day(s.due)}` : ''}, because you can manage people or money.</p>}
      {s?.on && <p className="hint">{s.recoveryCodesLeft} of 10 recovery codes left.</p>}
      <div className="hf-form-actions" style={{ justifyContent: 'flex-start' }}>
        {s && !s.on && <button type="button" className="hf-btn primary" style={{ flex: '0 0 auto' }} onClick={() => { setSaid(''); setTask('on') }}>Turn on two-step sign-in</button>}
        {s?.on && <>
          <button type="button" className="hf-btn secondary" onClick={() => { setSaid(''); setTask('move') }}>Move to another phone</button>
          <button type="button" className="hf-btn secondary" onClick={() => { setSaid(''); setTask('codes') }}>New recovery codes</button>
          {!s.required && <button type="button" className="hf-btn secondary" onClick={() => { setSaid(''); setTask('off') }}>Turn off</button>}
        </>}
      </div>
    </div>
  )
}
