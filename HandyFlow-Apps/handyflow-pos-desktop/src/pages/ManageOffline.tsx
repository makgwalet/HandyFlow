import { useCallback, useEffect, useState } from 'react'
import { dismissOfflineException, postOfflineException, offlineDevices, offlineExceptions, offlineSettings, registerOfflineDevice, revokeOfflineDevice, saveOfflineSettings, type OfflineDevice, type OfflineException } from '../api/pos'
import { errorText } from '../api/client'
import { rand } from '../lib/money'
import { dismissProblem, postProblem, exceptionKind, formFrom, offlineFormProblem, payloadLines, payloadTotal, revokeProblem, toSettingsBody, type OfflineForm } from '../lib/offlineAdmin'
import { useSession } from '../store/session'

const when = (t: string | null) => (t ? new Date(t).toLocaleString('en-ZA') : '—')
function Msg({ m }: { m: { ok: boolean; text: string } | null }) { return m ? <div className={`msg ${m.ok ? 'ok' : 'bad'}`} role={m.ok ? 'status' : 'alert'}>{m.text}</div> : null }

/** Offline selling, for the owner and managers: the limits, the register of tills, and the sales that need a decision. */
export function ManageOffline({ online }: { online: boolean }) {
  const can = useSession((s) => s.can)
  return (
    <div>
      {can('POS_READ') && <LimitsView online={online} canEdit={can('POS_ADMIN')} />}
      {can('POS_MANAGE') ? <><TillsView online={online} canAdmin={can('POS_ADMIN')} /><ExceptionsView online={online} /></> : <p>Tills and held sales are for managers.</p>}
    </div>
  )
}

function LimitsView({ online, canEdit }: { online: boolean; canEdit: boolean }) {
  const [form, setForm] = useState<OfflineForm | null>(null); const [ready, setReady] = useState(false)
  const [m, setM] = useState<{ ok: boolean; text: string } | null>(null)
  useEffect(() => { if (!online) return; offlineSettings().then((s) => { setForm(formFrom(s)); setReady(s.ready) }).catch((e) => setM({ ok: false, text: errorText(e, 'Could not load the offline limits') })) }, [online])
  if (!form) return <section><h3>Offline limits</h3><Msg m={m} /></section>
  const set = (p: Partial<OfflineForm>) => { setForm({ ...form, ...p }); setM(null) }
  const field = (id: string, label: string, key: keyof Omit<OfflineForm, 'enabled'>) => (
    <><label htmlFor={id}>{label}</label><input id={id} inputMode="decimal" value={form[key]} onChange={(e) => set({ [key]: e.target.value })} /></>
  )
  async function save() {
    const why = offlineFormProblem(form as OfflineForm)
    if (why) { setM({ ok: false, text: why }); return }
    try { const s = await saveOfflineSettings(toSettingsBody(form as OfflineForm)); setForm(formFrom(s)); setReady(s.ready); setM({ ok: true, text: 'Saved.' }) }
    catch (e) { setM({ ok: false, text: errorText(e, 'Could not save') }) }
  }
  return (
    <section aria-label="Offline limits">
      <h3>Offline limits</h3>
      <p>Cash only, with downloaded prices. Offline selling stays off until all four limits are set, and a till can only sell offline once it is registered below. {ready ? 'It is on and ready.' : 'It is not ready.'}</p>
      <fieldset disabled={!canEdit || !online} style={{ border: 0, padding: 0 }}>
        {field('o-sale', 'Most one offline sale may be worth (R)', 'maxSaleValue')}
        {field('o-total', 'Most one till may hold unsent (R)', 'maxTotalValue')}
        {field('o-n', 'Most unsent sales one till may hold', 'maxSales')}
        {field('o-age', 'How old a till\'s prices may be (hours)', 'maxSnapshotAgeHours')}
        {field('o-tol', 'Price difference allowed when a sale arrives (percent). Blank: not checked', 'priceTolerancePct')}
        {field('o-skew', 'Till clock allowed to run ahead (minutes). Blank: not checked', 'maxClockSkewMinutes')}
        <label><input type="checkbox" style={{ width: 'auto', minHeight: 0 }} checked={form.enabled} onChange={(e) => set({ enabled: e.target.checked })} /> Allow offline selling</label>
        <button className="primary" style={{ marginTop: 8 }} onClick={save}>Save limits</button>
      </fieldset>
      {!canEdit && <p>Only an administrator can change these.</p>}
      <Msg m={m} />
    </section>
  )
}

