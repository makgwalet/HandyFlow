import { useState } from 'react'
import { lookupCard } from '../api/pos'
import { errorText } from '../api/client'
import { emptyLeg, splitRemaining, type LegInput, type LegMethod, type Mode, type PayInput } from '../lib/pay'
import { rand } from '../lib/money'
import { methodLabel } from '../lib/payment'

interface Props {
  value: PayInput
  onChange: (v: PayInput) => void
  total: number
  online: boolean
  cardsOn: boolean
  hasCustomer: boolean
  change: number | null
}

const MODES: { mode: Mode; label: string; needsOnline: boolean }[] = [
  { mode: 'SINGLE', label: 'One payment', needsOnline: false }, { mode: 'SPLIT', label: 'Split', needsOnline: true },
  { mode: 'ACCOUNT', label: 'On account', needsOnline: true }, { mode: 'GIFT_CARD', label: 'Gift card', needsOnline: true },
]
const LEG_METHODS: LegMethod[] = ['CASH', 'CARD', 'EFT']

export function PayPanel({ value: v, onChange, total, online, cardsOn, hasCustomer, change }: Props) {
  const [cardMsg, setCardMsg] = useState<string | null>(null); const [checking, setChecking] = useState(false)
  const set = (p: Partial<PayInput>) => onChange({ ...v, ...p })
  const setLeg = (i: number, p: Partial<LegInput>) => set({ legs: v.legs.map((l, j) => (j === i ? { ...l, ...p } : l)) })

  async function checkCard() {
    if (!v.giftCode.trim()) { setCardMsg('Enter the gift card code'); return }
    setChecking(true); setCardMsg(null)
    try {
      const c = await lookupCard(v.giftCode.trim())
      set({ giftBalance: Number(c.balance) })
      setCardMsg(c.problem ?? `${c.maskedCode} holds ${rand(c.balance)}`)
    } catch (e) { set({ giftBalance: null }); setCardMsg(errorText(e, 'That card could not be checked')) } finally { setChecking(false) }
  }

  return (
    <div>
      <div className="pay" role="group" aria-label="How the customer pays" style={{ gridTemplateColumns: 'repeat(4, 1fr)' }}>
        {MODES.filter((m) => m.mode !== 'GIFT_CARD' || cardsOn).map((m) => (
          <button key={m.mode} className={v.mode === m.mode ? 'sel' : ''} aria-pressed={v.mode === m.mode} disabled={m.needsOnline && !online}
            onClick={() => onChange({ ...v, mode: m.mode, legs: m.mode === 'SPLIT' && v.legs.length < 2 ? [emptyLeg('CASH'), emptyLeg('CARD')] : v.legs })}>{m.label}</button>
        ))}
      </div>

      {v.mode === 'SINGLE' && (
        <>
          <div className="pay" role="group" aria-label="Method">
            {LEG_METHODS.map((m) => <button key={m} className={v.method === m ? 'sel' : ''} aria-pressed={v.method === m} disabled={!online && m !== 'CASH'} onClick={() => set({ method: m })}>{methodLabel(m)}</button>)}
          </div>
          {v.method === 'CASH' ? (
            <><label htmlFor="tend">Cash handed over (R)</label><input id="tend" inputMode="decimal" value={v.tendered} onChange={(e) => set({ tendered: e.target.value })} />
              {change != null && <div className="msg ok" role="status">Change {rand(change)}</div>}</>
          ) : (
            <><label htmlFor="ref">Approval or reference (not the card number)</label><input id="ref" value={v.ref} autoComplete="off" onChange={(e) => set({ ref: e.target.value })} /></>
          )}
        </>
      )}

      {v.mode === 'SPLIT' && (
        <div aria-label="Split payment">
          {v.legs.map((l, i) => (
            <div key={i} style={{ display: 'grid', gridTemplateColumns: '90px 1fr', gap: 6, marginBottom: 6 }}>
              <select aria-label={`Part ${i + 1} method`} value={l.method} onChange={(e) => setLeg(i, { method: e.target.value as LegMethod })}>{LEG_METHODS.map((m) => <option key={m} value={m}>{methodLabel(m)}</option>)}</select>
              <input aria-label={`Part ${i + 1} amount`} inputMode="decimal" placeholder="Amount" value={l.amount} onChange={(e) => setLeg(i, { amount: e.target.value })} />
              {l.method === 'CASH'
                ? <><span /><input aria-label={`Part ${i + 1} cash handed over`} inputMode="decimal" placeholder="Cash handed over (if more)" value={l.tendered} onChange={(e) => setLeg(i, { tendered: e.target.value })} /></>
                : <><span /><input aria-label={`Part ${i + 1} reference`} placeholder="Approval or reference" autoComplete="off" value={l.ref} onChange={(e) => setLeg(i, { ref: e.target.value })} /></>}
            </div>
          ))}
          <div style={{ display: 'flex', gap: 6 }}>
            <button onClick={() => set({ legs: [...v.legs, emptyLeg('EFT')] })} disabled={v.legs.length >= 4}>Add part</button>
            <button onClick={() => set({ legs: v.legs.slice(0, -1) })} disabled={v.legs.length <= 2}>Remove part</button>
            <button onClick={() => { const r = splitRemaining(v.legs.slice(0, -1), total); setLeg(v.legs.length - 1, { amount: r > 0 ? r.toFixed(2) : '' }) }}>Last part = rest</button>
          </div>
          <div className="msg warn" role="status">Left to cover: {rand(splitRemaining(v.legs, total))}</div>
          {change != null && change > 0 && <div className="msg ok" role="status">Change {rand(change)}</div>}
        </div>
      )}

      {v.mode === 'ACCOUNT' && <div className={`msg ${hasCustomer ? 'ok' : 'warn'}`}>{hasCustomer ? 'This sale will be put on the customer’s account.' : 'Choose the customer above to put this sale on their account.'}</div>}

      {v.mode === 'GIFT_CARD' && (
        <>
          <label htmlFor="gc">Gift card code</label>
          <div style={{ display: 'flex', gap: 6 }}>
            <input id="gc" value={v.giftCode} autoComplete="off" onChange={(e) => { set({ giftCode: e.target.value, giftBalance: null }); setCardMsg(null) }} />
            <button onClick={checkCard} disabled={checking}>{checking ? 'Checking…' : 'Check balance'}</button>
          </div>
          {cardMsg && <div className="msg warn" role="status">{cardMsg}</div>}
          <div style={{ fontSize: 13, color: 'var(--muted)' }}>The card must cover the whole sale.</div>
        </>
      )}
    </div>
  )
}
