import { useState } from 'react'
import { queue } from '../lib/shared'
import { rand } from '../lib/money'

/** Offline sales kept on this till. A refused sale can be tried again or, with a reason that is logged, set aside. */
export function Queue({ online, sendNow, onChange }: { online: boolean; sendNow: () => Promise<void>; onChange: () => void }) {
  const [tick, setTick] = useState(0)
  const [busy, setBusy] = useState(false)
  const [why, setWhy] = useState<Record<string, string>>({}); const [error, setError] = useState<string | null>(null)
  const items = queue.list(); const log = queue.log()
  const refresh = () => { setTick(tick + 1); onChange() }

  async function send() { setBusy(true); try { await sendNow() } finally { setBusy(false); refresh() } }

  return (
    <div className="panel">
      <h2>Unsent sales</h2>
      <p>Sales taken while offline stay here until the server accepts them. Nothing is lost if the app is closed.</p>
      <button className="primary" disabled={!online || busy || !items.some((s) => s.status === 'PENDING')} onClick={send}>{busy ? 'Sending…' : 'Send now'}</button>
      {!online && <div className="msg warn">Offline. They will be sent when the connection is back.</div>}
      {error && <div className="msg bad" role="alert">{error}</div>}
      <table>
        <thead><tr><th>Slip</th><th>Time</th><th>State</th><th className="n">Total</th><th /></tr></thead>
        <tbody>
          {items.map((s) => (
            <tr key={s.id}>
              <td>{s.number}{s.sentAs ? ` → ${s.sentAs}` : ''}</td><td>{new Date(s.at).toLocaleString('en-ZA')}</td>
              <td>{s.status === 'PENDING' ? 'Waiting to be sent' : s.status === 'SENT' ? `Sent${s.note ? `. ${s.note}` : ''}` : s.status === 'HELD' ? `Held for a manager: ${s.error ?? ''}` : `Refused: ${s.error ?? ''}`}</td><td className="n">{rand(s.total)}</td>
              <td className="n">
                {s.status === 'FAILED' && (
                  <>
                    <button onClick={() => { queue.retry(s.id); refresh() }}>Try again</button>{' '}
                    <input aria-label={`Reason for setting aside ${s.number}`} placeholder="Reason" style={{ width: 160 }} value={why[s.id] ?? ''} onChange={(e) => setWhy({ ...why, [s.id]: e.target.value })} />{' '}
                    <button className="danger" onClick={() => { if (queue.discard(s.id, why[s.id] ?? '')) { setError(null); refresh() } else setError('Say why the sale is being set aside') }}>Set aside</button>
                  </>
                )}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      {items.length === 0 && <p>Nothing is waiting.</p>}
      {log.length > 0 && <><h3>Set aside</h3><ul>{log.map((l) => <li key={l.id}>{l.number}: {l.reason} ({new Date(l.at).toLocaleString('en-ZA')})</li>)}</ul></>}
    </div>
  )
}
