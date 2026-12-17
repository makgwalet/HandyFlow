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
import { kv, queue } from './lib/shared'
import { sendHeld } from './lib/offlineSync'
import { sell } from './api/pos'
import { LockScreen } from './components/LockScreen'
import { idleExpired } from './lib/lock'
import { blockContextMenu, setFullScreen } from './lib/kiosk'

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
  const locked = useSession((s) => s.locked)
  const lock = useSession((s) => s.lock)
  const lockAfter = useSettings((s) => s.settings.lockAfterMinutes)
  const kiosk = useSettings((s) => s.settings.kiosk)
  const signedIn = !!user

  async function sendQueued() {
    if (!useSession.getState().token) return
    const r = await sendHeld(queue, kv, useSettings.getState().settings.offline, async (body) => ({ number: (await sell(tillId, body, String(body.clientTransactionId))).transactionNumber }))
    setHeld(queue.held())
    if (r.sent || r.failed || r.held) setSendNote(`Sent ${r.sent} offline sale${r.sent === 1 ? '' : 's'}${r.held ? `, ${r.held} held for a manager` : ''}${r.failed ? `, ${r.failed} refused: see Unsent sales` : ''}.`)
  }
  const conn = useConnection(tillId, () => { void sendQueued() })

  useEffect(() => {
    const on = () => setExpired(true)
    window.addEventListener('pos:session-expired', on)
    return () => window.removeEventListener('pos:session-expired', on)
  }, [])

  // Idle lock: any touch, click or key counts as activity; the check runs every 15 seconds.
  useEffect(() => {
    if (!signedIn || !lockAfter) return
    let last = Date.now()
    const seen = () => { last = Date.now() }
    const evs = ['pointerdown', 'keydown', 'touchstart'] as const
    evs.forEach((e) => window.addEventListener(e, seen, true))
    const t = setInterval(() => { if (idleExpired(last, Date.now(), lockAfter)) lock() }, 15_000)
    return () => { evs.forEach((e) => window.removeEventListener(e, seen, true)); clearInterval(t) }
  }, [signedIn, lockAfter, lock])

  useEffect(() => { void setFullScreen(kiosk); return blockContextMenu(kiosk) }, [kiosk])

  if (!user || expired) return <Login expired={expired && !!user} held={held.count} onDone={() => { setExpired(false); setHeld(queue.held()); void sendQueued() }} />

  const tabs: [Tab, string][] = [['till', 'Till'], ['sales', 'Sales'], ['queue', `Unsent sales${held.count ? ` (${held.count})` : ''}`], ['shift', 'Shift'], ...(can('POS_READ') ? [['manage', 'Manage'] as [Tab, string]] : []), ['settings', 'Settings']]
  return (
    <div className="shell">
      {locked && <LockScreen />}
      <div className="bar" {...(locked ? ({ inert: '' } as object) : {})}>
        <b>HandyFlow POS</b>
        <span className={`tag ${conn.online ? 'on' : 'off'}`}>{conn.online ? 'Online' : 'Offline'}</span>
        {held.count > 0 && <span className="tag warn">{held.count} unsent</span>}
        <span className="grow" />
        {tabs.map(([k, label]) => <button key={k} className={tab === k ? 'primary' : ''} onClick={() => setTab(k)}>{label}</button>)}
        <button onClick={lock} aria-label="Lock the till">Lock</button>
        <span>{user.name}</span>
        <button onClick={signOut}>Sign out</button>
      </div>
      {sendNote && <div className="msg ok" role="status" style={{ margin: 8 }}>{sendNote} <button onClick={() => setSendNote(null)}>OK</button></div>}
      <div className="main" {...(locked ? ({ inert: '' } as object) : {})}>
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
