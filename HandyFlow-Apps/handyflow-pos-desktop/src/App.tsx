import { useEffect, useState } from 'react'
import { useSession } from './store/session'
import { Login } from './pages/Login'
import { Shift } from './pages/Shift'
import { Till } from './pages/Till'
import { Sales } from './pages/Sales'
import { Queue } from './pages/Queue'
import { Settings } from './pages/Settings'
import { Manage } from './pages/Manage'
import { useSettings } from './store/settings'
import { useConnection } from './lib/useConnection'
import { queue } from './lib/shared'
import { sell } from './api/pos'

type Tab = 'till' | 'sales' | 'queue' | 'shift' | 'manage' | 'settings'

export function App() {
  const user = useSession((s) => s.user)
  const signOut = useSession((s) => s.signOut)
  const can = useSession((s) => s.can)
  const tillId = useSettings((s) => s.settings.tillId)
  const [tab, setTab] = useState<Tab>('till')
  const [expired, setExpired] = useState(false)
  const [held, setHeld] = useState(queue.held())
  const [sendNote, setSendNote] = useState<string | null>(null)

  async function sendQueued() {
    if (!useSession.getState().token) return
    const r = await queue.drain(async (body) => ({ number: (await sell(tillId, body, String(body.clientTransactionId))).transactionNumber }))
    setHeld(queue.held())
    if (r.sent || r.failed) setSendNote(`Sent ${r.sent} offline sale${r.sent === 1 ? '' : 's'}${r.failed ? `, ${r.failed} refused: see Unsent sales` : ''}.`)
  }
  const conn = useConnection(tillId, () => { void sendQueued() })

  useEffect(() => {
    const on = () => setExpired(true)
    window.addEventListener('pos:session-expired', on)
    return () => window.removeEventListener('pos:session-expired', on)
  }, [])

  if (!user || expired) return <Login expired={expired && !!user} held={held.count} onDone={() => { setExpired(false); setHeld(queue.held()); void sendQueued() }} />

  const tabs: [Tab, string][] = [['till', 'Till'], ['sales', 'Sales'], ['queue', `Unsent sales${held.count ? ` (${held.count})` : ''}`], ['shift', 'Shift'], ...(can('POS_READ') ? [['manage', 'Manage'] as [Tab, string]] : []), ['settings', 'Settings']]
  return (
    <div className="shell">
      <div className="bar">
        <b>HandyFlow POS</b>
        <span className={`tag ${conn.online ? 'on' : 'off'}`}>{conn.online ? 'Online' : 'Offline'}</span>
        {held.count > 0 && <span className="tag warn">{held.count} unsent</span>}
        <span className="grow" />
        {tabs.map(([k, label]) => <button key={k} className={tab === k ? 'primary' : ''} onClick={() => setTab(k)}>{label}</button>)}
        <span>{user.name}</span>
        <button onClick={signOut}>Sign out</button>
      </div>
      {sendNote && <div className="msg ok" role="status" style={{ margin: 8 }}>{sendNote} <button onClick={() => setSendNote(null)}>OK</button></div>}
      <div className="main">
        {tab === 'till' && (can('POS_SELL') ? <Till online={conn.online} markConnection={conn.mark} onQueued={() => setHeld(queue.held())} /> : <p>You do not have the right to sell.</p>)}
        {tab === 'sales' && <Sales online={conn.online} />}
        {tab === 'queue' && <Queue online={conn.online} sendNow={async () => { await sendQueued(); setHeld(queue.held()) }} onChange={() => setHeld(queue.held())} />}
        {tab === 'shift' && <Shift online={conn.online} />}
        {tab === 'manage' && (can('POS_READ') ? <Manage online={conn.online} /> : <p>You do not have the right to see reports.</p>)}
        {tab === 'settings' && <Settings />}
      </div>
    </div>
  )
}