function TillsView({ online, canAdmin }: { online: boolean; canAdmin: boolean }) {
  const [list, setList] = useState<OfflineDevice[]>([]); const [m, setM] = useState<{ ok: boolean; text: string } | null>(null)
  const [f, setF] = useState({ id: '', code: '', name: '' }); const [why, setWhy] = useState<Record<string, string>>({})
  const load = useCallback(() => { if (online) offlineDevices().then(setList).catch((e) => setM({ ok: false, text: errorText(e, 'Could not load the tills') })) }, [online])
  useEffect(load, [load])
  async function add() {
    try { await registerOfflineDevice({ clientDeviceId: f.id.trim(), code: f.code.trim().toUpperCase(), name: f.name.trim() || null, tillId: null }); setF({ id: '', code: '', name: '' }); setM({ ok: true, text: 'Till registered.' }); load() }
    catch (e) { setM({ ok: false, text: errorText(e, 'Could not register this till') }) }
  }
  async function revoke(d: OfflineDevice) {
    const bad = revokeProblem(why[d.id] ?? '')
    if (bad) { setM({ ok: false, text: bad }); return }
    try { await revokeOfflineDevice(d.id, (why[d.id] ?? '').trim()); setM({ ok: true, text: `${d.code} stopped.` }); load() }
    catch (e) { setM({ ok: false, text: errorText(e, 'Could not stop this till') }) }
  }
  return (
    <section aria-label="Offline tills">
      <h3>Tills allowed to sell offline</h3>
      <table>
        <thead><tr><th>Code</th><th>Name</th><th>Last sent</th><th>State</th><th /></tr></thead>
        <tbody>
          {list.map((d) => (
            <tr key={d.id}>
              <td>{d.code}</td><td>{d.name ?? ''}</td><td>{when(d.lastSyncAt)}</td>
              <td>{d.revoked ? `Stopped${d.revokedReason ? `: ${d.revokedReason}` : ''}` : 'Allowed'}</td>
              <td className="n">{canAdmin && !d.revoked && (
                <><input aria-label={`Reason for stopping ${d.code}`} placeholder="Reason" style={{ width: 150 }} value={why[d.id] ?? ''} onChange={(e) => setWhy({ ...why, [d.id]: e.target.value })} />{' '}
                  <button className="danger" onClick={() => revoke(d)}>Stop</button></>
              )}</td>
            </tr>
          ))}
        </tbody>
      </table>
      {list.length === 0 && <p>No till is registered yet.</p>}
      {canAdmin && (
        <fieldset disabled={!online} style={{ border: 0, padding: 0 }}>
          <h4>Register a till</h4>
          <p>The till id is shown on that till under Settings. The register button there fills this in for you.</p>
          <label htmlFor="d-id">Till id</label><input id="d-id" value={f.id} onChange={(e) => setF({ ...f, id: e.target.value })} />
          <label htmlFor="d-code">Short code (2 to 8 letters or digits, different on every till)</label><input id="d-code" value={f.code} onChange={(e) => setF({ ...f, code: e.target.value })} />
          <label htmlFor="d-name">Name (optional)</label><input id="d-name" value={f.name} onChange={(e) => setF({ ...f, name: e.target.value })} />
          <button onClick={add} disabled={!f.id.trim() || !/^[A-Za-z0-9]{2,8}$/.test(f.code.trim())}>Register</button>
        </fieldset>
      )}
      <Msg m={m} />
    </section>
  )
}

function ExceptionsView({ online }: { online: boolean }) {
  const [list, setList] = useState<OfflineException[]>([]); const [m, setM] = useState<{ ok: boolean; text: string } | null>(null); const [note, setNote] = useState<Record<string, string>>({})
  const [open, setOpen] = useState<string | null>(null)
  const load = useCallback(() => { if (online) offlineExceptions().then(setList).catch((e) => setM({ ok: false, text: errorText(e, 'Could not load held sales') })) }, [online])
  useEffect(load, [load])
  async function dismiss(e: OfflineException) {
    const bad = dismissProblem(note[e.id] ?? '')
    if (bad) { setM({ ok: false, text: bad }); return }
    try { await dismissOfflineException(e.id, (note[e.id] ?? '').trim()); setM({ ok: true, text: 'Recorded.' }); load() }
    catch (x) { setM({ ok: false, text: errorText(x, 'Could not record this') }) }
  }
  async function post(e: OfflineException) {
    const bad = postProblem(note[e.id] ?? '')
    if (bad) { setM({ ok: false, text: bad }); return }
    try {
      const r = await postOfflineException(e.id, (note[e.id] ?? '').trim())
      setM({ ok: true, text: `Posted as ${r.transactionNumber}.${r.stockNote ? ` Stock was short and is now below zero: ${r.stockNote}` : ''}` }); load()
    } catch (x) { setM({ ok: false, text: errorText(x, 'Could not post this sale') }) }
  }
  return (
    <section aria-label="Held offline sales">
      <h3>Offline sales needing a decision</h3>
      <p>A held sale was <b>not saved</b>: the cash was taken at the till, so check it. If it is right, <b>Post this sale</b> makes it exactly as the till made it (cash, the till's own prices), in that till's open shift, and cannot be done twice. A sale marked stock short was saved and left stock below zero; correct the stock. Recording a decision on its own does not change a sale or stock.</p>
      {list.length === 0 && <p>Nothing needs a decision.</p>}
      {list.map((e) => {
        const lines = payloadLines(e.payload)
        return (
          <div key={e.id} className="card" style={{ marginBottom: 8 }}>
            <div><b>{e.localNumber ?? e.clientTransactionId}</b> · {exceptionKind(e)} · received {when(e.receivedAt)}{lines.length ? ` · ${rand(payloadTotal(lines))}` : ''}</div>
            {e.reason && <div>{e.reason}</div>}
            {e.stockNote && <div>Stock: {e.stockNote}</div>}
            {lines.length > 0 && <button onClick={() => setOpen(open === e.id ? null : e.id)}>{open === e.id ? 'Hide items' : 'Show items'}</button>}
            {open === e.id && <ul>{lines.map((l, i) => <li key={i}>{l.qty} × {l.name} at {rand(l.unitPrice)}</li>)}</ul>}
            <div style={{ marginTop: 6 }}>
              <input aria-label={`Note for ${e.localNumber ?? e.clientTransactionId}`} placeholder="What was done" style={{ width: 240 }} value={note[e.id] ?? ''} onChange={(x) => setNote({ ...note, [e.id]: x.target.value })} />{' '}
              {e.result === 'EXCEPTION' && lines.length > 0 && <><button className="primary" onClick={() => post(e)}>Post this sale</button>{' '}</>}
              <button onClick={() => dismiss(e)}>Record decision</button>
            </div>
          </div>
        )
      })}
      <Msg m={m} />
    </section>
  )
}
