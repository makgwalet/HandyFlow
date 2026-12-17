import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { downloadPrices, lookupBarcode, priceCart, receipt, sell } from '../api/pos'
import { errorText } from '../api/client'
import { addItem, changeDue, localTotals, priceCartBody, setQty, type CartLine, type Item } from '../lib/cart'
import { chooseTotals } from '../lib/price'
import { parseAmount, rand } from '../lib/money'
import { METHODS, methodLabel, referenceProblem, type Method } from '../lib/payment'
import { isNetworkFailure, localSlipNumber, offlineSaleProblem } from '../lib/offline'
import { loadPrices, savePrices, searchItems, type PriceList } from '../lib/snapshot'
import { ScanDetector } from '../lib/scan'
import { loadBusiness, saveBusiness } from '../lib/business'
import { printSlip } from '../lib/printing'
import type { SlipData } from '../lib/slip'
import { newId } from '../lib/id'
import { kv, queue } from '../lib/shared'
import { useSettings } from '../store/settings'
import { useSession } from '../store/session'

interface Props { online: boolean; markConnection: (ok: boolean) => void; onQueued: () => void }

export function Till({ online, markConnection, onQueued }: Props) {
  const settings = useSettings((s) => s.settings)
  const userName = useSession((s) => s.user?.name ?? null)
  const [prices, setPrices] = useState<PriceList | null>(() => loadPrices(kv))
  const [cart, setCart] = useState<CartLine[]>([])
  const [query, setQuery] = useState('')
  const [method, setMethod] = useState<Method>('CASH')
  const [tendered, setTendered] = useState(''); const [ref, setRef] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null); const [note, setNote] = useState<string | null>(null)
  const [served, setServed] = useState<{ number: string; change: number | null; offline: boolean } | null>(null)
  const [serverTotals, setServerTotals] = useState<ReturnType<typeof chooseTotals> | null>(null)
  const saleId = useRef(newId())
  const search = useRef<HTMLInputElement>(null)
  const inclusive = prices?.pricesIncludeVat ?? true

  // ── Prices: download when connected, keep the last copy for offline ──
  const refreshPrices = useCallback(async () => {
    try {
      const p = await downloadPrices()
      const list: PriceList = { at: new Date().toISOString(), pricesIncludeVat: p.pricesIncludeVat, items: p.items, skipped: p.skipped }
      savePrices(kv, list); setPrices(list)
    } catch (e) { if (isNetworkFailure(e)) markConnection(false) }
  }, [markConnection])
  useEffect(() => { if (online) void refreshPrices() }, [online, refreshPrices])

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
      const t = e.target as HTMLElement | null
      if (t && (t.tagName === 'INPUT' || t.tagName === 'TEXTAREA' || t.tagName === 'SELECT')) return
      const code = d.key(e.key, Date.now())
      if (code) void addByCode(code)
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [addByCode])

  const shown = useMemo(() => (prices ? searchItems(prices.items, query) : []), [prices, query])
  const tend = parseAmount(tendered)
  const change = method === 'CASH' ? changeDue(totals.total, tend) : null
  const needsRef = method !== 'CASH'

  function slipFor(number: string, offline: boolean, at: Date, lines: CartLine[], total: number, subtotal: number | null, vat: number | null, change: number | null, header = loadBusiness(kv)): SlipData {
    return { businessName: header.name, address: header.address, phone: header.phone, vatNumber: header.vatNumber, number, offline, at, cashier: userName,
      lines: lines.map((l) => ({ name: l.itemName, qty: l.qty, unitPrice: l.unitPrice, lineTotal: localTotals([l], inclusive).total })),
      subtotal, vat, total, method: methodLabel(method), tendered: method === 'CASH' ? tend : null, change }
  }

  async function finish(slip: SlipData) {
    const why = await printSlip(slip, settings)
    setNote(why ? `Sale saved. ${why}` : null)
    setCart([]); setTendered(''); setRef(''); setQuery(''); saleId.current = newId(); search.current?.focus()
  }

  function queueSale(body: Record<string, unknown>, id: string): void {
    const at = new Date()
    const number = localSlipNumber(settings.offline.deviceCode, queue.nextCounter())
    queue.add({ id, number, at: at.toISOString(), total: totals.total, body })
    onQueued()
    setServed({ number, change, offline: true })
    void finish(slipFor(number, true, at, cart, totals.total, totals.subtotal, totals.vat, change))
  }

  async function charge() {
    if (!cart.length) return
    setError(null)
    if (method === 'CASH' && tend == null) { setError('Enter the cash handed over, for example 200.00'); return }
    if (method === 'CASH' && change == null) { setError('The cash handed over is less than the total'); return }
    const refProblem = referenceProblem(ref, needsRef)
    if (refProblem) { setError(refProblem); return }
    const id = saleId.current
    const body: Record<string, unknown> = {
      items: priceCartBody(cart).items, paymentMethod: method, amountTendered: method === 'CASH' ? tend : null,
      paymentRef: needsRef ? ref.trim() : null, clientTransactionId: id,
    }
    const offlineWhy = () => offlineSaleProblem(settings.offline, { method, total: totals.total, hasCustomer: false, hasDiscount: cart.some((l) => l.discountPct > 0), hasCustomPrice: false },
      prices ? new Date(prices.at) : null, new Date(), queue.held())
    setBusy(true)
    try {
      if (!online) {
        const why = offlineWhy()
        if (why) { setError(why); return }
        queueSale(body, id); return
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
        if (!why) { queueSale(body, id); setNote('The connection dropped. The sale is kept on this till and will be sent.'); return }
        setError(`The connection dropped and it is not certain the sale went through. ${why}. Check Sales before trying again; trying again is safe, it cannot make a second sale.`)
      } else setError(errorText(e))
    } finally { setBusy(false) }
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
            <button key={i.catalogueItemId} className="tile" onClick={() => add(i)}><b>{i.itemName}</b><span>{rand(i.sellingPrice)}</span></button>
          ))}
        </div>
      </div>
      <div className="panel">
        <div className="cart" aria-label="Cart">
          {cart.length === 0 && <p style={{ color: 'var(--muted)' }}>{served ? `Sale ${served.number} done${served.change ? ` · change ${rand(served.change)}` : ''}${served.offline ? ' (saved offline)' : ''}` : 'Scan or pick an item'}</p>}
          {cart.map((l, i) => (
            <div className="line" key={l.catalogueItemId ?? i}>
              <span>{l.itemName}</span><b>{rand(localTotals([l], inclusive).total)}</b>
              <div className="qty">
                <button aria-label={`Less ${l.itemName}`} onClick={() => setCart(setQty(cart, i, l.qty - 1))}>−</button>
                <span aria-label={`Quantity of ${l.itemName}`}>{l.qty}</span>
                <button aria-label={`More ${l.itemName}`} onClick={() => setCart(setQty(cart, i, l.qty + 1))}>+</button>
              </div>
              <button className="danger" aria-label={`Remove ${l.itemName}`} onClick={() => setCart(setQty(cart, i, 0))}>Remove</button>
            </div>
          ))}
        </div>
        <div className="total"><span>Total</span><span>{rand(totals.total)}</span></div>
        {cart.length > 0 && !totals.fromServer && online && <div className="msg warn">The server has not confirmed this total yet.</div>}
        {cart.length > 0 && !online && <div className="msg warn">Offline total: confirmed when the sale is sent.</div>}
        <div className="pay" role="group" aria-label="Payment method">
          {METHODS.map((m) => <button key={m} className={method === m ? 'sel' : ''} aria-pressed={method === m} onClick={() => setMethod(m)} disabled={!online && m !== 'CASH'}>{methodLabel(m)}</button>)}
        </div>
        {method === 'CASH' ? (
          <><label htmlFor="tend">Cash handed over (R)</label><input id="tend" inputMode="decimal" value={tendered} onChange={(e) => setTendered(e.target.value)} />
            {change != null && <div className="msg ok" role="status">Change {rand(change)}</div>}</>
        ) : (
          <><label htmlFor="ref">Approval or reference (not the card number)</label><input id="ref" value={ref} onChange={(e) => setRef(e.target.value)} autoComplete="off" /></>
        )}
        {error && <div className="msg bad" role="alert">{error}</div>}
        {note && <div className="msg ok" role="status">{note}</div>}
        <button className="primary" style={{ marginTop: 8 }} disabled={!cart.length || busy} onClick={charge}>{busy ? 'Working…' : `Charge ${rand(totals.total)}`}</button>
      </div>
    </div>
  )
}
