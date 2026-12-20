// src/pages/pos/PosPage.tsx
import React, { useState, useCallback, useEffect } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { useIdempotencyKey } from '../fleet/idempotency'
import { afterPosWriteError } from './posIdempotency'
import { getStoredTill, setStoredTill, withTill } from './posTill'
import PosSettingsMore, { type MoreSettings } from './PosSettingsMore'
import PosAttentionBanner from './PosAttentionBanner'
import PosSalesReport from './PosSalesReport'
import PosSuspiciousReport from './PosSuspiciousReport'
import PosLaybys from './PosLaybys'
import PosPromotions from './PosPromotions'
import PosReconciliation from './PosReconciliation'
import PosMarginReport from './PosMarginReport'
import PosRunningLow from './PosRunningLow'
import PosLedgerRecon from './PosLedgerRecon'
import PosUntypedItems from './PosUntypedItems'
import PosTaxClasses from './PosTaxClasses'
import PosAccountInvoices from './PosAccountInvoices'
import PosGiftCards from './PosGiftCards'
import PosLoyalty from './PosLoyalty'
import PosGiftCardTender from './PosGiftCardTender'
import { cardTenderProblem } from './posGiftCard'
import { referenceWarning } from './posCardGuard'
import PosStockManagedNote from './PosStockManagedNote'
import PosCustomerPicker from './PosCustomerPicker'
import type { CustomerPick } from './posCustomer'
import { refundLinesBody, damagedCount } from './posRefund'
import { storeCreditOffered } from './posStoreCredit'
import { PosStoreCreditIssue } from './PosStoreCreditIssue'
import { PosSaleInvoice } from './PosSaleInvoice'
import { estimateReturned, exchangeHint, exchangeBody, exchangeBlock } from './posExchange'
import PosCashMovementDialog from './PosCashMovementDialog'
import PosTillPicker from './PosTillPicker'
import PosVoidButton from './PosVoidButton'
import PosDocumentButtons from './PosDocumentButtons'
import PosCloseResult, { type CloseResult } from './PosCloseResult'
import { printSlip } from './posPrint'
import PosSplitTender from './PosSplitTender'
import PosCustomItem from './PosCustomItem'
import PosHeldSales from './PosHeldSales'
import { saleLines, parseSaleDiscount, newLeg, splitProblem, legsBody, type Leg } from './posCart'
import PosPaymentsList, { type PaymentRow } from './PosPaymentsList'
import type { Till } from './PosTillsPanel'
import {
  ShoppingCart, Package, AlertTriangle, X, Minus, Plus,
  Search, RefreshCw, Printer, ChevronDown, Truck, Receipt,
  CheckCircle, TrendingUp, RotateCcw, Scan, Settings,
} from 'lucide-react'
import { SectionedModulePage } from '../../components/shell/SectionedModulePage'
import { POS_SECTIONS } from '../../navigation/moduleSections'
import { useParams } from 'react-router-dom'
import { chooseTotals, priceCartBody, vatLabelFor, type PriceCartResponse } from './posPriceCart'

// ─── Types ────────────────────────────────────────────────────────────────────

interface StockItem {
  id: string
  catalogueItemId: string
  itemName: string
  sku: string | null
  barcode: string | null
  qtyOnHand: number
  availableQty: number
  reorderLevel: number
  costPrice: number
  sellingPrice: number
  location: string | null
  lowStock: boolean
}

interface Transaction {
  id: string
  transactionNumber: string
  customerName: string | null
  customerId?: string | null
  totalAmount: number
  paymentMethod: string
  changeGiven: number | null
  status: string
  servedByName: string | null
  createdAt: string
  cashSessionNumber: string | null
  items: TxnItem[]
}

interface TxnItem {
  id: string
  itemName: string
  qty: number
  unitPrice: number
  discountPct: number
  vatAmount: number
  lineTotal: number
}

interface CartItem {
  catalogueItemId: string
  itemName: string
  unitPrice: number
  qty: number
  discountPct: number
  taxClass?: string   // custom items only
}

interface CashSession {
  id: string
  sessionNumber: string
  openedByName: string
  openingFloat: number
  expectedCash: number | null
  totalSales: number
  transactionCount: number
  status: string
  openedAt: string
  tillId?: string | null
  tillName?: string | null
}

interface PurchaseOrder {
  id: string
  orderNumber: string
  supplierName: string
  status: string
  orderDate: string
  expectedDate: string | null
  totalAmount: number
  items: POItem[]
}

interface POItem {
  id: string
  itemName: string
  qtyOrdered: number
  qtyReceived: number
  unitCost: number
  lineTotal: number
  fullyReceived: boolean
}

interface PosSettings extends MoreSettings {
  cashVarianceToleranceAmount: number
  cashVarianceTolerancePct: number
  cashVarianceCriticalAmount: number
  cashVarianceCriticalPct: number
}

type Tab = 'sell' | 'stock' | 'transactions' | 'orders'

// ─── Helpers ──────────────────────────────────────────────────────────────────

// Standard SA VAT rate — used as the fallback when a cart line's catalogue
// item can't be matched, or has no vatRate set. Otherwise each line now uses
// that item's own vatRate (see the totals calculation below) rather than
// this flat constant applied to every sale regardless of item.
const VAT_RATE = 0.15

const fmtR = (n: number | null | undefined) =>
  n == null
    ? 'R 0.00'
    : `R ${Number(n).toLocaleString('en-ZA', {
        minimumFractionDigits: 2,
        maximumFractionDigits: 2,
      })}`

const fmtDate = (d: string) =>
  new Date(d).toLocaleString('en-ZA', {
    day: 'numeric',
    month: 'short',
    hour: '2-digit',
    minute: '2-digit',
  })

const fmtDateShort = (d: string) =>
  new Date(d).toLocaleDateString('en-ZA', {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
  })

const extractError = (e: any): string => {
  const d = e.response?.data
  return d?.message ?? d?.data?.message ?? d?.error ?? d?.detail ?? e.message ?? 'An unexpected error occurred'
}

const unwrap = (r: any): any[] =>
  r.data?.data?.content ?? r.data?.content ?? r.data?.data ?? []

const STATUS_COLORS: Record<string, [string, string]> = {
  COMPLETED:           ['var(--hf-success-text-strong)', 'var(--hf-success-soft-strong)'],
  VOIDED:              ['var(--hf-danger-text)', 'var(--hf-danger-soft)'],
  REFUNDED:            ['var(--hf-warning-text)', 'var(--hf-warning-soft)'],
  ORDERED:             ['var(--hf-info-text)', 'var(--hf-info-soft)'],
  PARTIALLY_RECEIVED:  ['var(--hf-warning-text)', 'var(--hf-warning-soft)'],
  RECEIVED:            ['var(--hf-success-text-strong)', 'var(--hf-success-soft-strong)'],
  CANCELLED:           ['var(--hf-danger-text)', 'var(--hf-danger-soft)'],
  DRAFT:               ['var(--hf-text-muted)', 'var(--hf-surface-muted)'],
}

function StatusBadge({ status }: { status: string }) {
  const [color, bg] = STATUS_COLORS[status] ?? ['var(--hf-text-muted)', 'var(--hf-surface-muted)']
  return (
    <span style={{
      background: bg, color,
      padding: '2px 9px', borderRadius: 20,
      fontSize: 10, fontWeight: 700, whiteSpace: 'nowrap',
    }}>
      {status.replace(/_/g, ' ')}
    </span>
  )
}

// ─── Shared style tokens ──────────────────────────────────────────────────────

const inp: React.CSSProperties = {
  width: '100%', padding: '9px 12px',
  border: '1px solid var(--hf-border)', borderRadius: 8,
  fontSize: 13, boxSizing: 'border-box', background: 'var(--hf-surface)', outline: 'none',
}

const lbl: React.CSSProperties = {
  display: 'block', fontSize: 11,
  fontWeight: 600, color: 'var(--hf-text-secondary)', marginBottom: 3,
}

const TH: React.CSSProperties = {
  padding: '9px 14px', textAlign: 'left',
  fontSize: 11, fontWeight: 600, color: 'var(--hf-text-muted)',
  letterSpacing: '0.05em', borderBottom: '1px solid var(--hf-border)',
  whiteSpace: 'nowrap', background: 'var(--hf-surface-muted)',
}

const TD: React.CSSProperties = {
  padding: '10px 14px', fontSize: 13, borderBottom: '1px solid var(--hf-border-subtle)',
}

const btnPrimary = (bg = 'var(--hf-primary)'): React.CSSProperties => ({
  display: 'flex', alignItems: 'center', gap: 6,
  background: bg, color: 'var(--hf-text-on-solid)',
  border: 'none', borderRadius: 8,
  padding: '9px 15px', fontSize: 13, fontWeight: 600, cursor: 'pointer',
})

const btnSecondary: React.CSSProperties = {
  display: 'flex', alignItems: 'center', gap: 6,
  background: 'var(--hf-surface-muted)', color: 'var(--hf-text-secondary)',
  border: '1px solid var(--hf-border)', borderRadius: 8,
  padding: '9px 15px', fontSize: 13, cursor: 'pointer',
}

const btnCancel: React.CSSProperties = {
  padding: '9px 15px', border: '1px solid var(--hf-border)',
  borderRadius: 8, background: 'var(--hf-surface)',
  fontSize: 13, cursor: 'pointer', color: 'var(--hf-text-secondary)',
}

const MODAL_BG: React.CSSProperties = {
  position: 'fixed', inset: 0,
  background: 'rgba(15,23,42,0.5)',
  display: 'flex', alignItems: 'center', justifyContent: 'center',
  zIndex: 1000,
}

const modalBox = (w = 480): React.CSSProperties => ({
  background: 'var(--hf-surface)', borderRadius: 16,
  padding: 28, width: w,
  maxHeight: '90vh', overflowY: 'auto',
  boxShadow: '0 20px 60px rgba(0,0,0,0.18)',
})

const modalHeader = (title: string, onClose: () => void) => (
  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 20 }}>
    <h3 style={{ margin: 0, fontSize: 16, fontWeight: 700, color: 'var(--hf-text)' }}>{title}</h3>
    <button onClick={onClose} style={{ background: 'none', border: 'none', cursor: 'pointer' }}>
      <X size={18} style={{ color: 'var(--hf-text-faint)' }} />
    </button>
  </div>
)

