import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { cardsOn as fetchCardsOn, lookupBarcode, posSettings, priceCart, receipt, sell, type Customer, type PosSettings } from '../api/pos'
import { errorText } from '../api/client'
import { addItem, localTotals, priceCartBody, setQty, type CartLine, type Item } from '../lib/cart'
import { chooseTotals } from '../lib/price'
import { rand } from '../lib/money'
import { methodLabel } from '../lib/payment'
import { buildPayment, type PayInput } from '../lib/pay'
import { discountProblem } from '../lib/discount'
import { HoldStore } from '../lib/hold'
import { CustomerBox } from '../components/CustomerBox'
import { PayPanel } from '../components/PayPanel'
import { isNetworkFailure, localSlipNumber, offlineSaleProblem } from '../lib/offline'
import { loadPrices, searchItems, type PriceList } from '../lib/snapshot'
import { refreshOfflineServer, refreshPriceList } from '../lib/offlineSync'
import { effectiveOffline, loadServerOffline, stockHint, type ServerOfflineCache } from '../lib/offlineServer'
import { ScanDetector } from '../lib/scan'
import { loadBusiness, saveBusiness } from '../lib/business'
import { printSlip } from '../lib/printing'
import type { SlipData } from '../lib/slip'
import { newId } from '../lib/id'
import { flushStorage, kv, queue } from '../lib/shared'
import { loadShift } from '../lib/shift'

const holds = new HoldStore(kv)
const NEW_PAY: PayInput = { mode: 'SINGLE', method: 'CASH', tendered: '', ref: '', legs: [], giftCode: '', giftBalance: null }
import { useSettings } from '../store/settings'
import { useSession } from '../store/session'

interface Props { online: boolean; markConnection: (ok: boolean) => void; onQueued: () => void }

