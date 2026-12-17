import { useCallback, useEffect, useState } from 'react'
import { closeSession, currentSession, openSession, posSettings, type CashSession } from '../api/pos'
import { Movements } from '../components/Movements'
import { errorText } from '../api/client'
import { parseAmount, rand } from '../lib/money'
import { useSettings } from '../store/settings'
import { kv, queue } from '../lib/shared'
import { saveShift } from '../lib/shift'

export function Shift({ online }: { online: boolean }) {
  const tillId = useSettings((s) => s.settings.tillId)
  const [s, setS] = useState<CashSession | null | undefined>(undefined)
  const [amount, setAmount] = useState(''); const [notes, setNotes] = useState('')
  const [error, setError] = useState<string | null>(null); const [busy, setBusy] = useState(false)
  const held = queue.held()
  const [moves, setMoves] = useState(false)
  useEffect(() => { if (online) void posSettings().then((x) => setMoves(x.cashMovements)).catch(() => setMoves(false)) }, [online])

  const load = useCallback(async () => { try { const c = await currentSession(tillId); saveShift(kv, c?.id ?? null); setS(c); setError(null) } catch (e) { setError(errorText(e)) } }, [tillId])
  useEffect(() => { void load() }, [load])

  async function act(kind: 'open' | 'close') {
    const v = parseAmount(amount)
    if (v == null) { setError(kind === 'open' ? 'Enter the opening float, for example 500.00' : 'Enter the cash you counted in the drawer, for example 1250.50'); return }
    setBusy(true); setError(null)
    try {
      if (kind === 'open') { const o = await openSession(tillId, v, notes.trim() || null); saveShift(kv, o.id); setS(o) }
      else if (s) { await closeSession(s.id, v, notes.trim() || null); saveShift(kv, null); setS(null) }
      setAmount(''); setNotes('')
    } catch (e) { setError(errorText(e)) } finally { setBusy(false) }
  }

  if (s === undefined) return <p>{error ?? 'Loading…'}</p>
  return (
    <div className="panel card" style={{ margin: '2vh auto' }}>
      <h2>{s ? `Shift ${s.sessionNumber}` : 'No shift is open'}</h2>
      {!online && <div className="msg warn">Offline. A shift can be opened or closed only when connected.</div>}
      {s ? (
        <>
          <p>Opened by {s.openedByName}. Float {rand(s.openingFloat)} · {s.transactionCount} sales · {rand(s.totalSales)}</p>
          {held.count > 0 && <div className="msg bad" role="alert">This till still holds {held.count} unsent offline sale{held.count === 1 ? '' : 's'}. Send them (Unsent sales) before closing, or they will miss this shift.</div>}
          {moves && <Movements sessionId={s.id} online={online} />}
          <label htmlFor="cnt" style={{ marginTop: 16 }}>Cash counted in the drawer (R)</label>
          <input id="cnt" inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} />
          <label htmlFor="nt">Notes (optional)</label><input id="nt" value={notes} onChange={(e) => setNotes(e.target.value)} />
          <button className="danger" style={{ marginTop: 12, width: '100%' }} disabled={busy || !online || held.count > 0} onClick={() => act('close')}>Close shift</button>
        </>
      ) : (
        <>
          <label htmlFor="flt">Opening float (R)</label>
          <input id="flt" inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} />
          <label htmlFor="nt2">Notes (optional)</label><input id="nt2" value={notes} onChange={(e) => setNotes(e.target.value)} />
          <button className="primary" style={{ marginTop: 12, width: '100%' }} disabled={busy || !online} onClick={() => act('open')}>Open shift</button>
        </>
      )}
      {error && <div className="msg bad" role="alert">{error}</div>}
    </div>
  )
}