const ErrMsg = ({ msg }: { msg: string }) =>
  msg ? (
    <div style={{ marginTop: 10, padding: '8px 12px', background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)', borderRadius: 8, fontSize: 13, color: 'var(--hf-danger-text)' }}>
      {msg}
    </div>
  ) : null

// ═══════════════════════════════════════════════════════════════════════════════
// PosPage
// ═══════════════════════════════════════════════════════════════════════════════


// ── CatalogueCombo — searchable catalogue dropdown ───────────────────────────
// Replaces the plain <select> in stock and PO modals.
// Groups items alphabetically. Filters by name or category as user types.
function CatalogueCombo({
  items,
  value,
  onChange,
  placeholder = 'Search catalogue…',
}: {
  items: { id: string; name: string; defaultPrice?: number }[]
  value: string
  onChange: (id: string, name: string) => void
  placeholder?: string
}) {
  const [open, setOpen]   = React.useState(false)
  const [query, setQuery] = React.useState('')
  const containerRef      = React.useRef<HTMLDivElement>(null)

  React.useEffect(() => {
    const handler = (e: MouseEvent) => {
      if (containerRef.current && !containerRef.current.contains(e.target as Node))
        setOpen(false)
    }
    document.addEventListener('mousedown', handler)
    return () => document.removeEventListener('mousedown', handler)
  }, [])

  const selected = items.find(i => i.id === value)
  // Fuzzy match: strip spaces/punctuation from both sides before comparing
  // so "redbull" matches "Red Bull 250ml" and "labgloves" matches "Labourers Gloves"
  const normalise = (s: string) => s.toLowerCase().replace(/[^a-z0-9]/g, '')
  const filtered = items.filter(i =>
    !query ||
    i.name.toLowerCase().includes(query.toLowerCase()) ||
    normalise(i.name).includes(normalise(query))
  )
  const grouped = query
    ? { '': filtered }
    : filtered.reduce<Record<string, typeof filtered>>((acc, item) => {
        const letter = item.name[0]?.toUpperCase() ?? '#'
        if (!acc[letter]) acc[letter] = []
        acc[letter].push(item)
        return acc
      }, {})

  return (
    <div ref={containerRef} style={{ position: 'relative' }}>
      <div
        onClick={() => { setOpen(!open); setQuery('') }}
        style={{
          width: '100%', padding: '9px 12px',
          border: `1px solid ${open ? 'var(--hf-primary)' : 'var(--hf-border)'}`,
          borderRadius: 8, fontSize: 13, boxSizing: 'border-box' as const,
          background: 'var(--hf-surface)', cursor: 'pointer',
          display: 'flex', justifyContent: 'space-between', alignItems: 'center',
          color: selected ? 'var(--hf-text)' : 'var(--hf-text-faint)',
          userSelect: 'none' as const,
        }}
      >
        <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' as const, flex: 1 }}>
          {selected ? selected.name : placeholder}
        </span>
        <span style={{ fontSize: 10, color: 'var(--hf-text-faint)', marginLeft: 6, flexShrink: 0 }}>▼</span>
      </div>

      {open && (
        <div style={{
          position: 'absolute', top: 'calc(100% + 4px)', left: 0, right: 0,
          background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 10,
          boxShadow: '0 8px 24px rgba(0,0,0,0.12)', zIndex: 300,
          maxHeight: 280, display: 'flex', flexDirection: 'column',
        }}>
          <div style={{ padding: '8px 10px', borderBottom: '1px solid var(--hf-border-subtle)', flexShrink: 0 }}>
            <input
              autoFocus
              value={query}
              onChange={e => setQuery(e.target.value)}
              placeholder="Type to filter…"
              onClick={e => e.stopPropagation()}
              style={{
                width: '100%', padding: '6px 10px',
                border: '1px solid var(--hf-border)', borderRadius: 6,
                fontSize: 12, outline: 'none', boxSizing: 'border-box' as const,
              }}
            />
          </div>
          <div style={{ overflowY: 'auto' as const, flex: 1 }}>
            {filtered.length === 0 ? (
              <div style={{ padding: '14px 12px', fontSize: 12, color: 'var(--hf-text-faint)', textAlign: 'center' as const }}>
                No items match "{query}"
              </div>
            ) : (
              Object.entries(grouped).map(([letter, groupItems]) => (
                <div key={letter}>
                  {letter && (
                    <div style={{
                      padding: '4px 12px 2px',
                      fontSize: 10, fontWeight: 700,
                      color: 'var(--hf-text-faint)', background: 'var(--hf-surface-muted)',
                      letterSpacing: '0.07em',
                      textTransform: 'uppercase' as const,
                      position: 'sticky' as const, top: 0,
                    }}>
                      {letter}
                    </div>
                  )}
                  {groupItems.map(item => (
                    <div
                      key={item.id}
                      onMouseDown={e => {
                        e.preventDefault()
                        onChange(item.id, item.name)
                        setOpen(false)
                        setQuery('')
                      }}
                      style={{
                        padding: '9px 12px', cursor: 'pointer',
                        background: item.id === value ? 'var(--hf-info-soft)' : 'transparent',
                        fontSize: 13,
                        display: 'flex', justifyContent: 'space-between', alignItems: 'center',
                        transition: 'background 0.08s',
                      }}
                      onMouseEnter={e => {
                        if (item.id !== value)
                          (e.currentTarget as HTMLElement).style.background = 'var(--hf-success-soft)'
                      }}
                      onMouseLeave={e => {
                        if (item.id !== value)
                          (e.currentTarget as HTMLElement).style.background = 'transparent'
                      }}
                    >
                      <span style={{ color: 'var(--hf-text)' }}>{item.name}</span>
                      {item.defaultPrice != null && (
                        <span style={{ fontSize: 11, color: 'var(--hf-accent-text)', fontWeight: 600, marginLeft: 8, flexShrink: 0 }}>
                          R {Number(item.defaultPrice).toFixed(2)}
                        </span>
                      )}
                    </div>
                  ))}
                </div>
              ))
            )}
          </div>
        </div>
      )}
    </div>
  )
}

export function PosPage() {
  const qc = useQueryClient()

  // ── UI state ────────────────────────────────────────────────────────────────
  const { section } = useParams<{ section?: string }>()
  const tab: Tab = section === 'stock' || section === 'transactions' || section === 'orders' ? section : 'sell'
  const [cart,        setCart]      = useState<CartItem[]>([])
  const [saleDiscount, setSaleDiscount] = useState('')          // whole-sale discount, percent, as typed
  const [legs,        setLegs]      = useState<Leg[]>([newLeg('CASH'), newLeg('CARD')])   // split payment parts
  const [payment,     setPayment]   = useState('CASH')
  const [tendered,    setTendered]  = useState('')
  const [paymentRef,  setPaymentRef] = useState('')
  const [cardCode,    setCardCode]   = useState('')            // a gift card code: kept only in this open screen, sent only inside the sale
  const [cardBalance, setCardBalance] = useState<number | null>(null)
  const [customer,    setCustomer]  = useState('')
  const [customerPick, setCustomerPick] = useState<CustomerPick | null>(null)
  const [saleErr,     setSaleErr]   = useState('')
  const [itemSearch,  setItemSearch]= useState('')
  const [errMsg,      setErrMsg]    = useState('')
  // localSession shadows the RQ session query for instant banner updates
  // (bypasses staleTime: 30_000 in QueryClient which delays re-renders)
  const [localSession, setLocalSession] = useState<CashSession | null | 'loading'>('loading')

  // modal visibility
  const [cashModal,    setCashModal]   = useState<'open' | 'close' | null>(null)
  const [showStock,    setShowStock]   = useState(false)
  const [showPO,       setShowPO]      = useState(false)
  const [showReceive,  setShowReceive] = useState<PurchaseOrder | null>(null)
  const [showRefund,   setShowRefund]  = useState<Transaction | null>(null)
  const [closeResult, setCloseResult] = useState<CloseResult | null>(null)
  const [showReceipt,  setShowReceipt] = useState<Transaction | null>(null)
  const [showSettings, setShowSettings] = useState(false)
  const [settingsForm, setSettingsForm] = useState<PosSettings | null>(null)
  const [settingsSaved, setSettingsSaved] = useState(false)

  // Several tills (1B-2c). The server ignores the till unless the business has turned several tills on.
  const [tillId, setTillId] = useState<string | null>(getStoredTill())
  const [changingTill, setChangingTill] = useState(false)
  const { data: flags } = useQuery<{ multiTill: boolean; recordPayments: boolean; cashMovements: boolean; exchanges: boolean; stockSource?: string }>({
    queryKey: ['pos-multi-till'],
    queryFn: async () => {
      try {
        const r = await apiClient.get('/api/v1/pos/settings')
        const s = r.data?.data ?? r.data
        return { multiTill: !!s?.multiTill, recordPayments: !!s?.recordPayments, cashMovements: !!s?.cashMovements, exchanges: !!s?.exchanges, stockSource: s?.stockSource }
      } catch { return { multiTill: false, recordPayments: false, cashMovements: false, exchanges: false } }
    },
  })
  const multiTill = !!flags?.multiTill
  const recordPayments = !!flags?.recordPayments
  const cashMovements = !!flags?.cashMovements
  const exchangesOn = !!flags?.exchanges
  const [exchangeOn, setExchangeOn] = useState(false)
  const [xMethod, setXMethod] = useState<'CASH' | 'CARD' | 'EFT'>('CARD')
  const [xTendered, setXTendered] = useState('')
  const [xRef, setXRef] = useState('')
  const [showMovements, setShowMovements] = useState(false)
  const { data: receiptPayments = [] } = useQuery<PaymentRow[]>({
    queryKey: ['pos-payments', showReceipt?.id],
    queryFn: async () => unwrap(await apiClient.get(`/api/v1/pos/transactions/${showReceipt!.id}/payments`)),
    enabled: !!showReceipt && recordPayments,
  })
  const { data: tills = [] } = useQuery<Till[]>({
    queryKey: ['pos-tills'],
    queryFn: async () => unwrap(await apiClient.get('/api/v1/pos/tills')),
    enabled: multiTill,
  })
  const tillKnown = !!tillId && tills.some(t => t.id === tillId && t.active)
  const needTill = multiTill && tills.length > 0 && !tillKnown
  const chooseTill = (id: string | null) => {
    setStoredTill(id); setTillId(id); setChangingTill(false)
    setLocalSession(null)
    qc.invalidateQueries({ queryKey: ['pos-session'] })
  }

  // NEW: was never called at all — the modal below used to build its own,
  // simpler receipt directly from the Transaction object already in memory,
  // which has no tenant name/address/VAT number and no subtotal/VAT
  // breakdown. This is the actual endpoint built for that purpose.
  const { data: receiptData, isLoading: receiptLoading } = useQuery({
    queryKey: ['pos-receipt', showReceipt?.id],
    queryFn: async () => {
      const r = await apiClient.get(`/api/v1/pos/transactions/${showReceipt!.id}/receipt`)
      return r.data?.data ?? r.data
    },
    enabled: !!showReceipt,
  })
  const [expandedTxn,  setExpanded]    = useState<string | null>(null)

  // form state
  const [openFloat,  setOpenFloat]  = useState('500')
  const [closeFloat, setCloseFloat] = useState('')
  const [sNotes,     setSNotes]     = useState('')
  const [stockForm,  setStockForm]  = useState({
    catalogueItemId: '', qtyOnHand: '', reorderLevel: '', costPrice: '', location: '',
  })
  const [poForm, setPOForm] = useState({ supplierName: '', expectedDate: '', notes: '' })
  const [poLines, setPOLines] = useState([{ catalogueItemId: '', itemName: '', qtyOrdered: '', unitCost: '' }])
  const [refundLines,  setRefundLines]  = useState<Record<string, string>>({})
  const [refundDamaged, setRefundDamaged] = useState<Record<string, boolean>>({})
  const [refundReason, setRefundReason] = useState('')
  const [refundCode,   setRefundCode]   = useState('')
  const [asCredit,     setAsCredit]     = useState(false)
  const [creditFor,    setCreditFor]    = useState<{ id: string; number: string } | null>(null)
  const [receiveQtys,  setReceiveQtys]  = useState<Record<string, string>>({})

  // ── Queries ─────────────────────────────────────────────────────────────────

  const { data: summary } = useQuery({
    queryKey: ['pos-summary'],
    queryFn: async () => {
      const r = await apiClient.get('/api/v1/pos/summary')
      return r.data?.data ?? r.data
    },
    refetchInterval: 30_000,
  })

  const { data: stock = [], isLoading: stockLoading } = useQuery<StockItem[]>({
    queryKey: ['pos-stock'],
    queryFn: async () => unwrap(await apiClient.get('/api/v1/pos/stock?size=200')),
  })

  const { data: posSettings, isLoading: settingsLoading } = useQuery<PosSettings>({
    queryKey: ['pos-settings'],
    queryFn: async () => {
      const r = await apiClient.get('/api/v1/pos/settings')
      return r.data?.data ?? r.data
    },
    enabled: showSettings,
  })

  // Settings are lazy-created server-side on first read (defaults), so this
  // just mirrors whatever comes back into the editable form each time the
  // query resolves — same shape as the localSession sync effect above.
  useEffect(() => {
    if (posSettings) setSettingsForm(posSettings)
  }, [posSettings])

  const { data: transactions = [] } = useQuery<Transaction[]>({
    queryKey: ['pos-transactions'],
    queryFn: async () => unwrap(await apiClient.get('/api/v1/pos/transactions?size=50')),
    enabled: tab === 'transactions',
  })

  const { data: purchaseOrders = [] } = useQuery<PurchaseOrder[]>({
    queryKey: ['pos-orders'],
    queryFn: async () => unwrap(await apiClient.get('/api/v1/pos/purchase-orders?size=50')),
    enabled: tab === 'orders',
  })

  const { data: openSession } = useQuery<CashSession | null | undefined>({
    // The till is part of the key so choosing another till fetches that till's session, not a cached one.
    queryKey: ['pos-session', multiTill ? tillId : null],
    queryFn: async () => {
      try {
        const r = await apiClient.get('/api/v1/pos/cash-sessions/current', withTill(multiTill ? tillId : null))
        return r.data ?? null
      } catch {
        return null
      }
    },
    refetchInterval: 60_000,
  })

  // Sync RQ session data into localSession when it arrives from the server
  // This handles page refresh / initial load
  React.useEffect(() => {
    if (openSession !== undefined) {
      setLocalSession(openSession ?? null)
    }
  }, [openSession])

  const { data: catalogueItems = [], isError: catalogueFailed } = useQuery({
    queryKey: ['catalogue-items-pos'],
    retry: 1,
    queryFn: async () => {
      try {
        const r = await apiClient.get('/api/v1/catalogue/items')
        const payload = r.data?.data ?? r.data
        // CatalogueController returns List<T> (plain array), NOT Page<T>
        // unwrap() looks for .content which doesn't exist → returns []
        if (Array.isArray(payload)) return payload
        if (Array.isArray(payload?.content)) return payload.content
        return []
      } catch (e) {
        throw e   // POS-3a: let the page say the list could not be loaded (it used to show an empty list silently)
      }
    },
  })

  // ── Invalidation helper ──────────────────────────────────────────────────────

  const invalidateAll = useCallback(() => {
    qc.invalidateQueries({ queryKey: ['pos-summary'] })
    qc.invalidateQueries({ queryKey: ['pos-stock'] })
    qc.invalidateQueries({ queryKey: ['pos-transactions'] })
    qc.invalidateQueries({ queryKey: ['pos-session'] })
    qc.invalidateQueries({ queryKey: ['pos-attention'] })
  }, [qc])

  // ── Mutations ────────────────────────────────────────────────────────────────

  // One Idempotency-Key per sale: a double-click or a retry after a dropped connection is answered with the
  // first result instead of making a second sale (POS audit F-02). A server answer, good or bad, renews the key.
  // Gift cards are offered as a way to pay only when the business has turned them on. A failure (no right to read, cards off) simply means not offered.
  const { data: cardsOn = false } = useQuery<boolean>({
    queryKey: ['pos-cards-on'], staleTime: 60_000, retry: false,
    queryFn: async () => { try { const r = await apiClient.get('/api/v1/pos/cards/settings'); return !!(r.data?.data ?? r.data)?.enabled } catch { return false } },
  })
  const saleKey = useIdempotencyKey()
  const refundKey = useIdempotencyKey()
  const exchangeKey = useIdempotencyKey()

  const saleMut = useMutation({
    mutationFn: (body: any) => apiClient.post('/api/v1/pos/sell', body, withTill(multiTill ? tillId : null, saleKey.config())),
    onSuccess: (r) => {
      saleKey.renew()
      invalidateAll()
      setCart([]); setTendered(''); setCustomer(''); setCustomerPick(null); setPaymentRef(''); setCardCode(''); setCardBalance(null); setSaleErr('')
      setSaleDiscount(''); setLegs([newLeg('CASH'), newLeg('CARD')])
      setShowReceipt(r.data?.data ?? r.data)
    },
    onError: (e: any) => { afterPosWriteError(saleKey, e); setSaleErr(extractError(e)) },
  })

  const openSeshMut = useMutation({
    mutationFn: (body: any) => apiClient.post('/api/v1/pos/cash-sessions/open', body, withTill(multiTill ? tillId : null)),
    onSuccess: (res) => {
      const session = res.data?.data ?? res.data
      if (session?.id) {
        setLocalSession(session)
        qc.setQueryData(['pos-session'], session)
      }
      setCashModal(null); setErrMsg('')
      qc.invalidateQueries({ queryKey: ['pos-summary'] })
    },
    onError: (e: any) => {
      const msg = extractError(e)
      if (msg.toLowerCase().includes('already open') || msg.toLowerCase().includes('session')) {
        // Close modal immediately — no await so React renders synchronously
        setCashModal(null)
        // Fetch existing session in background and update banner via .then()
        apiClient.get('/api/v1/pos/cash-sessions/current', withTill(multiTill ? tillId : null))
          .then(r => {
            const existing = r.data ?? null
            if (existing?.id) {
              setLocalSession(existing)
              qc.setQueryData(['pos-session'], existing)
            }
          })
          .catch(() => { /* session fetch failed — banner stays orange */ })
        qc.invalidateQueries({ queryKey: ['pos-summary'] })
      } else {
        setErrMsg(msg)
      }
    },
  })

  const closeSeshMut = useMutation({
    mutationFn: ({ id, body }: any) =>
      apiClient.post(`/api/v1/pos/cash-sessions/${id}/close`, body),
    onSuccess: (r: any) => {
      setCloseResult(r?.data?.data ?? r?.data ?? null)   // the count is blind: the result is shown only now
      setLocalSession(null)             // instant orange banner
      qc.setQueryData(['pos-session'], null)
      setCashModal(null); setErrMsg('')
      invalidateAll()
    },
    onError: (e: any) => setErrMsg(extractError(e)),
  })

  const createStockMut = useMutation({
    mutationFn: (body: any) => apiClient.post('/api/v1/pos/stock', body),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['pos-stock'] })
      setShowStock(false); setErrMsg('')
      setStockForm({ catalogueItemId: '', qtyOnHand: '', reorderLevel: '', costPrice: '', location: '' })
    },
    onError: (e: any) => setErrMsg(extractError(e)),
  })

  const createPOMut = useMutation({
    mutationFn: (body: any) => apiClient.post('/api/v1/pos/purchase-orders', body),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['pos-orders'] }); setShowPO(false); setErrMsg('') },
    onError: (e: any) => setErrMsg(extractError(e)),
  })

  const receiveMut = useMutation({
    mutationFn: ({ id, body }: any) =>
      apiClient.post(`/api/v1/pos/purchase-orders/${id}/receive`, body),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['pos-orders'] })
      qc.invalidateQueries({ queryKey: ['pos-stock'] })
      setShowReceive(null); setReceiveQtys({})
    },
    onError: (e: any) => setErrMsg(extractError(e)),
  })

  const refundMut = useMutation({
    mutationFn: ({ id, body }: any) =>
      apiClient.post(`/api/v1/pos/transactions/${id}/refund`, body, withTill(multiTill ? tillId : null, refundKey.config())),
    onSuccess: (r: any, v: any) => {
      refundKey.renew()
      invalidateAll()
      const made = r?.data?.data ?? r?.data
      if (v?.body?.refundMethod === 'STORE_CREDIT' && made?.id) setCreditFor({ id: made.id, number: made.transactionNumber ?? '' })
      setShowRefund(null); setRefundLines({}); setRefundDamaged({}); setRefundReason(''); setRefundCode(''); setAsCredit(false); setErrMsg('')
    },
    onError: (e: any) => { afterPosWriteError(refundKey, e); setErrMsg(extractError(e)) },
  })

  const exchangeMut = useMutation({
    mutationFn: ({ id, body }: any) =>
      apiClient.post(`/api/v1/pos/transactions/${id}/exchange`, body, withTill(multiTill ? tillId : null, exchangeKey.config())),
    onSuccess: () => {
      exchangeKey.renew()
      invalidateAll()
      setCart([])
      setShowRefund(null); setRefundLines({}); setRefundDamaged({}); setRefundReason(''); setRefundCode(''); setErrMsg('')
      setExchangeOn(false); setXTendered(''); setXRef('')
    },
    onError: (e: any) => { afterPosWriteError(exchangeKey, e); setErrMsg(extractError(e)) },
  })

  const settingsMut = useMutation({
    mutationFn: (body: PosSettings) => apiClient.put('/api/v1/pos/settings', body),
    onSuccess: (r) => {
      const updated = r.data?.data ?? r.data
      setSettingsForm(updated)
      qc.setQueryData(['pos-settings'], updated)
      qc.invalidateQueries({ queryKey: ['pos-multi-till'] })
      setErrMsg('')
      setSettingsSaved(true)
      setTimeout(() => setSettingsSaved(false), 2000)
    },
    onError: (e: any) => setErrMsg(extractError(e)),
  })

  // ── Cart helpers ─────────────────────────────────────────────────────────────

  const addToCart = useCallback((item: StockItem) => {
    setCart(prev => {
      const existing = prev.find(x => x.catalogueItemId === item.catalogueItemId)
      if (existing)
        return prev.map(x =>
          x.catalogueItemId === item.catalogueItemId
            ? { ...x, qty: x.qty + 1 }
            : x,
        )
      return [...prev, {
        catalogueItemId: item.catalogueItemId,
        itemName: item.itemName,
        unitPrice: item.sellingPrice,
        qty: 1,
        discountPct: 0,
      }]
    })
  }, [])

  const removeFromCart = (id: string) =>
    setCart(c => c.filter(x => x.catalogueItemId !== id))

  const updateQty = (id: string, q: number) => {
    if (q <= 0) removeFromCart(id)
    else setCart(c => c.map(x => x.catalogueItemId === id ? { ...x, qty: q } : x))
  }

  const updateDiscount = (id: string, d: number) =>
    setCart(c => c.map(x =>
      x.catalogueItemId === id
        ? { ...x, discountPct: Math.min(100, Math.max(0, d)) }
        : x,
    ))

  const handleBarcodeScan = async (code: string) => {
    if (!code.trim()) return
    const found = stock.find(
      s => s.barcode === code.trim() || s.sku === code.trim(),
    )
    if (found) { addToCart(found); setItemSearch(''); return }
    try {
      const r = await apiClient.get(`/api/v1/pos/barcode/${encodeURIComponent(code.trim())}`)
      const item = r.data?.data ?? r.data
      const si = stock.find(s => s.catalogueItemId === item?.catalogueItemId)
      if (si) addToCart(si)
      else setSaleErr(`No stock item for barcode: ${code}`)
    } catch {
      setSaleErr(`Item not found: ${code}`)
    }
    setItemSearch('')
  }

  // ── Totals ───────────────────────────────────────────────────────────────────

  const totals = cart.reduce(
    (acc, item) => {
      const base   = item.unitPrice * item.qty
      const disc   = base * (item.discountPct / 100)
      const net    = base - disc
      // FIX: was checking catItem?.vatExempt (a boolean) — corrected after
      // confirming CatalogueItem has no such field at all. It already has a
      // fully-wired per-item vatRate percentage instead, which
      // CatalogueService.toSummary() already includes in exactly the
      // /api/v1/catalogue/items response this page already fetches — a
      // VAT-exempt item is simply one with vatRate = 0 already set, no new
      // field needed anywhere. Falls back to the standard rate if the item
      // can't be matched or vatRate is missing, same safe default the
      // backend uses.
      const catItem = (catalogueItems as any[]).find(c => c.id === item.catalogueItemId)
      const vatRate = catItem?.vatRate != null ? catItem.vatRate / 100 : VAT_RATE
      const vat     = net * vatRate
      return {
        subtotal: acc.subtotal + base,
        discount: acc.discount + disc,
        vat:      acc.vat + vat,
        total:    acc.total + net + vat,
      }
    },
    { subtotal: 0, discount: 0, vat: 0, total: 0 },
  )

  const saleDiscParsed = parseSaleDiscount(saleDiscount)
  const saleDisc = Number.isNaN(saleDiscParsed) ? 0 : saleDiscParsed

  // T3: the server prices the cart; the browser's sums above are the fallback while the answer is on its way or if it fails.
  const { data: priced } = useQuery<PriceCartResponse | null>({
    queryKey: ['pos-price-cart', JSON.stringify(priceCartBody(cart, saleDisc || 0))],
    queryFn: async () => {
      const r = await apiClient.post('/api/v1/pos/price-cart', priceCartBody(cart, saleDisc || 0))
      return (r.data?.data ?? r.data) as PriceCartResponse
    },
    enabled: cart.length > 0,
    retry: false,
    staleTime: 30_000,
  })
  const shown = chooseTotals(totals, cart.length > 0 ? priced : null)
  const vatLabel = vatLabelFor(cart.length > 0 ? priced : null)

  const change = payment === 'CASH' && tendered
    ? Number(tendered) - shown.total
    : null

  // With VAT-inclusive prices the browser's own sums are not valid, so charging waits for the server's totals.
  const waitingForPrice = (!!posSettings?.pricesIncludeVat || saleDisc > 0) && cart.length > 0 && !priced
  const canCharge =
    cart.length > 0 &&
    !waitingForPrice &&
    !Number.isNaN(saleDiscParsed) &&
    !(payment === 'SPLIT' && splitProblem(shown.total, legs) !== null) &&
    !saleMut.isPending &&
    !(payment === 'CASH' && tendered !== '' && Number(tendered) < shown.total) &&
    !(payment === 'GIFT_CARD' && cardTenderProblem(cardCode, shown.total, cardBalance) !== null)

  const visibleStock = stock.filter(s => {
    if (!itemSearch) return true
    const q = itemSearch.toLowerCase()
    return (
      s.itemName.toLowerCase().includes(q) ||
      (s.sku ?? '').toLowerCase().includes(q) ||
      (s.barcode ?? '').includes(q)
    )
  })

  // ── Stats strip ──────────────────────────────────────────────────────────────

  const STATS = [
    { label: 'Sales today',    value: fmtR(summary?.salesToday ?? 0),    color: 'var(--hf-accent-text)', Icon: TrendingUp   },
    { label: 'Transactions',   value: summary?.transactionsToday ?? 0,    color: 'var(--hf-primary-text)', Icon: Receipt      },
    { label: 'Stock items',    value: summary?.totalStockItems ?? 0,      color: 'var(--hf-text-tertiary)', Icon: Package      },
    { label: 'Low stock',      value: summary?.lowStockItems ?? 0,        color: 'var(--hf-danger-text)', Icon: AlertTriangle },
    { label: 'Pending orders', value: summary?.pendingOrders ?? 0,        color: 'var(--hf-warning-text)', Icon: Truck        },
  ]

  // ─────────────────────────────────────────────────────────────────────────────
  // RENDER
  // ─────────────────────────────────────────────────────────────────────────────

  return (
    <SectionedModulePage config={POS_SECTIONS}
      subtitle="Point of sale · Inventory · Purchase orders"
      action={(
        <div style={{ display: 'flex', gap: 8 }}>
          <button onClick={invalidateAll} style={btnSecondary} title="Refresh all data">
            <RefreshCw size={14} />
          </button>
          <button
            onClick={() => { setShowSettings(true); setErrMsg('') }}
            style={btnSecondary}
            title="POS settings">
            <Settings size={14} />
          </button>
        </div>
      )}
      banner={(
        <>
          <PosAttentionBanner />
          {/* ── Stats ───────────────────────────────────────────────────────────── */}
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(5, 1fr)', gap: 10, marginBottom: 20 }}>
            {STATS.map(({ label, value, color, Icon }) => (
              <div key={label} style={{
                background: 'var(--hf-surface)', border: '1px solid var(--hf-border)',
                borderRadius: 12, padding: '14px 16px',
                display: 'flex', alignItems: 'flex-start', gap: 10,
              }}>
                <div style={{
                  width: 32, height: 32, borderRadius: 8,
                  background: `color-mix(in srgb, ${color} 9%, transparent)`,
                  display: 'flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0,
                }}>
                  <Icon size={15} style={{ color }} />
                </div>
                <div>
                  <div style={{
                    fontSize: typeof value === 'string' ? 15 : 22,
                    fontWeight: 800, color, lineHeight: 1.1,
                  }}>{value}</div>
                  <div style={{ fontSize: 10, color: 'var(--hf-text-faint)', marginTop: 2 }}>{label}</div>
                </div>
              </div>
            ))}
          </div>
            {multiTill && tills.length > 0 && tillKnown && (
              <div style={{ fontSize: 12, marginBottom: 8, color: 'var(--hf-text-muted)' }}>
                Till: <strong>{tills.find(t => t.id === tillId)?.name}</strong>{' '}
                <button onClick={() => setChangingTill(true)} style={{ fontSize: 12, background: 'none', border: 'none', color: 'var(--hf-accent)', cursor: 'pointer' }}>Change</button>
              </div>
            )}
            {/* Cash session banner */}
            {localSession === 'loading' ? null : localSession == null ? (
              <div style={{
                display: 'flex', alignItems: 'center', justifyContent: 'space-between',
                padding: '10px 16px', background: 'var(--hf-warning-soft)',
                border: '1px solid var(--hf-warning-border)', borderRadius: 10, marginBottom: 16,
              }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  <AlertTriangle size={14} style={{ color: 'var(--hf-warning-text)' }} />
                  <span style={{ fontSize: 13, color: 'var(--hf-warning-text-deep)', fontWeight: 500 }}>
                    No cash session open — CASH sales are blocked.
                  </span>
                </div>
                <button
                  onClick={() => { setCashModal('open'); setErrMsg('') }}
                  style={{ ...btnPrimary('var(--hf-warning)'), padding: '6px 14px', fontSize: 12 }}>
                  Open Session
                </button>
              </div>
            ) : (
              <div style={{
                display: 'flex', alignItems: 'center', justifyContent: 'space-between',
                padding: '10px 16px', background: 'var(--hf-success-soft)',
                border: '1px solid var(--hf-success-border)', borderRadius: 10, marginBottom: 16,
              }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                  <CheckCircle size={14} style={{ color: 'var(--hf-success-text-strong)' }} />
                  <span style={{ fontSize: 13, color: 'var(--hf-success-text-strong)', fontWeight: 600 }}>
                    Session {(localSession as CashSession).sessionNumber}
                    {(localSession as CashSession).tillName ? ` · ${(localSession as CashSession).tillName}` : ''}
                  </span>
                  <span style={{ fontSize: 12, color: 'var(--hf-success-text-strong)', opacity: 0.7 }}>
                    · Float {fmtR((localSession as CashSession).openingFloat)}
                    · {(localSession as CashSession).transactionCount} txns
                    · {fmtR((localSession as CashSession).totalSales)} total
                  </span>
                </div>
                <div style={{ display: 'flex', gap: 8 }}>
                  {cashMovements && (
                    <button onClick={() => setShowMovements(true)} style={{ ...btnSecondary, padding: '6px 14px', fontSize: 12 }}>
                      Cash in / out
                    </button>
                  )}
                  <button
                    onClick={() => { setCashModal('close'); setCloseFloat(''); setErrMsg('') }}
                    style={{ ...btnSecondary, padding: '6px 14px', fontSize: 12 }}>
                    Cash Up
                  </button>
                </div>
              </div>
            )}
        </>
      )}
      render={id => {
        switch (id) {
          case 'sell':
          case 'transactions':
          case 'stock':
          case 'orders': return (
            <>
              {/* ════════════════════════════════════════════════════════════════════ */}
              {/* SELL TAB                                                            */}
              {/* ════════════════════════════════════════════════════════════════════ */}
              {tab === 'sell' && (
                <div style={{ display: 'grid', gridTemplateColumns: '1fr 375px', gap: 20 }}>

                  {/* Left — item grid */}
                  <div>
                    {/* Search / barcode bar */}
                    <div style={{ display: 'flex', gap: 8, marginBottom: 14 }}>
                      <div style={{ flex: 1, position: 'relative' }}>
                        <Search size={13} style={{
                          position: 'absolute', left: 10, top: '50%',
                          transform: 'translateY(-50%)', color: 'var(--hf-text-faint)',
                        }} />
                        <input
                          value={itemSearch}
                          onChange={e => setItemSearch(e.target.value)}
                          onKeyDown={e => e.key === 'Enter' && handleBarcodeScan(itemSearch)}
                          placeholder="Search items or scan barcode…"
                          style={{ ...inp, paddingLeft: 32 }}
                        />
                      </div>
                      <button
                        onClick={() => handleBarcodeScan(itemSearch)}
                        style={{ ...btnSecondary, padding: '9px 12px' }}
                        title="Confirm barcode">
                        <Scan size={14} />
                      </button>
                      <PosCustomItem onAdd={line => setCart(prev => [...prev, line])} />
                    </div>

                    {/* Product grid */}
                    <div style={{
                      display: 'grid',
                      gridTemplateColumns: 'repeat(auto-fill, minmax(145px, 1fr))',
                      gap: 8,
                    }}>
                      {visibleStock.filter(s => s.availableQty > 0).map(item => (
                        <button
                          key={item.id}
                          onClick={() => addToCart(item)}
                          style={{
                            padding: 12, border: '1px solid var(--hf-border)',
                            borderRadius: 10, background: 'var(--hf-surface)',
                            cursor: 'pointer', textAlign: 'left', transition: 'all 0.12s',
                          }}
                          onMouseEnter={e => {
                            const el = e.currentTarget as HTMLButtonElement
                            el.style.borderColor = 'var(--hf-accent)'
                            el.style.background  = 'var(--hf-success-soft)'
                          }}
                          onMouseLeave={e => {
                            const el = e.currentTarget as HTMLButtonElement
                            el.style.borderColor = 'var(--hf-border)'
                            el.style.background  = 'var(--hf-surface)'
                          }}
                        >
                          <div style={{ fontSize: 12, fontWeight: 700, color: 'var(--hf-text)', marginBottom: 3, lineHeight: 1.3 }}>
                            {item.itemName}
                          </div>
                          <div style={{ fontSize: 15, fontWeight: 800, color: 'var(--hf-accent-text)' }}>
                            {fmtR(item.sellingPrice)}
                          </div>
                          <div style={{
                            fontSize: 10, marginTop: 2,
                            color: item.lowStock ? 'var(--hf-danger-text)' : 'var(--hf-text-faint)',
                            fontWeight: item.lowStock ? 700 : 400,
                          }}>
                            {item.lowStock ? `⚠ Low: ${item.availableQty}` : `Stock: ${item.availableQty}`}
                          </div>
                        </button>
                      ))}

                      {visibleStock.filter(s => s.availableQty > 0).length === 0 && (
                        <div style={{ gridColumn: '1/-1', padding: '50px 0', textAlign: 'center', color: 'var(--hf-text-disabled)' }}>
                          <Package size={30} style={{ marginBottom: 10, opacity: 0.3 }} />
                          <div style={{ fontSize: 13, color: 'var(--hf-text-faint)', fontWeight: 500 }}>
                            {itemSearch ? 'No match found' : 'No stock items yet — add some in the Stock tab'}
                          </div>
                        </div>
                      )}
                    </div>
                  </div>

                  {/* Right — cart panel */}
                  <div style={{
                    border: '1px solid var(--hf-border)', borderRadius: 12,
                    padding: 16, display: 'flex', flexDirection: 'column',
                  }}>
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 12 }}>
                      <span style={{ fontSize: 14, fontWeight: 700, color: 'var(--hf-text)' }}>Current Sale</span>
                      <span style={{ display: 'inline-flex', gap: 8, alignItems: 'center' }}>
                        <PosHeldSales cart={cart} customer={customer} onHold={() => { setCart([]); setCustomer(''); setCustomerPick(null); setSaleDiscount('') }}
                          onResume={(lines, who) => { setCart(lines); setCustomer(who); setCustomerPick(null) }} />
                        {cart.length > 0 && (
                          <button onClick={() => { setCart([]); setSaleDiscount('') }} style={{ background: 'none', border: 'none', cursor: 'pointer', color: 'var(--hf-text-faint)', fontSize: 12 }}>
                            Clear
                          </button>
                        )}
                      </span>
                    </div>

                    {/* Cart items */}
                    <div style={{ flex: 1, marginBottom: 12, minHeight: 80 }}>
                      {cart.length === 0 ? (
                        <div style={{ textAlign: 'center', padding: '40px 0', color: 'var(--hf-text-disabled)' }}>
                          <ShoppingCart size={26} style={{ marginBottom: 8, opacity: 0.3 }} />
                          <div style={{ fontSize: 12 }}>Tap items or scan barcode</div>
                        </div>
                      ) : (
                        <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                          {cart.map(item => (
                            <div key={item.catalogueItemId} style={{ background: 'var(--hf-surface-muted)', borderRadius: 8, padding: '10px 12px' }}>
                              {/* Item row */}
                              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', marginBottom: 6 }}>
                                <span style={{ fontSize: 12, fontWeight: 600, color: 'var(--hf-text)', flex: 1, marginRight: 6 }}>
                                  {item.itemName}
                                </span>
                                <button
                                  onClick={() => removeFromCart(item.catalogueItemId)}
                                  style={{ background: 'none', border: 'none', cursor: 'pointer', color: 'var(--hf-text-disabled)', padding: 0 }}>
                                  <X size={11} />
                                </button>
                              </div>
                              {/* Qty + total */}
                              <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                                <button
                                  onClick={() => updateQty(item.catalogueItemId, item.qty - 1)}
                                  style={{ width: 22, height: 22, borderRadius: 4, border: '1px solid var(--hf-border)', background: 'var(--hf-surface)', cursor: 'pointer', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
                                  <Minus size={10} />
                                </button>
                                <span style={{ fontSize: 13, fontWeight: 700, minWidth: 20, textAlign: 'center' }}>
                                  {item.qty}
                                </span>
                                <button
                                  onClick={() => updateQty(item.catalogueItemId, item.qty + 1)}
                                  style={{ width: 22, height: 22, borderRadius: 4, border: '1px solid var(--hf-border)', background: 'var(--hf-surface)', cursor: 'pointer', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
                                  <Plus size={10} />
                                </button>
                                <span style={{ fontSize: 11, color: 'var(--hf-text-faint)', flex: 1, textAlign: 'right' }}>
                                  @ {fmtR(item.unitPrice)}
                                </span>
                                <span style={{ fontSize: 13, fontWeight: 700, color: 'var(--hf-text)', minWidth: 65, textAlign: 'right' }}>
                                  {fmtR(item.unitPrice * item.qty * (1 - item.discountPct / 100))}
                                </span>
                              </div>
                              {/* Per-item discount */}
                              <div style={{ display: 'flex', alignItems: 'center', gap: 5, marginTop: 5 }}>
                                <span style={{ fontSize: 10, color: 'var(--hf-text-faint)' }}>Disc %</span>
                                <input
                                  type="number" min="0" max="100"
                                  value={item.discountPct || ''}
                                  onChange={e => updateDiscount(item.catalogueItemId, Number(e.target.value))}
                                  placeholder="0"
                                  style={{ width: 50, padding: '2px 6px', border: '1px solid var(--hf-border)', borderRadius: 4, fontSize: 11, textAlign: 'center', background: 'var(--hf-surface)' }}
                                />
                                {item.discountPct > 0 && (
                                  <span style={{ fontSize: 10, color: 'var(--hf-accent-text)' }}>
                                    − {fmtR(item.unitPrice * item.qty * item.discountPct / 100)}
                                  </span>
                                )}
                              </div>
                            </div>
                          ))}
                        </div>
                      )}
                    </div>

                    {cart.length > 0 && (
                      <div style={{ display: 'flex', alignItems: 'center', gap: 6, marginBottom: 8, fontSize: 11 }}>
                        <span style={{ color: 'var(--hf-text-faint)' }}>Sale discount %</span>
                        <input type="number" min="0" max="100" aria-label="Sale discount percent" value={saleDiscount}
                          onChange={e => setSaleDiscount(e.target.value)} placeholder="0"
                          style={{ width: 56, padding: '2px 6px', border: `1px solid ${Number.isNaN(saleDiscParsed) ? 'var(--hf-danger)' : 'var(--hf-border)'}`, borderRadius: 4, fontSize: 11, textAlign: 'center', background: 'var(--hf-surface)' }} />
                        {Number.isNaN(saleDiscParsed) && <span style={{ color: 'var(--hf-danger-text)' }}>0 to 100</span>}
                      </div>
                    )}

                    {/* Totals */}
                    {cart.length > 0 && (
                      <div style={{ borderTop: '1px solid var(--hf-border-subtle)', paddingTop: 10, marginBottom: 10 }}>
                        {shown.discount > 0 && (
                          <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 12, color: 'var(--hf-accent-text)', marginBottom: 2 }}>
                            <span>Discount</span><span>− {fmtR(shown.discount)}</span>
                          </div>
                        )}
                        <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 12, color: 'var(--hf-text-muted)', marginBottom: 2 }}>
                          <span>Subtotal (excl. VAT)</span><span>{fmtR(shown.subtotal - shown.discount)}</span>
                        </div>
                        <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 12, color: 'var(--hf-text-muted)', marginBottom: 7 }}>
                          <span>{vatLabel}</span><span>{fmtR(shown.vat)}</span>
                        </div>
                        <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 18, fontWeight: 800, color: 'var(--hf-text)', borderTop: '1px solid var(--hf-border)', paddingTop: 8 }}>
                          <span>Total</span><span>{fmtR(shown.total)}</span>
                        </div>
                      </div>
                    )}

                    {/* Payment method + tendered */}
                    <div style={{ display: 'flex', flexDirection: 'column', gap: 8, marginBottom: 10 }}>
                      <PosCustomerPicker
                        text={customer}
                        picked={customerPick}
                        onText={setCustomer}
                        onPick={setCustomerPick}
                        style={{ ...inp, fontSize: 12 }}
                      />
                      <div style={{ display: 'grid', gridTemplateColumns: `repeat(${cardsOn ? 6 : 5}, 1fr)`, gap: 5 }}>
                        {['CASH', 'CARD', 'EFT', 'ACCOUNT', 'SPLIT', ...(cardsOn ? ['GIFT_CARD'] : [])].map(m => (
                          <button key={m} onClick={() => { setPayment(m); if (m !== 'GIFT_CARD') { setCardCode(''); setCardBalance(null) } }} style={{
                            padding: '7px 4px',
                            border: `1px solid ${payment === m ? 'var(--hf-primary)' : 'var(--hf-border)'}`,
                            borderRadius: 7, fontSize: 11,
                            fontWeight: payment === m ? 700 : 400,
                            background: payment === m ? 'var(--hf-primary)' : 'var(--hf-surface)',
                            color: payment === m ? 'var(--hf-text-on-solid)' : 'var(--hf-text-tertiary)',
                            cursor: 'pointer',
                          }}>
                            {m === 'GIFT_CARD' ? 'GIFT CARD' : m}
                          </button>
                        ))}
                      </div>
                      {payment === 'GIFT_CARD' && (
                        <PosGiftCardTender total={shown.total} code={cardCode} onCode={setCardCode} balance={cardBalance} onBalance={setCardBalance} />
                      )}
                      {payment === 'SPLIT' && (
                        <PosSplitTender total={shown.total} legs={legs} onLegs={setLegs} />
                      )}
                      {payment === 'CASH' && (
                        <input
                          type="number"
                          value={tendered}
                          onChange={e => setTendered(e.target.value)}
                          placeholder={`Tendered (min ${fmtR(shown.total)})`}
                          style={{ ...inp, fontSize: 12 }}
                        />
                      )}
                      {(payment === 'EFT' || payment === 'CARD') && (
                        <input
                          value={paymentRef}
                          onChange={e => setPaymentRef(e.target.value)}
                          placeholder={
                            payment === 'EFT'
                              ? 'EFT reference / proof of payment number'
                              : 'Card authorisation code (optional)'
                          }
                          style={{ ...inp, fontSize: 12 }}
                        />
                      )}
                      {referenceWarning(paymentRef) && (
                        <div role="alert" style={{ fontSize: 12, color: '#b91c1c' }}>{referenceWarning(paymentRef)}</div>
                      )}
                      {change !== null && change >= 0 && (
                        <div style={{ padding: '8px 12px', background: 'var(--hf-success-soft-strong)', borderRadius: 8, fontSize: 14, fontWeight: 700, color: 'var(--hf-success-text-strong)', textAlign: 'center' }}>
                          Change: {fmtR(change)}
                        </div>
                      )}
                    </div>

                    {saleErr && (
                      <div style={{ color: 'var(--hf-danger-text)', fontSize: 12, marginBottom: 8, padding: '6px 10px', background: 'var(--hf-danger-soft)', borderRadius: 6 }}>
                        {saleErr}
                      </div>
                    )}

                    <button
                      disabled={!canCharge}
                      onClick={() => saleMut.mutate({
                        customerName: customer || null,
                        customerId: customerPick?.id ?? undefined,
                        clientTransactionId: saleKey.key(),
                        paymentMethod: payment,
                        amountTendered: payment === 'GIFT_CARD' || payment === 'SPLIT' ? null : tendered ? Number(tendered) : null,
                        paymentRef: payment === 'GIFT_CARD' ? cardCode.trim() : payment === 'SPLIT' ? null : paymentRef || null,
                        ...(payment === 'SPLIT' ? { splitPayments: legsBody(legs) } : {}),
                        ...(saleDisc > 0 ? { transactionDiscountPct: saleDisc } : {}),
                        items: saleLines(cart),
                      })}
                      style={{
                        background: canCharge ? 'var(--hf-accent)' : 'var(--hf-text-faint)',
                        color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 10,
                        padding: '13px', fontSize: 15, fontWeight: 800,
                        cursor: canCharge ? 'pointer' : 'not-allowed', width: '100%',
                      }}>
                      {saleMut.isPending ? 'Processing…' : `Charge ${fmtR(shown.total)}`}
                    </button>
                  </div>
                </div>
              )}

              {/* ════════════════════════════════════════════════════════════════════ */}
              {/* STOCK TAB                                                           */}
              {/* ════════════════════════════════════════════════════════════════════ */}
              {tab === 'stock' && (
                <div>
                  <PosRunningLow stockSource={flags?.stockSource} />
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 14 }}>
                    <div style={{ display: 'flex', gap: 8 }}>
                      {(summary?.lowStockItems ?? 0) > 0 && (
                        <span style={{ display: 'flex', alignItems: 'center', gap: 4, background: 'var(--hf-danger-soft)', color: 'var(--hf-danger-text)', padding: '5px 12px', borderRadius: 20, fontSize: 11, fontWeight: 600 }}>
                          <AlertTriangle size={11} /> {summary.lowStockItems} low stock
                        </span>
                      )}
                    </div>
                    {flags?.stockSource === 'SUPPLYCHAIN'
                      ? <PosStockManagedNote what="stock" />
                      : (
                        <button onClick={() => { setShowStock(true); setErrMsg('') }} style={btnPrimary()}>
                          <Plus size={14} /> Add Stock Item
                        </button>
                      )}
                  </div>

                  {stockLoading ? (
                    <div style={{ textAlign: 'center', padding: 40, color: 'var(--hf-text-faint)' }}>Loading…</div>
                  ) : stock.length === 0 ? (
                    <div style={{ textAlign: 'center', padding: '50px 0', color: 'var(--hf-text-faint)' }}>
                      <Package size={34} style={{ marginBottom: 12, opacity: 0.3 }} />
                      <div style={{ fontWeight: 600, color: 'var(--hf-text-tertiary)' }}>No stock items yet</div>
                      <div style={{ fontSize: 12, marginTop: 3 }}>Add catalogue items to start tracking inventory.</div>
                    </div>
                  ) : (
                    <div style={{ border: '1px solid var(--hf-border)', borderRadius: 10, overflow: 'hidden' }}>
                      <table style={{ width: '100%', borderCollapse: 'collapse' }}>
                        <thead>
                          <tr>
                            {['Item', 'Available', 'On Hand', 'Reorder At', 'Cost', 'Sell Price', 'Location', 'Status'].map(h => (
                              <th key={h} style={TH}>{h}</th>
                            ))}
                          </tr>
                        </thead>
                        <tbody>
                          {stock.map((s, i) => (
                            <tr key={s.id} style={{ background: i % 2 === 0 ? 'var(--hf-surface)' : 'var(--hf-surface-muted)' }}>
                              <td style={TD}>
                                <div style={{ fontWeight: 600, fontSize: 13, color: 'var(--hf-text)' }}>{s.itemName}</div>
                                {s.sku && <div style={{ fontSize: 10, color: 'var(--hf-text-faint)' }}>SKU: {s.sku}</div>}
                              </td>
                              <td style={TD}>
                                <span style={{ fontWeight: 800, fontSize: 15, color: s.lowStock ? 'var(--hf-danger-text)' : 'var(--hf-text)' }}>
                                  {s.availableQty}
                                </span>
                              </td>
                              <td style={TD}><span style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>{s.qtyOnHand}</span></td>
                              <td style={TD}><span style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>{s.reorderLevel}</span></td>
                              <td style={TD}><span style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>{fmtR(s.costPrice)}</span></td>
                              <td style={TD}><span style={{ fontWeight: 700, color: 'var(--hf-accent-text)' }}>{fmtR(s.sellingPrice)}</span></td>
                              <td style={TD}><span style={{ fontSize: 11, color: 'var(--hf-text-faint)' }}>{s.location || '—'}</span></td>
                              <td style={TD}>
                                {s.lowStock ? (
                                  <span style={{ display: 'flex', alignItems: 'center', gap: 3, background: 'var(--hf-danger-soft)', color: 'var(--hf-danger-text)', padding: '2px 8px', borderRadius: 20, fontSize: 10, fontWeight: 700, width: 'fit-content' }}>
                                    <AlertTriangle size={9} /> LOW
                                  </span>
                                ) : (
                                  <span style={{ background: 'var(--hf-success-soft-strong)', color: 'var(--hf-success-text-strong)', padding: '2px 8px', borderRadius: 20, fontSize: 10, fontWeight: 600 }}>
                                    OK
                                  </span>
                                )}
                              </td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  )}
                </div>
              )}

              {/* ════════════════════════════════════════════════════════════════════ */}
              {/* TRANSACTIONS TAB                                                    */}
              {/* ════════════════════════════════════════════════════════════════════ */}
              {tab === 'transactions' && (
                <div>
                  {transactions.length === 0 ? (
                    <div style={{ textAlign: 'center', padding: '50px 0', color: 'var(--hf-text-faint)' }}>
                      <Receipt size={34} style={{ marginBottom: 12, opacity: 0.3 }} />
                      <div style={{ fontWeight: 600, color: 'var(--hf-text-tertiary)' }}>No transactions yet</div>
                    </div>
                  ) : (
                    <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
                      {transactions.map(t => {
                        const open = expandedTxn === t.id
                        return (
                          <div key={t.id} style={{ border: '1px solid var(--hf-border)', borderRadius: 10, overflow: 'hidden' }}>
                            {/* Row header */}
                            <div
                              onClick={() => setExpanded(open ? null : t.id)}
                              style={{ display: 'flex', alignItems: 'center', padding: '12px 16px', cursor: 'pointer', background: open ? 'var(--hf-surface-muted)' : 'var(--hf-surface)', gap: 12 }}>
                              <div style={{ flex: 1 }}>
                                <div style={{ display: 'flex', alignItems: 'center', gap: 7, marginBottom: 2 }}>
                                  <span style={{ fontWeight: 700, fontSize: 13, color: 'var(--hf-text)' }}>{t.transactionNumber}</span>
                                  <StatusBadge status={t.status} />
                                  <span style={{ fontSize: 10, color: 'var(--hf-text-muted)', background: 'var(--hf-surface-sunken)', padding: '1px 6px', borderRadius: 20 }}>
                                    {t.paymentMethod}
                                  </span>
                                </div>
                                <div style={{ fontSize: 11, color: 'var(--hf-text-faint)' }}>
                                  {t.customerName || 'Walk-in'} · {t.servedByName || '—'} · {fmtDate(t.createdAt)}
                                  {t.cashSessionNumber && <> · {t.cashSessionNumber}</>}
                                </div>
                              </div>
                              <div style={{ textAlign: 'right', flexShrink: 0 }}>
                                <div style={{ fontWeight: 800, fontSize: 15, color: 'var(--hf-text)' }}>{fmtR(t.totalAmount)}</div>
                                {(t.changeGiven ?? 0) > 0 && (
                                  <div style={{ fontSize: 10, color: 'var(--hf-accent-text)' }}>Chg: {fmtR(t.changeGiven)}</div>
                                )}
                              </div>
                              <ChevronDown size={14} style={{ color: 'var(--hf-text-faint)', transform: open ? 'rotate(180deg)' : 'none', transition: 'transform 0.15s', flexShrink: 0 }} />
                            </div>

                            {/* Expanded detail */}
                            {open && (
                              <div style={{ borderTop: '1px solid var(--hf-border-subtle)', padding: '12px 16px', background: 'var(--hf-surface-muted)' }}>
                                {t.items?.length > 0 && (
                                  <table style={{ width: '100%', borderCollapse: 'collapse', marginBottom: 12 }}>
                                    <thead>
                                      <tr>
                                        {['Item', 'Qty', 'Unit Price', 'Disc %', 'VAT', 'Total'].map(h => (
                                          <th key={h} style={{ ...TH, padding: '5px 10px', background: 'var(--hf-surface-sunken)' }}>{h}</th>
                                        ))}
                                      </tr>
                                    </thead>
                                    <tbody>
                                      {t.items.map(li => (
                                        <tr key={li.id}>
                                          <td style={{ ...TD, padding: '5px 10px' }}>{li.itemName}</td>
                                          <td style={{ ...TD, padding: '5px 10px' }}>{li.qty}</td>
                                          <td style={{ ...TD, padding: '5px 10px' }}>{fmtR(li.unitPrice)}</td>
                                          <td style={{ ...TD, padding: '5px 10px', color: 'var(--hf-accent-text)' }}>{li.discountPct > 0 ? `${li.discountPct}%` : '—'}</td>
                                          <td style={{ ...TD, padding: '5px 10px' }}>{fmtR(li.vatAmount)}</td>
                                          <td style={{ ...TD, padding: '5px 10px', fontWeight: 700 }}>{fmtR(li.lineTotal)}</td>
                                        </tr>
                                      ))}
                                    </tbody>
                                  </table>
                                )}
                                <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end', alignItems: 'center' }}>
                                  {t.paymentMethod === 'ACCOUNT' && <PosSaleInvoice saleId={t.id} money={fmtR} />}
                                  <button onClick={() => setShowReceipt(t)} style={{ ...btnSecondary, fontSize: 12 }}>
                                    <Printer size={13} /> Receipt
                                  </button>
                                  {t.status === 'COMPLETED' && (
                                    <PosVoidButton saleId={t.id} saleNumber={t.transactionNumber} onDone={invalidateAll} />
                                  )}
                                  {t.status === 'COMPLETED' && (
                                    <button
                                      onClick={() => { setShowRefund(t); setRefundLines({}); setRefundDamaged({}); setRefundReason(''); setRefundCode(''); setAsCredit(false); setErrMsg(''); setExchangeOn(false); setXTendered(''); setXRef('') }}
                                      style={{ ...btnSecondary, fontSize: 12, color: 'var(--hf-warning-text)', borderColor: 'var(--hf-warning-border)' }}>
                                      <RotateCcw size={13} /> Refund
                                    </button>
                                  )}
                                </div>
                              </div>
                            )}
                          </div>
                        )
                      })}
                    </div>
                  )}
                </div>
              )}

              {/* ════════════════════════════════════════════════════════════════════ */}
              {/* PURCHASE ORDERS TAB                                                 */}
              {/* ════════════════════════════════════════════════════════════════════ */}
              {tab === 'orders' && (
                <div>
                  <div style={{ display: 'flex', justifyContent: 'flex-end', marginBottom: 14 }}>
                    {flags?.stockSource === 'SUPPLYCHAIN'
                      ? <PosStockManagedNote what="orders" />
                      : (
                        <button onClick={() => { setShowPO(true); setErrMsg('') }} style={btnPrimary()}>
                          <Plus size={14} /> New Purchase Order
                        </button>
                      )}
                  </div>

                  {purchaseOrders.length === 0 ? (
                    <div style={{ textAlign: 'center', padding: '50px 0', color: 'var(--hf-text-faint)' }}>
                      <Truck size={34} style={{ marginBottom: 12, opacity: 0.3 }} />
                      <div style={{ fontWeight: 600, color: 'var(--hf-text-tertiary)' }}>No purchase orders yet</div>
                    </div>
                  ) : (
                    <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                      {purchaseOrders.map(po => (
                        <div key={po.id} style={{ border: '1px solid var(--hf-border)', borderRadius: 10, padding: '14px 16px' }}>
                          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', marginBottom: 10 }}>
                            <div>
                              <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 3 }}>
                                <span style={{ fontWeight: 700, fontSize: 13 }}>{po.orderNumber}</span>
                                <StatusBadge status={po.status} />
                              </div>
                              <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>
                                {po.supplierName} · Ordered {fmtDateShort(po.orderDate)}
                                {po.expectedDate && ` · Expected ${fmtDateShort(po.expectedDate)}`}
                              </div>
                            </div>
                            <div style={{ textAlign: 'right' }}>
                              <div style={{ fontWeight: 800, fontSize: 15 }}>{fmtR(po.totalAmount)}</div>
                              <div style={{ fontSize: 10, color: 'var(--hf-text-faint)' }}>incl. VAT</div>
                            </div>
                          </div>

                          {/* PO lines */}
                          <div style={{ background: 'var(--hf-surface-muted)', borderRadius: 7, padding: '8px 12px', marginBottom: 10 }}>
                            {po.items?.map(li => (
                              <div key={li.id} style={{ display: 'flex', justifyContent: 'space-between', fontSize: 12, padding: '3px 0', color: 'var(--hf-text-secondary)' }}>
                                <span>{li.itemName}</span>
                                <span style={{ color: 'var(--hf-text-muted)' }}>
                                  {li.qtyReceived}/{li.qtyOrdered} received
                                  {li.fullyReceived && <span style={{ color: 'var(--hf-success-text-strong)', marginLeft: 5, fontWeight: 700 }}>✓</span>}
                                </span>
                              </div>
                            ))}
                          </div>

                          {(po.status === 'ORDERED' || po.status === 'PARTIALLY_RECEIVED') && (
                            <div style={{ display: 'flex', justifyContent: 'flex-end' }}>
                              <button
                                onClick={() => { setShowReceive(po); setReceiveQtys({}) }}
                                style={{ ...btnPrimary('var(--hf-accent)'), fontSize: 12 }}>
                                <Truck size={13} /> Receive Stock
                              </button>
                            </div>
                          )}
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              )}
            </>
          )
          case 'reports': return <><PosSalesReport /><PosSuspiciousReport /></>
          case 'laybys': return <PosLaybys />
          case 'promotions': return <PosPromotions />
          case 'cash-ups': return <PosReconciliation />
          case 'margin': return <PosMarginReport />
          case 'ledger-check': return <PosLedgerRecon />
          case 'untyped-items': return <PosUntypedItems />
          case 'tax-classes': return <PosTaxClasses />
          case 'account-invoices': return <PosAccountInvoices />
          case 'gift-cards': return <PosGiftCards />
          case 'loyalty': return <PosLoyalty />
          default: return null
        }
      }}>
      {/* ══════════════════════════════════════════════════════════════════════ */}
      {/* MODALS                                                                */}
      {/* ══════════════════════════════════════════════════════════════════════ */}

      {/* Cash in / out (2B) */}
      {showMovements && localSession && localSession !== 'loading' && (
        <div style={MODAL_BG}>
          <div style={modalBox(520)}>
            <PosCashMovementDialog
              sessionId={(localSession as CashSession).id}
              onClose={() => setShowMovements(false)}
              onRecorded={() => { qc.invalidateQueries({ queryKey: ['pos-session'] }) }} />
          </div>
        </div>
      )}

      {/* Cash session modal */}
      {cashModal && (
        <div style={MODAL_BG}>
          <div style={modalBox(440)}>
            {modalHeader(
              cashModal === 'open' ? 'Open Cash Session' : 'Close Session (Cash Up)',
              () => setCashModal(null),
            )}

            {cashModal === 'open' && (
              <>
                <div style={{ marginBottom: 12 }}>
                  <label style={lbl}>Opening Float (cash in drawer) *</label>
                  <input type="number" value={openFloat} onChange={e => setOpenFloat(e.target.value)} style={inp} autoFocus />
                </div>
                <div style={{ marginBottom: 18 }}>
                  <label style={lbl}>Notes</label>
                  <input value={sNotes} onChange={e => setSNotes(e.target.value)} placeholder="e.g. Morning shift — Thabang" style={inp} />
                </div>
                <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end' }}>
                  <button onClick={() => setCashModal(null)} style={btnCancel}>Cancel</button>
                  <button
                    disabled={!openFloat || openSeshMut.isPending}
                    onClick={() => openSeshMut.mutate({ openingFloat: Number(openFloat), notes: sNotes || null })}
                    style={btnPrimary('var(--hf-accent)')}>
                    {openSeshMut.isPending ? 'Opening…' : 'Open Session'}
                  </button>
                </div>
              </>
            )}

            {cashModal === 'close' && (
              <>
                {localSession && localSession !== 'loading' && (
                  <div style={{ marginBottom: 14, padding: '12px 14px', background: 'var(--hf-success-soft)', border: '1px solid var(--hf-success-border)', borderRadius: 8, fontSize: 13 }}>
                    {[
                      ['Session',       (localSession as CashSession).sessionNumber],
                      ['Opening float', fmtR((localSession as CashSession).openingFloat)],
                    ].map(([l, v]) => (
                      <div key={l} style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 3 }}>
                        <span style={{ color: 'var(--hf-text-secondary)' }}>{l}</span>
                        <span style={{ fontWeight: 600 }}>{v}</span>
                      </div>
                    ))}
                    <div style={{ marginTop: 6, fontSize: 12, color: 'var(--hf-text-secondary)' }}>
                      Count the drawer first. What it should hold is shown after you close.
                    </div>
                  </div>
                )}
                <div style={{ marginBottom: 12 }}>
                  <label style={lbl}>Physical cash count *</label>
                  <input
                    type="number" value={closeFloat}
                    onChange={e => setCloseFloat(e.target.value)}
                    placeholder="e.g. 685.00" style={inp} autoFocus
                  />
                </div>
                <div style={{ marginBottom: 18 }}>
                  <label style={lbl}>Notes</label>
                  <input value={sNotes} onChange={e => setSNotes(e.target.value)} placeholder="e.g. Morning shift — Thabang" style={inp} />
                </div>
                <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end' }}>
                  <button onClick={() => setCashModal(null)} style={btnCancel}>Cancel</button>
                  <button
                    disabled={!openFloat || openSeshMut.isPending}
                    onClick={() => openSeshMut.mutate({ openingFloat: Number(openFloat), notes: sNotes || null })}
                    style={btnPrimary('var(--hf-accent)')}>
                    {openSeshMut.isPending ? 'Opening…' : 'Open Session'}
                  </button>
                </div>
              </>
            )}

            {cashModal === 'close' && (
              <>
                {localSession && localSession !== 'loading' && (
                  <div style={{ marginBottom: 14, padding: '12px 14px', background: 'var(--hf-success-soft)', border: '1px solid var(--hf-success-border)', borderRadius: 8, fontSize: 13 }}>
                    {[
                      ['Session',       (localSession as CashSession).sessionNumber],
                      ['Opening float', fmtR((localSession as CashSession).openingFloat)],
                    ].map(([l, v]) => (
                      <div key={l} style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 3 }}>
                        <span style={{ color: 'var(--hf-text-secondary)' }}>{l}</span>
                        <span style={{ fontWeight: 600 }}>{v}</span>
                      </div>
                    ))}
                    <div style={{ marginTop: 6, fontSize: 12, color: 'var(--hf-text-secondary)' }}>
                      Count the drawer first. What it should hold is shown after you close.
                    </div>
                  </div>
                )}
                <div style={{ marginBottom: 12 }}>
                  <label style={lbl}>Physical cash count *</label>
                  <input
                    type="number" value={closeFloat}
                    onChange={e => setCloseFloat(e.target.value)}
                    placeholder="e.g. 685.00" style={inp} autoFocus
                  />
                  {closeFloat && localSession && localSession !== 'loading' && (() => {
                    const ls = localSession as CashSession
                    const expected = (ls.openingFloat ?? 0) + (ls.expectedCash ?? 0)
                    const variance = Number(closeFloat) - expected
                    return (
                      <div style={{ marginTop: 6, padding: '7px 12px', background: variance >= 0 ? 'var(--hf-success-soft)' : 'var(--hf-danger-soft)', borderRadius: 7, fontSize: 13, fontWeight: 700, color: variance >= 0 ? 'var(--hf-success-text-strong)' : 'var(--hf-danger-text)' }}>
                        Variance: {variance >= 0 ? '+' : ''}{fmtR(variance)} ({variance >= 0 ? 'surplus' : 'short'})
                      </div>
                    )
                  })()}
                </div>
                <div style={{ marginBottom: 18 }}>
                  <label style={lbl}>Notes</label>
                  <input value={sNotes} onChange={e => setSNotes(e.target.value)} placeholder="End-of-shift notes" style={inp} />
                </div>
                <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end' }}>
                  <button onClick={() => setCashModal(null)} style={btnCancel}>Cancel</button>
                  <button
                    disabled={!closeFloat || closeSeshMut.isPending}
                    onClick={() => (localSession as CashSession)?.id && closeSeshMut.mutate({
                      id: (localSession as CashSession).id,
                      body: { closingFloat: Number(closeFloat), notes: sNotes || null },
                    })}
                    style={btnPrimary('var(--hf-danger)')}>
                    {closeSeshMut.isPending ? 'Closing…' : 'Close Session'}
                  </button>
                </div>
              </>
            )}

            <ErrMsg msg={errMsg} />
          </div>
        </div>
      )}

      {/* Add stock item modal */}
      {showStock && (
        <div style={MODAL_BG}>
          <div style={modalBox(480)}>
            {modalHeader('Add Stock Item', () => setShowStock(false))}
            <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
              <div>
                <label style={lbl}>Catalogue Item *</label>
                <CatalogueCombo
                  items={catalogueItems as any[]}
                  value={stockForm.catalogueItemId}
                  onChange={(id) => setStockForm(p => ({ ...p, catalogueItemId: id }))}
                  placeholder="Search catalogue items…"
                />
                {catalogueFailed && (
                  <div role="alert" style={{ color: 'var(--hf-danger-text)', fontSize: 11, marginTop: 4 }}>
                    The catalogue could not be loaded. You may not have permission to read it, or the server did not answer.
                  </div>
                )}
              </div>
              <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
                <div>
                  <label style={lbl}>Opening Qty</label>
                  <input type="number" value={stockForm.qtyOnHand} onChange={e => setStockForm(p => ({ ...p, qtyOnHand: e.target.value }))} placeholder="0" style={inp} />
                </div>
                <div>
                  <label style={lbl}>Reorder Level</label>
                  <input type="number" value={stockForm.reorderLevel} onChange={e => setStockForm(p => ({ ...p, reorderLevel: e.target.value }))} placeholder="5" style={inp} />
                </div>
                <div>
                  <label style={lbl}>Cost Price (R)</label>
                  <input type="number" value={stockForm.costPrice} onChange={e => setStockForm(p => ({ ...p, costPrice: e.target.value }))} placeholder="0.00" style={inp} />
                </div>
                <div>
                  <label style={lbl}>Location</label>
                  <input value={stockForm.location} onChange={e => setStockForm(p => ({ ...p, location: e.target.value }))} placeholder="Shelf A1" style={inp} />
                </div>
              </div>
            </div>
            <ErrMsg msg={errMsg} />
            <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end', marginTop: 18 }}>
              <button onClick={() => setShowStock(false)} style={btnCancel}>Cancel</button>
              <button
                disabled={!stockForm.catalogueItemId || createStockMut.isPending}
                onClick={() => createStockMut.mutate({
                  catalogueItemId: stockForm.catalogueItemId,
                  qtyOnHand:   Number(stockForm.qtyOnHand)   || 0,
                  reorderLevel: Number(stockForm.reorderLevel) || 0,
                  reorderQty:  10,
                  costPrice:   Number(stockForm.costPrice)   || 0,
                  location:    stockForm.location || null,
                })}
                style={btnPrimary()}>
                {createStockMut.isPending ? 'Adding…' : 'Add Stock Item'}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Receive stock modal */}
      {showReceive && (
        <div style={MODAL_BG}>
          <div style={modalBox(520)}>
            {modalHeader(`Receive Stock — ${showReceive.orderNumber}`, () => setShowReceive(null))}
            <div style={{ display: 'flex', flexDirection: 'column', gap: 8, marginBottom: 18 }}>
              {showReceive.items?.filter(li => !li.fullyReceived).map(li => (
                <div key={li.id} style={{ display: 'flex', alignItems: 'center', gap: 12, padding: '10px 14px', background: 'var(--hf-surface-muted)', borderRadius: 8 }}>
                  <div style={{ flex: 1 }}>
                    <div style={{ fontWeight: 600, fontSize: 13 }}>{li.itemName}</div>
                    <div style={{ fontSize: 11, color: 'var(--hf-text-faint)' }}>
                      Ordered: {li.qtyOrdered} · Received so far: {li.qtyReceived}
                    </div>
                  </div>
                  <div>
                    <label style={lbl}>Qty receiving</label>
                    <input
                      type="number" min="0" max={li.qtyOrdered - li.qtyReceived}
                      value={receiveQtys[li.id] ?? ''}
                      onChange={e => setReceiveQtys(p => ({ ...p, [li.id]: e.target.value }))}
                      placeholder={String(li.qtyOrdered - li.qtyReceived)}
                      style={{ ...inp, width: 90 }}
                    />
                  </div>
                </div>
              ))}
            </div>
            <ErrMsg msg={errMsg} />
            <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end' }}>
              <button onClick={() => setShowReceive(null)} style={btnCancel}>Cancel</button>
              <button
                disabled={receiveMut.isPending}
                onClick={() => receiveMut.mutate({
                  id: showReceive.id,
                  body: {
                    lines: showReceive.items?.map(li => ({
                      itemId:      li.id,
                      qtyReceived: Number(receiveQtys[li.id] ?? (li.qtyOrdered - li.qtyReceived)),
                    })),
                  },
                })}
                style={btnPrimary('var(--hf-accent)')}>
                {receiveMut.isPending ? 'Receiving…' : 'Confirm Receipt'}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Create PO modal */}
      {showPO && (
        <div style={MODAL_BG}>
          <div style={modalBox(580)}>
            {modalHeader('New Purchase Order', () => setShowPO(false))}
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12, marginBottom: 16 }}>
              <div style={{ gridColumn: '1/-1' }}>
                <label style={lbl}>Supplier Name *</label>
                <input autoFocus value={poForm.supplierName} onChange={e => setPOForm(p => ({ ...p, supplierName: e.target.value }))} placeholder="Acme Distributors" style={inp} />
              </div>
              <div>
                <label style={lbl}>Expected Date</label>
                <input type="date" value={poForm.expectedDate} onChange={e => setPOForm(p => ({ ...p, expectedDate: e.target.value }))} style={inp} />
              </div>
              <div>
                <label style={lbl}>Notes</label>
                <input value={poForm.notes} onChange={e => setPOForm(p => ({ ...p, notes: e.target.value }))} style={inp} />
              </div>
            </div>

            <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--hf-text-secondary)', marginBottom: 8 }}>Line Items</div>
            {poLines.map((line, idx) => (
              <div key={idx} style={{ display: 'grid', gridTemplateColumns: '2fr 1fr 1fr auto', gap: 8, marginBottom: 8, alignItems: 'end' }}>
                <div>
                  <label style={lbl}>Item</label>
                  <CatalogueCombo
                    items={catalogueItems as any[]}
                    value={line.catalogueItemId}
                    onChange={(id, name) => setPOLines(ls => ls.map((l, i) =>
                      i === idx ? { ...l, catalogueItemId: id, itemName: name } : l,
                    ))}
                    placeholder="Search item…"
                  />
                </div>
                <div>
                  <label style={lbl}>Qty</label>
                  <input type="number" value={line.qtyOrdered} onChange={e => setPOLines(ls => ls.map((l, i) => i === idx ? { ...l, qtyOrdered: e.target.value } : l))} placeholder="10" style={inp} />
                </div>
                <div>
                  <label style={lbl}>Unit Cost (R)</label>
                  <input type="number" value={line.unitCost} onChange={e => setPOLines(ls => ls.map((l, i) => i === idx ? { ...l, unitCost: e.target.value } : l))} placeholder="0.00" style={inp} />
                </div>
                <button onClick={() => setPOLines(ls => ls.filter((_, i) => i !== idx))} style={{ ...btnSecondary, padding: '9px 10px', alignSelf: 'flex-end' }}>
                  <X size={13} />
                </button>
              </div>
            ))}
            <button onClick={() => setPOLines(ls => [...ls, { catalogueItemId: '', itemName: '', qtyOrdered: '', unitCost: '' }])} style={{ ...btnSecondary, fontSize: 12, marginBottom: 16 }}>
              <Plus size={12} /> Add Line
            </button>

            <ErrMsg msg={errMsg} />
            <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end' }}>
              <button onClick={() => setShowPO(false)} style={btnCancel}>Cancel</button>
              <button
                disabled={!poForm.supplierName || createPOMut.isPending}
                onClick={() => createPOMut.mutate({
                  supplierName: poForm.supplierName,
                  expectedDate: poForm.expectedDate || null,
                  notes:        poForm.notes || null,
                  items: poLines
                    .filter(l => l.catalogueItemId && l.qtyOrdered)
                    .map(l => ({
                      catalogueItemId: l.catalogueItemId,
                      itemName:   l.itemName,
                      qtyOrdered: Number(l.qtyOrdered),
                      unitCost:   Number(l.unitCost),
                      vatRate:    15,
                    })),
                })}
                style={btnPrimary()}>
                {createPOMut.isPending ? 'Creating…' : 'Create Purchase Order'}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Refund modal */}
      {showRefund && (
        <div style={MODAL_BG}>
          <div style={modalBox(520)}>
            {modalHeader(`Refund — ${showRefund.transactionNumber}`, () => setShowRefund(null))}
            <div style={{ marginBottom: 12, padding: '9px 12px', background: 'var(--hf-warning-soft)', border: '1px solid var(--hf-warning-border)', borderRadius: 8, fontSize: 12, color: 'var(--hf-warning-text-deep)' }}>
              Enter the quantity to refund per item. Leave blank to use the full original quantity. Refunded stock is returned to inventory automatically, except items you tick as damaged.
            </div>
            <div style={{ display: 'flex', flexDirection: 'column', gap: 8, marginBottom: 14 }}>
              {showRefund.items?.map(li => (
                <div key={li.id} style={{ display: 'flex', alignItems: 'center', gap: 12, padding: '10px 14px', background: 'var(--hf-surface-muted)', borderRadius: 8 }}>
                  <div style={{ flex: 1 }}>
                    <div style={{ fontWeight: 600, fontSize: 13 }}>{li.itemName}</div>
                    <div style={{ fontSize: 11, color: 'var(--hf-text-faint)' }}>Sold qty: {li.qty} · {fmtR(li.lineTotal)}</div>
                  </div>
                  <div>
                    <label style={lbl}>Qty to refund</label>
                    <input
                      type="number" min="0" max={li.qty}
                      value={refundLines[li.id] ?? li.qty}
                      onChange={e => setRefundLines(p => ({ ...p, [li.id]: e.target.value }))}
                      style={{ ...inp, width: 80 }}
                    />
                  </div>
                  <label style={{ fontSize: 11, display: 'flex', alignItems: 'center', gap: 4, whiteSpace: 'nowrap' }}>
                    <input
                      type="checkbox"
                      checked={!!refundDamaged[li.id]}
                      onChange={e => setRefundDamaged(p => ({ ...p, [li.id]: e.target.checked }))}
                    />
                    Damaged
                  </label>
                </div>
              ))}
              {damagedCount(showRefund.items, refundLines, refundDamaged) > 0 && (
                <div style={{ fontSize: 11, color: 'var(--hf-text-faint)' }}>
                  Damaged items are refunded but not put back on the shelf.
                </div>
              )}
            </div>
            <div style={{ marginBottom: 10 }}>
              <label style={lbl}>Reason type</label>
              <select value={refundCode} onChange={e => setRefundCode(e.target.value)} style={inp}>
                <option value="">Choose…</option>
                <option value="FAULTY">Faulty item</option>
                <option value="WRONG_ITEM">Wrong item</option>
                <option value="CHANGED_MIND">Customer changed mind</option>
                <option value="PRICE_ERROR">Price error</option>
                <option value="DUPLICATE_SALE">Duplicate sale</option>
                <option value="OTHER">Other</option>
              </select>
            </div>
            <div style={{ marginBottom: 14 }}>
              <label style={lbl}>Reason *</label>
              <input value={refundReason} onChange={e => setRefundReason(e.target.value)} placeholder="e.g. Customer changed mind / item defective" style={inp} />
              {storeCreditOffered(showRefund, cardsOn) && !(exchangeOn && exchangesOn) && (
                <label style={{ display: 'flex', gap: 6, alignItems: 'center', marginTop: 8, fontSize: 13 }}>
                  <input type="checkbox" checked={asCredit} onChange={e => setAsCredit(e.target.checked)} />
                  Give store credit instead of putting it back on the card
                </label>
              )}
            </div>
            {exchangeOn && exchangesOn && (() => {
              const xForm = { items: showRefund.items, qtyById: refundLines, damagedById: refundDamaged, reason: refundReason,
                reasonCode: refundCode, cart, differenceMethod: xMethod, tendered: xTendered, paymentRef: xRef }
              const hint = exchangeHint(estimateReturned(showRefund.items, refundLines), shown.total)
              return (
                <div style={{ marginBottom: 14, padding: '10px 12px', background: 'var(--hf-surface-muted)', borderRadius: 8, fontSize: 12 }}>
                  <div>Going out: {cart.length} item{cart.length === 1 ? '' : 's'} in the cart, {fmtR(shown.total)}</div>
                  <div>Coming back: about {fmtR(estimateReturned(showRefund.items, refundLines))} (the till works out the exact amount)</div>
                  {hint.kind === 'EVEN' && <div style={{ fontWeight: 600 }}>Even exchange. No money changes hands.</div>}
                  {hint.kind === 'CUSTOMER_PAYS' && (
                    <div style={{ marginTop: 6 }}>
                      <div style={{ fontWeight: 600 }}>Customer pays about {fmtR(hint.difference)}</div>
                      <div style={{ display: 'flex', gap: 8, marginTop: 6 }}>
                        <select value={xMethod} onChange={e => setXMethod(e.target.value as 'CASH' | 'CARD' | 'EFT')} style={{ ...inp, width: 100 }}>
                          <option value="CARD">Card</option><option value="CASH">Cash</option><option value="EFT">EFT</option>
                        </select>
                        {xMethod === 'CASH'
                          ? <input type="number" min="0" placeholder="Cash handed over" value={xTendered} onChange={e => setXTendered(e.target.value)} style={inp} />
                          : <><input placeholder="Reference (optional)" value={xRef} onChange={e => setXRef(e.target.value)} style={inp} />{referenceWarning(xRef) && <div role="alert" style={{ fontSize: 12, color: '#b91c1c' }}>{referenceWarning(xRef)}</div>}</>}
                      </div>
                    </div>
                  )}
                  {exchangeBlock(xForm, hint) && <div style={{ marginTop: 6, color: 'var(--hf-warning-text-deep)' }}>{exchangeBlock(xForm, hint)}</div>}
                </div>
              )
            })()}
            <ErrMsg msg={errMsg} />
            <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end', alignItems: 'center' }}>
              {exchangesOn && (
                <label style={{ fontSize: 12, marginRight: 'auto', display: 'flex', alignItems: 'center', gap: 4 }}>
                  <input type="checkbox" checked={exchangeOn} onChange={e => setExchangeOn(e.target.checked)} />
                  Exchange for the items in the cart
                </label>
              )}
              <button onClick={() => setShowRefund(null)} style={btnCancel}>Cancel</button>
              {exchangeOn && exchangesOn ? (() => {
                const xForm = { items: showRefund.items, qtyById: refundLines, damagedById: refundDamaged, reason: refundReason,
                  reasonCode: refundCode, cart, differenceMethod: xMethod, tendered: xTendered, paymentRef: xRef }
                const hint = exchangeHint(estimateReturned(showRefund.items, refundLines), shown.total)
                return (
                  <button
                    disabled={!!exchangeBlock(xForm, hint) || exchangeMut.isPending}
                    onClick={() => exchangeMut.mutate({ id: showRefund.id, body: exchangeBody(xForm, hint) })}
                    style={btnPrimary('var(--hf-accent)')}>
                    {exchangeMut.isPending ? 'Processing…' : 'Process Exchange'}
                  </button>
                )
              })() : null}
              <button
                style={exchangeOn && exchangesOn ? { display: 'none' } : btnPrimary('var(--hf-warning)')}
                disabled={!refundReason || refundMut.isPending}
                onClick={() => refundMut.mutate({
                  id: showRefund.id,
                  body: {
                    reason: refundReason,
                    reasonCode: refundCode || undefined,
                    items: refundLinesBody(showRefund.items, refundLines, refundDamaged),
                    ...(asCredit && storeCreditOffered(showRefund, cardsOn) ? { refundMethod: 'STORE_CREDIT' } : {}),
                  },
                })}
                >
                {refundMut.isPending ? 'Processing…' : 'Process Refund'}
              </button>
            </div>
          </div>
        </div>
      )}

      {creditFor && <PosStoreCreditIssue refundId={creditFor.id} refundNumber={creditFor.number} onClose={() => setCreditFor(null)} />}

      {/* Receipt modal */}
      {closeResult && <PosCloseResult result={closeResult} onClose={() => setCloseResult(null)} />}

      {showReceipt && (
        <div style={MODAL_BG}>
          <div style={modalBox(420)}>
            {modalHeader(`Receipt — ${showReceipt.transactionNumber}`, () => setShowReceipt(null))}
            {receiptLoading || !receiptData ? (
              <div style={{ padding: '40px 20px', textAlign: 'center' as const, color: 'var(--hf-text-faint)' }}>Loading receipt…</div>
            ) : (
              <div style={{ background: 'var(--hf-surface-muted)', border: '1px solid var(--hf-border)', borderRadius: 10, padding: 16, fontFamily: 'monospace', fontSize: 12, lineHeight: 1.9 }}>
                {/* FIX: was a hardcoded "HandyFlow" — now the tenant's real
                    name, plus address/VAT number when available. */}
                <div style={{ textAlign: 'center', fontWeight: 700, fontSize: 14, marginBottom: 2 }}>{receiptData.tenantName}</div>
                {receiptData.tenantAddress && (
                  <div style={{ textAlign: 'center', color: 'var(--hf-text-muted)', fontSize: 10 }}>{receiptData.tenantAddress}</div>
                )}
                {receiptData.tenantVatNumber && (
                  <div style={{ textAlign: 'center', color: 'var(--hf-text-muted)', fontSize: 10 }}>VAT: {receiptData.tenantVatNumber}</div>
                )}
                <div style={{ textAlign: 'center', color: 'var(--hf-text-muted)', fontSize: 10, marginBottom: 10, marginTop: 2 }}>ECTA-compliant electronic receipt</div>
                <div style={{ borderTop: '1px dashed var(--hf-border-strong)', paddingTop: 8, marginBottom: 8 }}>
                  <div>TXN: {receiptData.transactionNumber}</div>
                  <div>Date: {fmtDate(receiptData.createdAt)}</div>
                  {receiptData.cashierName && <div>Cashier: {receiptData.cashierName}</div>}
                  {receiptData.customerName && <div>Customer: {receiptData.customerName}</div>}
                </div>
                <div style={{ borderTop: '1px dashed var(--hf-border-strong)', paddingTop: 8, marginBottom: 8 }}>
                  {receiptData.items?.map((li: any, i: number) => (
                    <div key={i} style={{ display: 'flex', justifyContent: 'space-between' }}>
                      <span>{li.itemName} ×{li.qty}</span>
                      <span>{fmtR(li.lineTotal)}</span>
                    </div>
                  ))}
                </div>
                {/* NEW: the subtotal/discount/VAT breakdown was completely
                    absent before — only a flat TOTAL was ever shown. */}
                <div style={{ borderTop: '1px dashed var(--hf-border-strong)', paddingTop: 8 }}>
                  <div style={{ display: 'flex', justifyContent: 'space-between', color: 'var(--hf-text-muted)' }}>
                    <span>Subtotal</span><span>{fmtR(receiptData.subtotal)}</span>
                  </div>
                  {(receiptData.discountAmount ?? 0) > 0 && (
                    <div style={{ display: 'flex', justifyContent: 'space-between', color: 'var(--hf-text-muted)' }}>
                      <span>Discount</span><span>-{fmtR(receiptData.discountAmount)}</span>
                    </div>
                  )}
                  <div style={{ display: 'flex', justifyContent: 'space-between', color: 'var(--hf-text-muted)' }}>
                    <span>VAT</span><span>{fmtR(receiptData.vatAmount)}</span>
                  </div>
                  <div style={{ display: 'flex', justifyContent: 'space-between', color: 'var(--hf-text-muted)' }}>
                    <span>Payment</span><span>{receiptData.paymentMethod}</span>
                  </div>
                  <PosPaymentsList rows={receiptPayments} />
                  {(receiptData.changeGiven ?? 0) > 0 && (
                    <div style={{ display: 'flex', justifyContent: 'space-between', color: 'var(--hf-text-muted)' }}>
                      <span>Change</span><span>{fmtR(receiptData.changeGiven)}</span>
                    </div>
                  )}
                  <div style={{ display: 'flex', justifyContent: 'space-between', fontWeight: 700, fontSize: 14, marginTop: 4 }}>
                    <span>TOTAL</span><span>{fmtR(receiptData.totalAmount)}</span>
                  </div>
                </div>
              </div>
            )}
            {receiptData && showReceipt && (
              <PosDocumentButtons transactionId={showReceipt.id} total={Number(receiptData.totalAmount ?? 0)} vatRegistered={!!receiptData.tenantVatNumber} />
            )}
            <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end', marginTop: 14 }}>
              <button onClick={() => setShowReceipt(null)} style={btnCancel}>Close</button>
              <button onClick={() => printSlip(receiptData)} style={btnPrimary()} disabled={!receiptData}>
                <Printer size={13} /> Print
              </button>
            </div>
          </div>
        </div>
      )}

      {/* POS settings modal */}
      {(needTill || changingTill) && (
        <PosTillPicker tills={tills} onChoose={chooseTill} onCancel={changingTill && tillKnown ? () => setChangingTill(false) : undefined} />
      )}

      {showSettings && (
        <div style={MODAL_BG}>
          <div style={modalBox(520)}>
            {modalHeader('POS Settings', () => setShowSettings(false))}
            <p style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginBottom: 16 }}>
              A till closing over or under these amounts notifies admins.
              Small variances are ignored as counting rounding.
            </p>

            {settingsLoading || !settingsForm ? (
              <div style={{ textAlign: 'center', padding: 30, color: 'var(--hf-text-faint)' }}>
                Loading…
              </div>
            ) : (
              <>
                <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--hf-text-secondary)', marginBottom: 8 }}>
                  No alert if variance is within
                </div>
                <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12, marginBottom: 16 }}>
                  <div>
                    <label style={lbl}>Flat amount (R)</label>
                    <input
                      type="number" step="0.01" min="0"
                      value={settingsForm.cashVarianceToleranceAmount}
                      onChange={e => setSettingsForm(f => f && {
                        ...f, cashVarianceToleranceAmount: Number(e.target.value),
                      })}
                      style={inp}
                    />
                  </div>
                  <div>
                    <label style={lbl}>Or % of expected cash</label>
                    <input
                      type="number" step="0.001" min="0" max="1"
                      value={settingsForm.cashVarianceTolerancePct}
                      onChange={e => setSettingsForm(f => f && {
                        ...f, cashVarianceTolerancePct: Number(e.target.value),
                      })}
                      style={inp}
                    />
                  </div>
                </div>

                <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--hf-text-secondary)', marginBottom: 8 }}>
                  Escalate to urgent beyond
                </div>
                <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12, marginBottom: 8 }}>
                  <div>
                    <label style={lbl}>Flat amount (R)</label>
                    <input
                      type="number" step="0.01" min="0"
                      value={settingsForm.cashVarianceCriticalAmount}
                      onChange={e => setSettingsForm(f => f && {
                        ...f, cashVarianceCriticalAmount: Number(e.target.value),
                      })}
                      style={inp}
                    />
                  </div>
                  <div>
                    <label style={lbl}>Or % of expected cash</label>
                    <input
                      type="number" step="0.001" min="0" max="1"
                      value={settingsForm.cashVarianceCriticalPct}
                      onChange={e => setSettingsForm(f => f && {
                        ...f, cashVarianceCriticalPct: Number(e.target.value),
                      })}
                      style={inp}
                    />
                  </div>
                </div>
                <div style={{ fontSize: 10, color: 'var(--hf-text-faint)', marginBottom: 10 }}>
                  Whichever is greater applies — e.g. R20 and 1% means a small
                  till uses the flat R20 floor, a bigger till uses 1% instead.
                </div>
                <PosSettingsMore
                  form={settingsForm}
                  setForm={setSettingsForm}
                  onChanged={() => {
                    qc.invalidateQueries({ queryKey: ['pos-settings'] })
                    qc.invalidateQueries({ queryKey: ['pos-multi-till'] })
                    qc.invalidateQueries({ queryKey: ['pos-tills'] })
                    qc.invalidateQueries({ queryKey: ['pos-stock'] })
                    qc.invalidateQueries({ queryKey: ['pos-summary'] })
                    qc.invalidateQueries({ queryKey: ['pos-session'] })
                  }}
                />
              </>
            )}

            <ErrMsg msg={errMsg} />
            <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end', alignItems: 'center', marginTop: 12 }}>
              {settingsSaved && (
                <span style={{ fontSize: 12, color: 'var(--hf-success-text-strong)', marginRight: 'auto' }}>Saved ✓</span>
              )}
              <button onClick={() => setShowSettings(false)} style={btnCancel}>Close</button>
              <button
                disabled={!settingsForm || settingsMut.isPending}
                onClick={() => settingsForm && settingsMut.mutate(settingsForm)}
                style={btnPrimary()}>
                {settingsMut.isPending ? 'Saving…' : 'Save Settings'}
              </button>
            </div>
          </div>
        </div>
      )}
    </SectionedModulePage>
  )
}