export function Till({ online, markConnection, onQueued }: Props) {
  const settings = useSettings((s) => s.settings)
  const userName = useSession((s) => s.user?.name ?? null)
  const [prices, setPrices] = useState<PriceList | null>(() => loadPrices(kv))
  const [cart, setCart] = useState<CartLine[]>([])
  const [query, setQuery] = useState('')
  const [pay, setPay] = useState<PayInput>(NEW_PAY)
  const [customer, setCustomer] = useState<Customer | null>(null)
  const [srv, setSrv] = useState<PosSettings | null>(null); const [cardsOn, setCardsOn] = useState(false)
  const [heldList, setHeldList] = useState(holds.list()); const [showHeld, setShowHeld] = useState(false)
  const can = useSession((x) => x.can)
  const canOverride = can('POS_MANAGE') || can('POS_ADMIN')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null); const [note, setNote] = useState<string | null>(null)
  const [served, setServed] = useState<{ number: string; change: number | null; offline: boolean } | null>(null)
  const [serverTotals, setServerTotals] = useState<ReturnType<typeof chooseTotals> | null>(null)
  const saleId = useRef(newId())
  const search = useRef<HTMLInputElement>(null)
  const inclusive = prices?.pricesIncludeVat ?? true

  // ── Prices: download when connected, keep the last copy for offline ──
  const [server, setServer] = useState<ServerOfflineCache | null>(() => loadServerOffline(kv))
  const offline = useMemo(() => effectiveOffline(settings.offline, server), [settings.offline, server])
  const refreshPrices = useCallback(async () => {
    try {
      const srv = await refreshOfflineServer(kv); setServer(srv)
      setPrices(await refreshPriceList(kv, srv))
    } catch (e) { if (isNetworkFailure(e)) markConnection(false) }
  }, [markConnection])
  useEffect(() => { if (online) void refreshPrices() }, [online, refreshPrices])
  useEffect(() => { if (!online) return; void posSettings().then(setSrv).catch(() => setSrv(null)); void fetchCardsOn().then(setCardsOn) }, [online])

  // ── Totals: the server prices the cart when it can; the till's own sums only when it cannot ──
  const local = useMemo(() => localTotals(cart, inclusive), [cart, inclusive])
  useEffect(() => {
    if (!cart.length || !online) { setServerTotals(null); return }
    let live = true
    priceCart(priceCartBody(cart)).then((r) => { if (live) setServerTotals(chooseTotals(local, r)) }).catch(() => { if (live) setServerTotals(null) })
    return () => { live = false }
  }, [cart, online, local])
  const totals = serverTotals ?? { ...local, fromServer: false }

  // ── Adding items: a scanner types a code and Enter; pick from the grid; or type a name ──
  const add = useCallback((item: Item) => { setCart((c) => addItem(c, item)); setServed(null); setError(null) }, [])
  const addByCode = useCallback(async (code: string) => {
    const found = prices?.items.find((i) => i.barcode === code || i.sku === code)
    if (found) { add(found); setQuery(''); return }
    if (online) {
      const r = await lookupBarcode(code)
      const hit = r?.catalogueItemId ? prices?.items.find((i) => i.catalogueItemId === r.catalogueItemId) : undefined
      if (hit) { add(hit); setQuery(''); return }
    }
    setError(`No item with code ${code}`)
  }, [prices, online, add])

  useEffect(() => {
    const d = new ScanDetector()
    const onKey = (e: KeyboardEvent) => {
      if (useSession.getState().locked) return
      const t = e.target as HTMLElement | null
      if (t && (t.tagName === 'INPUT' || t.tagName === 'TEXTAREA' || t.tagName === 'SELECT')) return
      const code = d.key(e.key, Date.now())
      if (code) void addByCode(code)
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [addByCode])

  const shown = useMemo(() => (prices ? searchItems(prices.items, query) : []), [prices, query])
  const built = useMemo(() => buildPayment(pay, totals.total, !!customer), [pay, totals.total, customer])
  const change = built.change
  const hasDiscount = cart.some((l) => l.discountPct > 0)

  function slipFor(number: string, offline: boolean, at: Date, lines: CartLine[], total: number, subtotal: number | null, vat: number | null, change: number | null, header = loadBusiness(kv)): SlipData {
    return { businessName: header.name, address: header.address, phone: header.phone, vatNumber: header.vatNumber, number, offline, at, cashier: userName,
      lines: lines.map((l) => ({ name: l.itemName, qty: l.qty, unitPrice: l.unitPrice, lineTotal: localTotals([l], inclusive).total })),
      subtotal, vat, total, method: pay.mode === 'SINGLE' ? methodLabel(pay.method) : pay.mode === 'SPLIT' ? 'Split' : pay.mode === 'ACCOUNT' ? 'On account' : 'Gift card',
      tendered: pay.mode === 'SINGLE' && pay.method === 'CASH' ? Number(pay.tendered) : null, change }
  }

  async function finish(slip: SlipData) {
    const why = await printSlip(slip, settings)
    setNote(why ? `Sale saved. ${why}` : null)
    setCart([]); setPay(NEW_PAY); setCustomer(null); setDiscountText({}); setQuery(''); saleId.current = newId(); search.current?.focus()
  }

  async function queueSale(body: Record<string, unknown>, id: string): Promise<void> {
    const at = new Date()
    const number = localSlipNumber(settings.offline.deviceCode, queue.nextCounter())
    queue.add({ id, number, at: at.toISOString(), total: totals.total, body, shiftId: loadShift(kv) })
    onQueued()
    // The slip is only handed over once the sale is safely on the till's disk.
    try { await flushStorage() } catch (e) {
      setError(`Sale ${number} is held in memory but could NOT be saved to the till's disk (${e instanceof Error ? e.message : 'unknown error'}). Do not close the app or switch off the till until it shows as sent.`)
    }
    setServed({ number, change, offline: true })
    void finish(slipFor(number, true, at, cart, totals.total, totals.subtotal, totals.vat, change))
  }

  async function charge() {
    if (!cart.length) return
    setError(null)
    if (built.error || !built.payment) { setError(built.error ?? 'Check the payment'); return }
    const id = saleId.current
    const body: Record<string, unknown> = {
      items: priceCartBody(cart).items, ...built.payment, clientTransactionId: id,
      ...(customer ? { customerId: customer.id, customerName: customer.name } : {}),
    }
    const offlineWhy = () => offlineSaleProblem(offline, { method: pay.mode === 'SINGLE' ? pay.method : pay.mode, total: totals.total, hasCustomer: !!customer, hasDiscount, hasCustomPrice: false },
      prices ? new Date(prices.at) : null, new Date(), queue.held())
    setBusy(true)
    try {
      if (!online) {
        const why = offlineWhy()
        if (why) { setError(why); return }
        await queueSale(body, id); return
      }
      const r = await sell(settings.tillId, body, id)
      let header = loadBusiness(kv)
      try {
        const rc = await receipt(r.id)
        header = { name: rc.tenantName, address: rc.tenantAddress ?? null, phone: rc.tenantPhone ?? null, vatNumber: rc.tenantVatNumber ?? null }
        saveBusiness(kv, header)
      } catch { /* the slip is printed with the last known heading */ }
      setServed({ number: r.transactionNumber, change: r.changeGiven, offline: false })
      await finish(slipFor(r.transactionNumber, false, new Date(r.createdAt), cart, Number(r.totalAmount), totals.subtotal, totals.vat, r.changeGiven, header))
    } catch (e) {
      if (isNetworkFailure(e)) {
        markConnection(false)
        const why = offlineWhy()
        // The request may or may not have reached the server. Queued under the same id, a second arrival returns the first sale, never a second one.
        if (!why) { await queueSale(body, id); setNote('The connection dropped. The sale is kept on this till and will be sent.'); return }
        setError(`The connection dropped and it is not certain the sale went through. ${why}. Check Sales before trying again; trying again is safe, it cannot make a second sale.`)
      } else setError(errorText(e))
    } finally { setBusy(false) }
  }

  const [discountText, setDiscountText] = useState<Record<string, string>>({})
  function setDiscount(i: number, text: string) {
    setDiscountText((d) => ({ ...d, [cart[i].catalogueItemId ?? String(i)]: text }))
    const t = text.trim()
    const pct = t === '' ? 0 : Number(t)
    const why = discountProblem(pct, { enforce: !!srv?.enforcePriceControl, maxWithoutOverride: srv?.maxDiscountPctWithoutOverride ?? null }, canOverride)
    if (why) { setError(why); return }
    setError(null)
    setCart((c) => c.map((l, j) => (j === i ? { ...l, discountPct: pct } : l)))
  }
  function holdSale() {
    const why = holds.hold({ id: newId(), label: '', cart, customer: customer ? { id: customer.id, name: customer.name } : null })
    if (why) { setError(why); return }
    setHeldList(holds.list()); setCart([]); setPay(NEW_PAY); setCustomer(null); setDiscountText({}); saleId.current = newId(); setNote('Sale put on hold.')
  }
  function recall(id: string) {
    const h = holds.recall(id)
    if (!h) return
    setCart(h.cart); setCustomer(h.customer ? { id: h.customer.id, name: h.customer.name } : null); setHeldList(holds.list()); setShowHeld(false); setDiscountText({})
  }

  const age = prices ? Math.round((Date.now() - new Date(prices.at).getTime()) / 3_600_000) : null
  return (
    <div className="till">
      <div className="panel">
        <input ref={search} autoFocus aria-label="Search or scan" placeholder="Scan a barcode or type a name" value={query}
          onChange={(e) => setQuery(e.target.value)} onKeyDown={(e) => { if (e.key === 'Enter' && query.trim()) { e.preventDefault(); void addByCode(query.trim()) } }} />
        {!prices && <div className="msg warn">No prices on this till yet. Connect once to download them.</div>}
        {prices && !online && <div className="msg warn">Offline: using prices from {age === 0 ? 'less than an hour' : `${age} hour${age === 1 ? '' : 's'}`} ago.</div>}
        {prices && prices.skipped > 0 && <div className="msg warn">{prices.skipped} item{prices.skipped === 1 ? ' has' : 's have'} no price or VAT rate and cannot be sold here.</div>}
        <div className="grid">
          {shown.map((i) => (
            <button key={i.catalogueItemId} className="tile" onClick={() => add(i)}><b>{i.itemName}</b><span>{rand(i.sellingPrice)}</span>
              {stockHint(i, 0, !online, prices?.at ?? null) && <small>{stockHint(i, 0, !online, prices?.at ?? null)}</small>}</button>
          ))}
        </div>
      </div>
      <div className="panel">
        <CustomerBox picked={customer} onPick={setCustomer} disabled={!online} />
        <div className="cart" aria-label="Cart">
          {cart.length === 0 && <p style={{ color: 'var(--muted)' }}>{served ? `Sale ${served.number} done${served.change ? ` · change ${rand(served.change)}` : ''}${served.offline ? ' (saved offline)' : ''}` : 'Scan or pick an item'}</p>}
          {cart.map((l, i) => (
            <div className="line" key={l.catalogueItemId ?? i}>
              <span>{l.itemName}{l.discountPct > 0 ? ` (−${l.discountPct}%)` : ''}{(() => { const it = prices?.items.find((x) => x.catalogueItemId === l.catalogueItemId); const h = it ? stockHint(it, l.qty, !online, prices?.at ?? null) : null; return h && it && l.qty > (it.qtyOnHand ?? Infinity) ? <small className="stale" role="status"> {h}. The sale still goes ahead.</small> : null })()}</span><b>{rand(localTotals([l], inclusive).total)}</b>
              <div className="qty">
                <button aria-label={`Less ${l.itemName}`} onClick={() => setCart(setQty(cart, i, l.qty - 1))}>−</button>
                <span aria-label={`Quantity of ${l.itemName}`}>{l.qty}</span>
                <button aria-label={`More ${l.itemName}`} onClick={() => setCart(setQty(cart, i, l.qty + 1))}>+</button>
                <input aria-label={`Discount percent on ${l.itemName}`} inputMode="decimal" placeholder="Disc %" style={{ width: 84, minHeight: 48 }}
                  value={discountText[l.catalogueItemId ?? String(i)] ?? (l.discountPct ? String(l.discountPct) : '')} onChange={(e) => setDiscount(i, e.target.value)} disabled={!online} />
              </div>
              <button className="danger" aria-label={`Remove ${l.itemName}`} onClick={() => setCart(setQty(cart, i, 0))}>Remove</button>
            </div>
          ))}
        </div>
        <div className="total"><span>Total</span><span>{rand(totals.total)}</span></div>
        {cart.length > 0 && !totals.fromServer && online && <div className="msg warn">The server has not confirmed this total yet.</div>}
        {cart.length > 0 && !online && <div className="msg warn">Offline total: confirmed when the sale is sent.</div>}
        <PayPanel value={pay} onChange={setPay} total={totals.total} online={online} cardsOn={cardsOn} hasCustomer={!!customer} change={change} />
        {error && <div className="msg bad" role="alert">{error}</div>}
        {note && <div className="msg ok" role="status">{note}</div>}
        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8, marginTop: 8 }}>
          <button onClick={holdSale} disabled={!cart.length}>Hold sale</button>
          <button onClick={() => setShowHeld(!showHeld)}>Held sales{heldList.length ? ` (${heldList.length})` : ''}</button>
        </div>
        {showHeld && (
          <div role="dialog" aria-label="Held sales" style={{ marginTop: 8 }}>
            {heldList.length === 0 && <p>Nothing is on hold.</p>}
            {heldList.map((h) => (
              <div key={h.id} style={{ display: 'flex', gap: 6, alignItems: 'center', marginBottom: 6 }}>
                <span style={{ flex: 1 }}>{h.label} · {h.cart.length} item{h.cart.length === 1 ? '' : 's'}{h.customer ? ` · ${h.customer.name}` : ''}</span>
                <button onClick={() => recall(h.id)} disabled={cart.length > 0}>Recall</button>
                <button className="danger" onClick={() => { holds.clear(h.id); setHeldList(holds.list()) }}>Clear</button>
              </div>
            ))}
            {cart.length > 0 && heldList.length > 0 && <div style={{ fontSize: 13, color: 'var(--muted)' }}>Finish or hold the current sale before recalling another.</div>}
          </div>
        )}
        <button className="primary" style={{ marginTop: 8 }} disabled={!cart.length || busy} onClick={charge}>{busy ? 'Working…' : `Charge ${rand(totals.total)}`}</button>
      </div>
    </div>
  )
}
