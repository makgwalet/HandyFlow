import { useState } from 'react'
import { useSettings, type TillSettings } from '../store/settings'
import { offlineSetupProblem } from '../lib/offline'
import { lockMinutesProblem } from '../lib/lock'
import { kv, storageStatus } from '../lib/shared'
import { deviceId } from '../lib/diskkv'
import { parseAmount } from '../lib/money'
import { useSession } from '../store/session'
import { registerOfflineDevice, offlineSettings } from '../api/pos'
import { errorText } from '../api/client'
import { loadServerOffline, saveServerOffline } from '../lib/offlineServer'
import { newDeviceName } from '../lib/deviceName'

const num = (t: string): number | null => { const v = parseAmount(t); return v != null && v > 0 ? v : null }

export function Settings() {
  const { settings: s, save } = useSettings()
  const can = useSession((x) => x.can)
  const admin = can('POS_ADMIN')
  const [o, setO] = useState({ maxSale: s.offline.maxSaleValue?.toString() ?? '', maxTotal: s.offline.maxTotalValue?.toString() ?? '', maxSales: s.offline.maxSales?.toString() ?? '', age: s.offline.maxSnapshotAgeHours?.toString() ?? '' })
  const [saved, setSaved] = useState(false)
  const set = (p: Partial<TillSettings>) => { save(p); setSaved(true) }
  const saveOffline = (enabled: boolean, deviceCode: string) => {
    save({ offline: { enabled, deviceCode: deviceCode.trim(), maxSaleValue: num(o.maxSale), maxTotalValue: num(o.maxTotal), maxSales: num(o.maxSales) != null ? Math.floor(num(o.maxSales) as number) : null, maxSnapshotAgeHours: num(o.age) } })
    setSaved(true)
  }
  const [lockError, setLockError] = useState<string | null>(null)
  const problem = offlineSetupProblem(s.offline)
  const [reg, setReg] = useState<{ ok: boolean; text: string } | null>(null)
  const serverCache = loadServerOffline(kv)
  async function registerThisTill() {
    setReg(null)
    try {
      const d = await registerOfflineDevice({ clientDeviceId: deviceId(kv), code: s.offline.deviceCode.trim().toUpperCase(), name: newDeviceName(s.tillId), tillId: s.tillId || null })
      setReg({ ok: true, text: `This till is registered as ${d.code}.` })
    } catch (e) { setReg({ ok: false, text: errorText(e, 'Could not register this till') }) }
  }
  async function checkServer() {
    setReg(null)
    try { const r = await offlineSettings(); saveServerOffline(kv, r); setReg({ ok: true, text: r.ready ? 'The server has offline selling on, with all limits set.' : r.enabled ? 'The server has offline selling on but a limit is missing.' : 'The server has offline selling switched off.' }) }
    catch (e) { setReg({ ok: false, text: errorText(e, 'Could not ask the server') }) }
  }

  return (
    <div className="panel card" style={{ maxWidth: 640 }}>
      <h2>This till</h2>
      <label htmlFor="srv">Server</label><input id="srv" value={s.serverUrl} onChange={(e) => set({ serverUrl: e.target.value })} />
      <label htmlFor="till">Till (only if the business runs several tills)</label><input id="till" value={s.tillId} onChange={(e) => set({ tillId: e.target.value.trim() })} />
      <h3>Slips</h3>
      <label htmlFor="pm">Print with</label>
      <select id="pm" value={s.printMode} onChange={(e) => set({ printMode: e.target.value as TillSettings['printMode'] })}>
        <option value="system">System print (any printer with a driver)</option><option value="escpos">Receipt printer, direct (ESC/POS)</option><option value="none">Do not print</option>
      </select>
      <label htmlFor="pt">Printer port or share (for direct printing: COM3, LPT1 or \\localhost\ReceiptPrinter)</label>
      <input id="pt" value={s.printerTarget} onChange={(e) => set({ printerTarget: e.target.value })} />
      <label htmlFor="pp">Paper</label>
      <select id="pp" value={s.paper} onChange={(e) => set({ paper: Number(e.target.value) as 80 | 58 })}><option value={80}>80 mm</option><option value={58}>58 mm</option></select>
      <label><input type="checkbox" style={{ width: 'auto', minHeight: 0 }} checked={s.drawerOnCash} onChange={(e) => set({ drawerOnCash: e.target.checked })} /> Open the cash drawer with the slip of a cash sale (direct printing only)</label>
      <label htmlFor="dp">Drawer connected to</label>
      <select id="dp" value={s.drawerPin} onChange={(e) => set({ drawerPin: Number(e.target.value) as 0 | 1 })}><option value={0}>Pin 2 (most drawers)</option><option value={1}>Pin 5</option></select>

      <h3>Offline selling</h3>
      <p>Cash only, with the last downloaded prices. It stays off until the owner has set every limit. {admin ? '' : 'Only an administrator can change these.'}</p>
      {serverCache && <div className="msg" role="status">The server's limits are in use on this till{serverCache.ready ? '' : ' (offline selling is not ready on the server)'}. They are set by the owner under Manage, Offline. The figures below are only used until the server has been asked.</div>}
      <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
        <button onClick={checkServer}>Check with the server</button>
        {admin && <button onClick={registerThisTill} disabled={!/^[A-Za-z0-9]{2,8}$/.test(s.offline.deviceCode)}>Register this till with the server</button>}
      </div>
      {reg && <div className={`msg ${reg.ok ? 'ok' : 'bad'}`} role={reg.ok ? 'status' : 'alert'}>{reg.text}</div>}
      {problem && <div className="msg warn" role="status">{problem}</div>}
      <fieldset disabled={!admin} style={{ border: 0, padding: 0 }}>
        <label htmlFor="dc">This till's short code (2 to 8 letters or digits, different on every till)</label>
        <input id="dc" defaultValue={s.offline.deviceCode} onBlur={(e) => saveOffline(s.offline.enabled, e.target.value)} />
        <label htmlFor="ms">Most one offline sale may be worth (R)</label><input id="ms" inputMode="decimal" value={o.maxSale} onChange={(e) => setO({ ...o, maxSale: e.target.value })} />
        <label htmlFor="mt">Most this till may hold unsent (R)</label><input id="mt" inputMode="decimal" value={o.maxTotal} onChange={(e) => setO({ ...o, maxTotal: e.target.value })} />
        <label htmlFor="mc">Most unsent sales this till may hold</label><input id="mc" inputMode="numeric" value={o.maxSales} onChange={(e) => setO({ ...o, maxSales: e.target.value })} />
        <label htmlFor="ma">How old the prices may be (hours)</label><input id="ma" inputMode="decimal" value={o.age} onChange={(e) => setO({ ...o, age: e.target.value })} />
        <label><input type="checkbox" style={{ width: 'auto', minHeight: 0 }} checked={s.offline.enabled} onChange={(e) => saveOffline(e.target.checked, s.offline.deviceCode)} /> Allow offline selling on this till</label>
        <button style={{ marginTop: 8 }} onClick={() => saveOffline(s.offline.enabled, s.offline.deviceCode)}>Save limits</button>
      </fieldset>
      <h3>This till's data</h3>
      <p>Saved in: <b>{storageStatus().mode === 'disk' ? 'the till\'s own data file' : 'the browser\'s storage (not the installed app)'}</b>.{storageStatus().report?.source === 'backup' ? ' Opened from the backup copy because the main file could not be read.' : ''}{storageStatus().report?.setAside ? ' An unreadable file was set aside, not deleted.' : ''}</p>
      <p>Till id: <code>{deviceId(kv)}</code></p>
      <h3>Unattended use</h3>
      <p>For a till that is left standing. {admin ? '' : 'Only an administrator can change these.'}</p>
      <fieldset disabled={!admin} style={{ border: 0, padding: 0 }}>
        <label htmlFor="lm">Lock the screen after this many idle minutes (0 = never)</label>
        <input id="lm" inputMode="numeric" defaultValue={s.lockAfterMinutes} onBlur={(e) => {
          const n = Number(e.target.value.trim())
          const why = lockMinutesProblem(n)
          if (why) { setLockError(why); return }
          setLockError(null); save({ lockAfterMinutes: n })
        }} />
        {lockError && <div className="msg bad" role="alert">{lockError}</div>}
        <label><input type="checkbox" style={{ width: 'auto', minHeight: 0 }} checked={s.kiosk} onChange={(e) => save({ kiosk: e.target.checked })} /> Kiosk: full screen, right-click menu off</label>
      </fieldset>
      {saved && <div className="msg ok" role="status">Saved.</div>}
    </div>
  )
}
