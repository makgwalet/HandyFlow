import { useCallback, useEffect, useRef, useState } from 'react'
import { addMovement, movements, type Movement } from '../api/pos'
import { errorText } from '../api/client'
import { newId } from '../lib/id'
import { rand } from '../lib/money'
import { MOVEMENT_LABEL, movementProblem, type MovementType } from '../lib/movement'

/** Cash taken out of or put into the drawer during a shift. The server keeps the record; one key per attempt stops a double tap saving twice. */
export function Movements({ sessionId, online }: { sessionId: string; online: boolean }) {
  const [list, setList] = useState<Movement[]>([])
  const [type, setType] = useState<MovementType>('DROP')
  const [amount, setAmount] = useState(''); const [reason, setReason] = useState('')
  const [error, setError] = useState<string | null>(null); const [busy, setBusy] = useState(false)
  const key = useRef(newId())

  const load = useCallback(async () => { try { setList(await movements(sessionId)) } catch { /* shown on save */ } }, [sessionId])
  useEffect(() => { if (online) void load() }, [online, load])

  async function save() {
    const why = movementProblem(type, amount, reason)
    if (why) { setError(why); return }
    setBusy(true); setError(null)
    try {
      await addMovement(sessionId, { type, amount: Number(amount), reason: reason.trim() || null, clientKey: key.current })
      key.current = newId(); setAmount(''); setReason(''); await load()
    } catch (e) { setError(errorText(e, 'The entry was not saved')) } finally { setBusy(false) }
  }

  return (
    <section aria-label="Cash movements" style={{ marginTop: 16 }}>
      <h3>Cash in and out</h3>
      <div className="pay" role="group" aria-label="Type">
        {(Object.keys(MOVEMENT_LABEL) as MovementType[]).map((t) => <button key={t} className={type === t ? 'sel' : ''} aria-pressed={type === t} onClick={() => setType(t)}>{MOVEMENT_LABEL[t]}</button>)}
      </div>
      <label htmlFor="mv-a">Amount (R)</label><input id="mv-a" inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} />
      <label htmlFor="mv-r">Reason{type === 'PAID_OUT' ? '' : ' (optional)'}</label><input id="mv-r" value={reason} onChange={(e) => setReason(e.target.value)} />
      <button style={{ marginTop: 8, width: '100%' }} disabled={busy || !online} onClick={save}>Save entry</button>
      {error && <div className="msg bad" role="alert">{error}</div>}
      {list.length > 0 && (
        <ul style={{ listStyle: 'none', padding: 0, marginTop: 8 }} aria-label="Entries this shift">
          {list.map((m) => <li key={m.id}>{MOVEMENT_LABEL[m.type as MovementType] ?? m.type} · {rand(m.amount)}{m.reason ? ` · ${m.reason}` : ''}</li>)}
        </ul>
      )}
    </section>
  )
}
