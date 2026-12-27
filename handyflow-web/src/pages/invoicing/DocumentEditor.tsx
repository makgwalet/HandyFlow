// src/pages/invoicing/DocumentEditor.tsx
//
// One editor for writing a quote or an invoice, new or a draft being changed. The header and every line are saved together
// in one request, and the VAT on each line follows the company's VAT setting (see document.logic.ts).
import { readBranches, usable, type Branch } from './branches.logic'
import { moneyIn, randOf, rateOfText, readCurrencies, readView, suggestedRate, type CurrencyList } from './currency.logic'
import { useState, useRef, useEffect } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import {
  ArrowLeft, Search, Plus, Trash2, ChevronDown, FileText,
  AlertCircle, Users, UserPlus,
} from 'lucide-react'
import { apiClient } from '../../api/client'
import { apiMessage } from './queries'
import { moreText, pickerPath, withSelected } from './customerPicker.logic'
import { priceFor, readAssignment, readPrices } from './customerPrices.logic'
import {
  DEFAULT_TREATMENT, blankLine, documentTotals, emptyForm, formErrors, formFromDocument, lineTotalOf, newLineKey, toPayload, vatForCatalogue,
  type DocumentForm, type DocumentKind, type EditorLine, type LineVat, type SavedDocument, type VatTreatment,
} from './document.logic'

interface Customer { id: string; name: string; email: string; taxNumber: string }
interface CatalogueItem { id: string; name: string; unit: string; defaultPrice: number; vatRate: number; categoryName: string | null }

const inp: React.CSSProperties = {
  width: '100%', padding: '10px 14px', border: '1.5px solid var(--hf-border)',
  borderRadius: 10, fontSize: 14, color: 'var(--hf-text)', outline: 'none',
  boxSizing: 'border-box', background: 'var(--hf-surface)',
}
const inpErr: React.CSSProperties = { ...inp, borderColor: 'var(--hf-danger)', background: 'var(--hf-danger-soft)' }

function Field({ label, required, error, hint, children }: {
  label: string; required?: boolean; error?: string; hint?: string; children: React.ReactNode
}) {
  return (
    <div style={{ marginBottom: 18 }}>
      <label style={{ display: 'block', fontSize: 12, fontWeight: 700, color: 'var(--hf-text-secondary)', marginBottom: 6, textTransform: 'uppercase', letterSpacing: '0.05em' }}>
        {label}{required && <span style={{ color: 'var(--hf-danger-text)', marginLeft: 2 }}>*</span>}
      </label>
      {children}
      {hint  && <p style={{ fontSize: 11, color: 'var(--hf-text-faint)', margin: '4px 0 0' }}>{hint}</p>}
      {error && (
        <div style={{ display: 'flex', alignItems: 'center', gap: 4, fontSize: 12, color: 'var(--hf-danger-text)', marginTop: 4 }}>
          <AlertCircle size={12} style={{ color: 'var(--hf-danger-text)' }} />{error}
        </div>
      )}
    </div>
  )
}

const money = (n: number) => `R ${n.toLocaleString('en-ZA', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`

/** The company's VAT treatment today; the standard 15% until it loads (the server applies the real setting either way). */
function useVatTreatment(): VatTreatment {
  const { data } = useQuery<VatTreatment>({
    queryKey: ['document-vat-treatment'],
    staleTime: 60_000,
    queryFn: async () => {
      const res = await apiClient.get('/api/v1/invoicing/vat-settings')
      const o = res.data?.data ?? res.data
      return { registered: o?.vatRegistered !== false, ratePercent: Number(o?.ratePercent ?? DEFAULT_TREATMENT.ratePercent) }
    },
  })
  return data ?? DEFAULT_TREATMENT
}

function Editor({ kind, editId, initial }: { kind: DocumentKind; editId?: string; initial: DocumentForm }) {
  const navigate = useNavigate()
  const qc = useQueryClient()
  const noun = kind === 'quote' ? 'Quote' : 'Invoice'
  const base = kind === 'quote' ? '/api/v1/invoicing/quotes' : '/api/v1/invoicing/invoices'
  const listPath = kind === 'quote' ? '/quotes' : '/invoices'
  const editing = !!editId
  const vat = useVatTreatment()
  const { data: branchList } = useQuery<Branch[]>({
    queryKey: ['branches'], enabled: !editId, staleTime: 60_000, retry: false,
    queryFn: async () => { const r = await apiClient.get('/api/v1/invoicing/branches'); return readBranches(r?.data?.data ?? r?.data) },
  })
  const branchChoices = usable(branchList ?? [])
  const { data: currencyList } = useQuery<CurrencyList>({
    queryKey: ['currencies'], staleTime: 60_000, retry: false,
    queryFn: async () => { const r = await apiClient.get('/api/v1/invoicing/currencies'); return readCurrencies(r?.data?.data ?? r?.data) },
  })

  const [form, setForm] = useState<DocumentForm>(initial)
  const patch = (p: Partial<DocumentForm>) => setForm(f => ({ ...f, ...p }))
  const { clientType, customerId, walkinName, walkinEmail, walkinPhone, walkinAddress, title, notes, customerReference } = form
  const lineItems = form.lines
  const setClientType = (v: 'existing' | 'walkin') => patch({ clientType: v })
  const setCustomerId = (v: string) => patch({ customerId: v })
  const setWalkinName = (v: string) => patch({ walkinName: v })
  const setWalkinEmail = (v: string) => patch({ walkinEmail: v })
  const setWalkinPhone = (v: string) => patch({ walkinPhone: v })
  const setTitle = (v: string) => patch({ title: v })
  const notesTouched = useRef(false), notesGiven = useRef('')
  const setNotes = (v: string) => { notesTouched.current = true; patch({ notes: v }) }

  // A NEW document starts with the default notes of its branch, or the company's (Settings). The person can change or clear them; once they have touched the
  // notes, or the document is an existing one, the default is never put back.
  const { data: defaults } = useQuery<{ invoiceNotes: string | null; quoteNotes: string | null } | null>({
    queryKey: ['document-defaults', form.branchId ?? ''], enabled: !editing, staleTime: 30_000, retry: false,
    queryFn: async () => { const r = await apiClient.get(`/api/v1/invoicing/settings/documents${form.branchId ? `?branchId=${form.branchId}` : ''}`); const b = r?.data?.data ?? r?.data; return b && typeof b === 'object' && !Array.isArray(b) ? b : null },
  })
  useEffect(() => {
    if (editing || !defaults || notesTouched.current) return
    const d = (kind === 'quote' ? defaults.quoteNotes : defaults.invoiceNotes) ?? '', before = notesGiven.current
    notesGiven.current = d
    // Another branch was chosen: its notes take the place of the ones that were filled in, never of anything else.
    setForm(f => (f.notes.trim() === '' || f.notes === before) && f.notes !== d ? { ...f, notes: d } : f)
  }, [defaults, editing, kind])

  const [itemSearch, setItemSearch]   = useState('')
  const [showCatalog, setShowCatalog] = useState(false)
  const [createError, setCreateError] = useState('')
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})

  const catalogRef = useRef<HTMLDivElement>(null)

  // Close catalogue on outside click
  useEffect(() => {
    const handler = (e: MouseEvent) => {
      if (catalogRef.current && !catalogRef.current.contains(e.target as Node)) setShowCatalog(false)
    }
    document.addEventListener('mousedown', handler)
    return () => document.removeEventListener('mousedown', handler)
  }, [])

  // A short, searchable list from the server rather than the first 500 customers: nobody past 500 is dropped.
  const [customerSearch, setCustomerSearch] = useState('')
  const [debouncedSearch, setDebouncedSearch] = useState('')
  useEffect(() => {
    const t = setTimeout(() => setDebouncedSearch(customerSearch), 250)
    return () => clearTimeout(t)
  }, [customerSearch])

  const { data: found = { rows: [] as Customer[], total: 0 } } = useQuery<{ rows: Customer[]; total: number }>({
    queryKey: ['customers-picker', debouncedSearch],
    placeholderData: prev => prev,
    queryFn: async () => {
      const res = await apiClient.get(pickerPath(debouncedSearch))
      const page = res.data?.data ?? res.data
      const rows: Customer[] = page?.content ?? (Array.isArray(page) ? page : [])
      return { rows, total: page?.totalElements ?? rows.length }
    },
  })
  // The customer already on the document is shown even when the current search does not return them.
  const listed = found.rows.some(c => c.id === customerId)
  const { data: chosen } = useQuery<Customer | null>({
    queryKey: ['customer', customerId],
    enabled: !!customerId && !listed,
    queryFn: async () => {
      const res = await apiClient.get(`/api/v1/crm/customers/${customerId}`)
      const c = res.data?.data ?? res.data
      return c?.id ? (c as Customer) : null
    },
  })
  const customers = withSelected(found.rows, chosen)
  const customersCut = moreText(found.rows.length, found.total)

  // A customer on a price list is shown, and charged, that list's prices; everyone else, and any failure, gets the normal ones.
  const priceCustomer = clientType === 'existing' && customerId ? customerId : ''
  const { data: assigned } = useQuery({
    queryKey: ['customer-price-list', priceCustomer], enabled: !!priceCustomer,
    queryFn: async () => { const b = (await apiClient.get(`/api/v1/invoicing/customers/${priceCustomer}/price-list`)).data; return readAssignment(b?.data ?? b) },
  })
  const { data: catalogueItems = [] } = useQuery<CatalogueItem[]>({
    queryKey: ['catalogue-search', itemSearch],
    queryFn: async () => {
      const res = await apiClient.get('/api/v1/catalogue/items', { params: { query: itemSearch } })
      return (res.data?.data ?? res.data) as CatalogueItem[]
    },
  })

  const itemIds = catalogueItems.map(i => i.id)
  const { data: customerPrices = {} } = useQuery({
    queryKey: ['customer-item-prices', priceCustomer, itemIds.join(',')], enabled: !!assigned && itemIds.length > 0,
    queryFn: async () => { const b = (await apiClient.post(`/api/v1/invoicing/customers/${priceCustomer}/item-prices`, { itemIds })).data; return readPrices(b?.data ?? b) },
  })

  const save = useMutation({
    mutationFn: async () => {
      const body = toPayload(form, vat, kind)
      const res = editing ? await apiClient.put(`${base}/${editId}`, body) : await apiClient.post(base, body)
      return (res.data?.data ?? res.data)?.id as string
    },
    onSuccess: (id) => {
      qc.invalidateQueries({ queryKey: [kind === 'quote' ? 'quotes' : 'invoices'] })
      navigate(`${listPath}/${id ?? editId}`)
    },
    onError: (e: unknown) => {
      setCreateError(apiMessage(e, `Failed to ${editing ? 'save' : 'create'} the ${noun.toLowerCase()}. Please try again.`))
      window.scrollTo({ top: 0, behavior: 'smooth' })
    },
  })

  const handleSubmit = () => {
    setCreateError('')
    const errs = formErrors(kind, form)
    setFieldErrors(errs)
    if (Object.keys(errs).length > 0) return
    save.mutate()
  }

  const clearLinesError = () => setFieldErrors(e => { const n = { ...e }; delete n.lines; return n })

  // Catalogue prices are in rand; on a foreign document the line starts at the rand price divided by the rate.
  const priceText = (rand: number) => (fxRate ? (Math.round((rand / fxRate) * 100) / 100).toFixed(2) : String(rand))

  const addFromCatalogue = (item: CatalogueItem) => {
    setForm(f => ({ ...f, lines: [...f.lines, {
      key: newLineKey(), catalogueItemId: item.id, description: item.name, unit: item.unit,
      quantity: '1', unitPrice: priceText(priceFor(item, assigned ? customerPrices : {})), vat: vatForCatalogue(item.vatRate),
    }] }))
    setShowCatalog(false); setItemSearch('')
    clearLinesError()
  }

  const addBlankLine = () => { setForm(f => ({ ...f, lines: [...f.lines, blankLine()] })); clearLinesError() }

  const updateLine = (key: string, field: 'description' | 'unit' | 'quantity' | 'unitPrice' | 'discount' | 'vat', value: string) =>
    setForm(f => ({ ...f, lines: f.lines.map(l => l.key === key ? { ...l, [field]: value } as EditorLine : l) }))

  const removeLine = (key: string) => setForm(f => ({ ...f, lines: f.lines.filter(l => l.key !== key) }))

  const totals = documentTotals(lineItems, vat)
  const subtotal = totals.subtotal, vatTotal = totals.vat, total = totals.total
  const fxCode = form.currency || ''
  const fxRate = fxCode ? rateOfText(form.exchangeRate) : null
  const show = (n: number) => (fxCode ? moneyIn(fxCode, n) : money(n))
  const saving = save.isPending

  return (
    <div style={{ fontFamily: "'Inter', system-ui, sans-serif", maxWidth: 960, margin: '0 auto' }}>

      {/* Header */}
      <div style={{ display: 'flex', alignItems: 'center', gap: 12, marginBottom: 28 }}>
        <button onClick={() => navigate(editing ? `${listPath}/${editId}` : listPath)}
          style={{ display: 'flex', alignItems: 'center', gap: 6, background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 9, padding: '7px 12px', fontSize: 13, fontWeight: 600, color: 'var(--hf-text-secondary)', cursor: 'pointer' }}>
          <ArrowLeft size={15} /> Back
        </button>
        <div>
          <h1 style={{ fontSize: 22, fontWeight: 800, color: 'var(--hf-text)', margin: 0 }}>{editing ? `Edit ${noun.toLowerCase()}` : `New ${noun.toLowerCase()}`}</h1>
          <p style={{ fontSize: 12, color: 'var(--hf-text-faint)', margin: 0 }}>{kind === 'quote' ? 'Quotes expire 30 days after sending' : 'Saved as a draft. Issue it when it is ready to send'}</p>
        </div>
      </div>

      {/* Global error banner */}
      {createError && (
        <div style={{ marginBottom: 20, padding: '12px 16px', background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)', borderRadius: 10, fontSize: 13, color: 'var(--hf-danger-text)', display: 'flex', alignItems: 'center', gap: 10 }}>
          <AlertCircle size={16} style={{ color: 'var(--hf-danger-text)', flexShrink: 0 }} />
          <div role="alert"><strong>Could not {editing ? 'save' : 'create'} {noun.toLowerCase()}:</strong> {createError}</div>
        </div>
      )}

      <div style={{ display: 'grid', gridTemplateColumns: '1fr 320px', gap: 20, alignItems: 'start' }}>

        {/* Left */}
        <div>

          {/* Quote details card */}
          <div style={{ background: 'var(--hf-surface)', border: '1px solid var(--hf-primary-border)', borderRadius: 16, padding: 24, marginBottom: 16, boxShadow: '0 1px 4px rgba(0,0,0,0.04)' }}>
            <p style={{ fontSize: 12, fontWeight: 700, color: 'var(--hf-text)', margin: '0 0 18px', textTransform: 'uppercase', letterSpacing: '0.05em' }}>{noun} details</p>

            {/* Client type toggle */}
            <div style={{ marginBottom: 20 }}>
              <label style={{ display: 'block', fontSize: 12, fontWeight: 700, color: 'var(--hf-text-secondary)', marginBottom: 8, textTransform: 'uppercase', letterSpacing: '0.05em' }}>Client type</label>
              <div style={{ display: 'flex', gap: 8 }}>
                <button
                  onClick={() => { setClientType('existing'); setWalkinName(''); setWalkinEmail(''); setWalkinPhone(''); patch({ walkinAddress: '' }) }}
                  style={{ flex: 1, display: 'flex', alignItems: 'center', justifyContent: 'center', gap: 7, padding: '10px', borderRadius: 10, border: clientType === 'existing' ? '2px solid var(--hf-primary)' : '1.5px solid var(--hf-border)', background: clientType === 'existing' ? 'var(--hf-info-soft)' : 'var(--hf-surface)', color: clientType === 'existing' ? 'var(--hf-primary-text)' : 'var(--hf-text-muted)', fontWeight: 600, fontSize: 13, cursor: 'pointer' }}>
                  <Users size={15} /> Saved customer
                </button>
                <button
                  onClick={() => { setClientType('walkin'); setCustomerId('') }}
                  style={{ flex: 1, display: 'flex', alignItems: 'center', justifyContent: 'center', gap: 7, padding: '10px', borderRadius: 10, border: clientType === 'walkin' ? '2px solid var(--hf-primary)' : '1.5px solid var(--hf-border)', background: clientType === 'walkin' ? 'var(--hf-info-soft)' : 'var(--hf-surface)', color: clientType === 'walkin' ? 'var(--hf-primary-text)' : 'var(--hf-text-muted)', fontWeight: 600, fontSize: 13, cursor: 'pointer' }}>
                  <UserPlus size={15} /> Walk-in client
                </button>
              </div>
            </div>

            {/* Saved customer */}
            {clientType === 'existing' && (
              <Field label="Customer" required error={fieldErrors.customerId}>
                <input style={{ ...inp, marginBottom: 6 }} type="search" aria-label="Search customers" placeholder="Search customers by name, email or phone"
                  value={customerSearch} onChange={e => setCustomerSearch(e.target.value)} />
                <div style={{ position: 'relative' }}>
                  <select style={fieldErrors.customerId ? { ...inpErr, paddingRight: 36, appearance: 'none' } : { ...inp, paddingRight: 36, appearance: 'none' }}
                    value={customerId} onChange={e => { setCustomerId(e.target.value); setFieldErrors(f => { const n = { ...f }; delete n.customerId; return n }) }}>
                    <option value="">Select a customer...</option>
                    {customers.map((c: Customer) => <option key={c.id} value={c.id}>{c.name}</option>)}
                  </select>
                  <ChevronDown size={15} style={{ color: 'var(--hf-text-faint)', position: 'absolute', right: 12, top: '50%', transform: 'translateY(-50%)', pointerEvents: 'none' }} />
                </div>
                {customersCut && <p role="note" style={{ fontSize: 11, color: 'var(--hf-text-muted)', margin: '4px 0 0' }}>{customersCut}</p>}
              </Field>
            )}

            {/* Walk-in client */}
            {clientType === 'walkin' && (
              <div style={{ background: 'var(--hf-surface-muted)', borderRadius: 10, padding: 16, marginBottom: 18, border: '1px solid var(--hf-border)' }}>
                <div style={{ fontSize: 12, fontWeight: 700, color: 'var(--hf-text-faint)', letterSpacing: '0.05em', marginBottom: 12 }}>WALK-IN CLIENT DETAILS</div>
                <Field label="Name" required error={fieldErrors.walkinName}>
                  <input style={fieldErrors.walkinName ? inpErr : inp} value={walkinName}
                    onChange={e => { setWalkinName(e.target.value); setFieldErrors(f => { const n = { ...f }; delete n.walkinName; return n }) }}
                    placeholder="e.g. John Smith" autoFocus />
                </Field>
                <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
                  <Field label="Email (optional)" error={fieldErrors.walkinEmail}>
                    <input style={fieldErrors.walkinEmail ? inpErr : inp}
                        value={walkinEmail} onChange={e => {
                        setWalkinEmail(e.target.value)
                        setFieldErrors(f => { const n = { ...f }; delete n.walkinEmail; return n })
                        }}
                        placeholder="john@example.com" type="email" />
                    </Field>
                    <Field label="Phone (optional)" error={fieldErrors.walkinPhone}>
                    <input style={fieldErrors.walkinPhone ? inpErr : inp}
                        value={walkinPhone} onChange={e => {
                        setWalkinPhone(e.target.value)
                        setFieldErrors(f => { const n = { ...f }; delete n.walkinPhone; return n })
                        }}
                        placeholder="+27 82 000 0000" />
                    </Field>
                </div>
                {kind === 'invoice' && (
                  <Field label="Address (optional)" hint="One line per row. A tax invoice above R 5,000 must show the customer's address." error={fieldErrors.walkinAddress}>
                    <textarea style={{ ...(fieldErrors.walkinAddress ? inpErr : inp), resize: 'vertical', fontFamily: 'inherit' }} rows={3} maxLength={500} value={walkinAddress}
                      onChange={e => { patch({ walkinAddress: e.target.value }); setFieldErrors(f => { const n = { ...f }; delete n.walkinAddress; return n }) }}
                      placeholder={'12 Main Road\nSandton\n2196'} />
                  </Field>
                )}
                <p style={{ fontSize: 12, color: 'var(--hf-text-faint)', margin: 0 }}>
                  Walk-in documents are not linked to a CRM record. You can save the client later if needed.
                </p>
              </div>
            )}

            <Field label={`${noun} title`} required error={fieldErrors.title}>
              <input style={fieldErrors.title ? inpErr : inp} value={title}
                onChange={e => { setTitle(e.target.value); setFieldErrors(f => { const n = { ...f }; delete n.title; return n }) }}
                placeholder={kind === 'quote' ? 'e.g. Dozer hire for Johannesburg site' : 'e.g. Gate repair at the Pretoria depot'} />
            </Field>

            {!editing && branchChoices.length > 0 && (
              <Field label="Branch" hint="The document is numbered in the branch's own series. Leave on Main series if you do not use branches for this one.">
                <select style={inp} value={form.branchId ?? ''} aria-label="Branch" onChange={e => patch({ branchId: e.target.value })}>
                  <option value="">Main series</option>
                  {branchChoices.map(b => <option key={b.id} value={b.id}>{b.code} · {b.name}</option>)}
                </select>
              </Field>
            )}

            {(currencyList?.supported.length ?? 0) > 0 && (
              <Field label="Currency" hint={fxCode ? `Unit prices on this ${noun.toLowerCase()} are in ${fxCode}. Payments, the ledger and reports stay in rand at the rate below.` : 'Leave on Rand (ZAR) unless you are pricing in a foreign currency.'} error={fieldErrors.currency}>
                <div style={{ display: 'flex', gap: 8 }}>
                  <select style={inp} value={fxCode} aria-label="Currency"
                    onChange={e => { const c = e.target.value; patch({ currency: c || undefined, exchangeRate: c ? (suggestedRate(currencyList, c) || form.exchangeRate || '') : undefined }); setFieldErrors(f => { const n = { ...f }; delete n.currency; return n }) }}>
                    <option value="">Rand (ZAR)</option>
                    {currencyList!.supported.map(c => <option key={c} value={c}>{c}</option>)}
                  </select>
                  {fxCode && (
                    <input style={fieldErrors.currency ? inpErr : inp} value={form.exchangeRate ?? ''} inputMode="decimal" aria-label="Exchange rate"
                      placeholder={`Rand per 1 ${fxCode}`} onChange={e => patch({ exchangeRate: e.target.value })} />
                  )}
                </div>
              </Field>
            )}

            {kind === 'invoice' && (
              <Field label="Customer reference (optional)" hint="Their purchase order number, printed on the invoice as Your reference." error={fieldErrors.customerReference}>
                <input style={fieldErrors.customerReference ? inpErr : inp} value={customerReference} maxLength={100}
                  onChange={e => patch({ customerReference: e.target.value })} placeholder="PO 4500123" />
              </Field>
            )}

            <Field label="Notes (optional)" hint="Payment terms, delivery conditions, etc.">
              <textarea style={{ ...inp, minHeight: 80, resize: 'vertical' as const }}
                value={notes} onChange={e => setNotes(e.target.value)}
                placeholder="Additional notes or terms..." />
            </Field>
          </div>

          {/* Line Items card */}
          <div style={{ background: 'var(--hf-surface)', border: '1px solid var(--hf-primary-border)', borderRadius: 16, overflow: 'hidden', boxShadow: '0 1px 4px rgba(0,0,0,0.04)' }}>
            <div style={{ padding: '16px 24px', borderBottom: '1px solid var(--hf-border-subtle)', display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
              <div>
                <p style={{ fontSize: 12, fontWeight: 700, color: 'var(--hf-text)', margin: 0, textTransform: 'uppercase', letterSpacing: '0.05em' }}>Line items</p>
                {fieldErrors.lines && (
                  <div style={{ display: 'flex', alignItems: 'center', gap: 4, fontSize: 12, color: 'var(--hf-danger-text)', marginTop: 3 }}>
                    <AlertCircle size={12} style={{ color: 'var(--hf-danger-text)' }} />{fieldErrors.lines}
                  </div>
                )}
              </div>
              <div style={{ display: 'flex', gap: 8 }} ref={catalogRef}>
                {/* Catalogue search — fixed width so it doesn't get cropped */}
                <div style={{ position: 'relative' }}>
                  <button onClick={() => setShowCatalog(s => !s)}
                    style={{ display: 'flex', alignItems: 'center', gap: 6, padding: '7px 12px', background: 'var(--hf-info-soft)', border: '1px solid var(--hf-info-border)', borderRadius: 8, fontSize: 12, fontWeight: 600, color: 'var(--hf-info-text)', cursor: 'pointer', whiteSpace: 'nowrap' }}>
                    <Search size={13} /> Search catalogue
                  </button>

                  {showCatalog && (
                    <div style={{
                      position: 'fixed',    // fixed so it never gets clipped by overflow:hidden parents
                      zIndex: 9999,
                      width: 380,
                      background: 'var(--hf-surface)',
                      border: '1.5px solid var(--hf-border)',
                      borderRadius: 14,
                      boxShadow: '0 12px 40px rgba(0,0,0,0.15)',
                      overflow: 'hidden',
                      // Position below the button — we use JS for exact placement
                    }} ref={el => {
                      if (el && catalogRef.current) {
                        const btn = catalogRef.current.querySelector('button') as HTMLElement
                        if (btn) {
                          const r = btn.getBoundingClientRect()
                          el.style.top  = `${r.bottom + 6}px`
                          el.style.left = `${Math.max(8, r.right - 380)}px`
                        }
                      }
                    }}>
                      <div style={{ padding: '10px 12px', borderBottom: '1px solid var(--hf-border-subtle)' }}>
                        <div style={{ display: 'flex', alignItems: 'center', gap: 8, background: 'var(--hf-surface-muted)', borderRadius: 8, padding: '8px 10px' }}>
                          <Search size={13} style={{ color: 'var(--hf-text-faint)' }} />
                          <input value={itemSearch} onChange={e => setItemSearch(e.target.value)}
                            placeholder="Type to search..." autoFocus
                            style={{ border: 'none', background: 'none', outline: 'none', fontSize: 13, width: '100%', color: 'var(--hf-text)' }} />
                        </div>
                      </div>
                      <div style={{ maxHeight: 280, overflowY: 'auto' }}>
                        {catalogueItems.length === 0 ? (
                          <p style={{ padding: '20px 14px', fontSize: 13, color: 'var(--hf-text-faint)', textAlign: 'center', margin: 0 }}>
                            {itemSearch ? 'No items match' : 'Start typing to search...'}
                          </p>
                        ) : catalogueItems.map(item => (
                          <div key={item.id} onClick={() => addFromCatalogue(item)}
                            style={{ padding: '11px 14px', cursor: 'pointer', borderBottom: '1px solid var(--hf-border-subtle)', display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}
                            onMouseEnter={e => (e.currentTarget.style.background = 'var(--hf-surface-muted)')}
                            onMouseLeave={e => (e.currentTarget.style.background = 'var(--hf-surface)')}>
                            <div>
                              <p style={{ fontSize: 13, fontWeight: 600, color: 'var(--hf-text)', margin: 0 }}>{item.name}</p>
                              <p style={{ fontSize: 11, color: 'var(--hf-text-faint)', margin: '2px 0 0' }}>
                                {item.categoryName ?? 'Uncategorised'} · {item.unit}
                              </p>
                            </div>
                            <p style={{ fontSize: 13, fontWeight: 700, color: 'var(--hf-primary-text)', margin: 0, flexShrink: 0, marginLeft: 12 }}>
                              R {priceFor(item, assigned ? customerPrices : {}).toLocaleString('en-ZA', { minimumFractionDigits: 2 })}
                              {assigned && customerPrices[item.id]?.onList && <span style={{ display: 'block', fontSize: 10, fontWeight: 600, color: 'var(--hf-text-faint)' }}>{assigned.name} price</span>}
                            </p>
                          </div>
                        ))}
                      </div>
                    </div>
                  )}
                </div>

                <button onClick={addBlankLine}
                  style={{ display: 'flex', alignItems: 'center', gap: 6, padding: '7px 12px', background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 8, fontSize: 12, fontWeight: 600, color: 'var(--hf-text-secondary)', cursor: 'pointer', whiteSpace: 'nowrap' }}>
                  <Plus size={13} /> Add blank
                </button>
              </div>
            </div>

            {lineItems.length === 0 ? (
              <div style={{ padding: '48px 24px', textAlign: 'center' }}>
                <FileText size={32} style={{ color: 'var(--hf-text-disabled)', marginBottom: 10 }} />
                <p style={{ fontSize: 14, color: 'var(--hf-text-faint)', margin: 0 }}>Search your catalogue or add a blank line to get started</p>
              </div>
            ) : (
              <div>
                <div style={{ display: 'grid', gridTemplateColumns: '3fr 80px 100px 70px 70px 110px 100px 32px', gap: 8, padding: '10px 20px', background: 'var(--hf-surface-muted)', borderBottom: '1px solid var(--hf-border-subtle)' }}>
                  {['Description', 'Unit', fxCode ? `Unit price (${fxCode})` : 'Unit price', 'Qty', 'Disc %', 'VAT', 'Total', ''].map(h => (
                    <p key={h} style={{ fontSize: 11, fontWeight: 700, color: 'var(--hf-text-faint)', margin: 0, textTransform: 'uppercase', letterSpacing: '0.04em' }}>{h}</p>
                  ))}
                </div>
                {lineItems.map((li, i) => (
                  <div key={li.key}
                    style={{ display: 'grid', gridTemplateColumns: '3fr 80px 100px 70px 70px 110px 100px 32px', gap: 8, padding: '10px 20px', borderTop: i === 0 ? 'none' : '1px solid var(--hf-border-subtle)', alignItems: 'center' }}>
                    <input value={li.description} onChange={e => updateLine(li.key, 'description', e.target.value)}
                      placeholder="Item description" aria-label={`Line ${i + 1} description`}
                      style={{ ...inp, fontSize: 13, padding: '7px 10px', borderColor: !li.description.trim() && !!fieldErrors.lines ? 'var(--hf-danger)' : 'var(--hf-border)' }} />
                    <input value={li.unit} onChange={e => updateLine(li.key, 'unit', e.target.value)} aria-label={`Line ${i + 1} unit`}
                      style={{ ...inp, fontSize: 13, padding: '7px 10px' }} />
                    <input inputMode="decimal" value={li.unitPrice} aria-label={`Line ${i + 1} unit price`}
                      onChange={e => updateLine(li.key, 'unitPrice', e.target.value)}
                      style={{ ...inp, fontSize: 13, padding: '7px 10px' }} />
                    <input inputMode="decimal" value={li.quantity} aria-label={`Line ${i + 1} quantity`}
                      onChange={e => updateLine(li.key, 'quantity', e.target.value)}
                      style={{ ...inp, fontSize: 13, padding: '7px 10px' }} />
                    <input inputMode="decimal" value={li.discount ?? ''} placeholder="0" aria-label={`Line ${i + 1} discount percent`}
                      onChange={e => updateLine(li.key, 'discount', e.target.value)}
                      style={{ ...inp, fontSize: 13, padding: '7px 10px' }} />
                    {vat.registered ? (
                      <select value={li.vat} aria-label={`Line ${i + 1} VAT`} onChange={e => updateLine(li.key, 'vat', e.target.value as LineVat)}
                        style={{ ...inp, fontSize: 13, padding: '7px 8px' }}>
                        <option value="standard">{vat.ratePercent}% VAT</option>
                        <option value="zero">0% (zero-rated)</option>
                      </select>
                    ) : (
                      <span style={{ fontSize: 12, color: 'var(--hf-text-faint)' }}>No VAT</span>
                    )}
                    <span aria-label={`Line ${i + 1} total`} style={{ fontSize: 13, fontWeight: 600, color: 'var(--hf-text)', textAlign: 'right' }}>
                      {lineTotalOf(li) == null ? '—' : show(lineTotalOf(li) as number)}
                    </span>
                    <button onClick={() => removeLine(li.key)} aria-label={`Remove line ${i + 1}`}
                      style={{ background: 'none', border: 'none', cursor: 'pointer', color: 'color-mix(in srgb, var(--hf-danger-text) 50%, var(--hf-surface))', padding: 4, borderRadius: 6, display: 'flex' }}>
                      <Trash2 size={15} />
                    </button>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>

        {/* Right — summary */}
        <div style={{ position: 'sticky', top: 80 }}>
          <div style={{ background: 'var(--hf-surface)', border: '1px solid var(--hf-primary-border)', borderRadius: 16, padding: 24, boxShadow: '0 1px 4px rgba(0,0,0,0.04)' }}>
            <p style={{ fontSize: 12, fontWeight: 700, color: 'var(--hf-text)', margin: '0 0 18px', textTransform: 'uppercase', letterSpacing: '0.05em' }}>Summary</p>

            <div style={{ display: 'flex', flexDirection: 'column', gap: 10, marginBottom: 16 }}>
              {[['Subtotal', subtotal], [vat.registered ? 'VAT' : 'VAT (not registered)', vatTotal]].map(([l, v]) => (
                <div key={l as string} style={{ display: 'flex', justifyContent: 'space-between' }}>
                  <span style={{ fontSize: 13, color: 'var(--hf-text-muted)' }}>{l as string}</span>
                  <span style={{ fontSize: 13, fontWeight: 600, color: 'var(--hf-text)' }}>
                    {show(v as number)}
                  </span>
                </div>
              ))}
              <div style={{ height: 1, background: 'var(--hf-surface-sunken)', margin: '4px 0' }} />
              <div style={{ display: 'flex', justifyContent: 'space-between' }}>
                <span style={{ fontSize: 14, fontWeight: 700, color: 'var(--hf-text)' }}>Total</span>
                <span style={{ fontSize: 20, fontWeight: 800, color: 'var(--hf-primary-text)' }}>
                  {show(total)}
                </span>
              </div>
              {fxCode && (
                <p style={{ fontSize: 12, color: 'var(--hf-text-muted)', margin: 0, textAlign: 'right' }}>
                  {fxRate ? `About ${money(randOf(total, fxRate))} at R ${fxRate} per ${fxCode}` : 'Enter the exchange rate to see the rand amount'}
                </p>
              )}
            </div>

            {/* Line item count */}
            {lineItems.length > 0 && (
              <div style={{ background: 'var(--hf-surface-muted)', borderRadius: 8, padding: '8px 12px', marginBottom: 14, fontSize: 12, color: 'var(--hf-text-muted)' }}>
                {lineItems.length} line item{lineItems.length !== 1 ? 's' : ''} · {editing ? 'saved as' : 'will be saved as'} <strong>DRAFT</strong>
              </div>
            )}

            <button onClick={handleSubmit} disabled={saving}
              style={{
                width: '100%', padding: '12px', border: 'none', borderRadius: 10,
                background: saving ? 'color-mix(in srgb, var(--hf-primary) 45%, var(--hf-surface))' : 'var(--hf-primary)',
                color: 'var(--hf-text-on-solid)', fontSize: 14, fontWeight: 700,
                cursor: saving ? 'not-allowed' : 'pointer',
              }}>
              {saving ? 'Saving...' : editing ? 'Save changes' : `Create ${noun.toLowerCase()}`}
            </button>

            {/* Inline hints for missing fields */}
            <div style={{ marginTop: 10 }}>
              {fieldErrors.customerId && <p style={{ fontSize: 11, color: 'var(--hf-danger-text)', margin: '2px 0', display: 'flex', alignItems: 'center', gap: 4 }}><AlertCircle size={11} />{fieldErrors.customerId}</p>}
              {fieldErrors.walkinName  && <p style={{ fontSize: 11, color: 'var(--hf-danger-text)', margin: '2px 0', display: 'flex', alignItems: 'center', gap: 4 }}><AlertCircle size={11} />{fieldErrors.walkinName}</p>}
              {fieldErrors.title       && <p style={{ fontSize: 11, color: 'var(--hf-danger-text)', margin: '2px 0', display: 'flex', alignItems: 'center', gap: 4 }}><AlertCircle size={11} />{fieldErrors.title}</p>}
              {fieldErrors.lines   && <p style={{ fontSize: 11, color: 'var(--hf-danger-text)', margin: '2px 0', display: 'flex', alignItems: 'center', gap: 4 }}><AlertCircle size={11} />{fieldErrors.lines}</p>}
            </div>
          </div>
        </div>
      </div>
    </div>
  )
}

/** Writes a new quote or invoice, or changes a draft: a saved draft is loaded first and the editor starts from it. */
export function DocumentEditor({ kind, editId }: { kind: DocumentKind; editId?: string }) {
  const noun = kind === 'quote' ? 'quote' : 'invoice'
  const listPath = kind === 'quote' ? '/quotes' : '/invoices'
  const base = kind === 'quote' ? '/api/v1/invoicing/quotes' : '/api/v1/invoicing/invoices'
  const existing = useQuery<SavedDocument & { status: string }>({
    queryKey: ['document-draft', kind, editId],
    enabled: !!editId,
    gcTime: 0,
    queryFn: async () => {
      const res = await apiClient.get(`${base}/${editId}`)
      return (res.data?.data ?? res.data) as SavedDocument & { status: string }
    },
  })
  const fx = useQuery({
    queryKey: ['document-draft-currency', kind, editId], enabled: !!editId, gcTime: 0, retry: false,
    queryFn: async () => {
      try { const r = await apiClient.get(`/api/v1/invoicing/${kind === 'quote' ? 'quotes' : 'invoices'}/${editId}/currency`); return readView(r?.data?.data ?? r?.data) }
      catch { return null }
    },
  })
  if (!editId) return <Editor kind={kind} initial={emptyForm()} />
  if (existing.isError) {
    return <div role="alert" style={{ padding: 24, color: 'var(--hf-danger-text)' }}>This {noun} could not be loaded. <Link to={listPath}>Back to the list</Link></div>
  }
  if (!existing.data || fx.isLoading) return <div style={{ padding: 24, color: 'var(--hf-text-muted)' }}>Loading {noun}...</div>
  if (existing.data.status !== 'DRAFT') {
    return <div role="alert" style={{ padding: 24, color: 'var(--hf-danger-text)' }}>Only a draft {noun} can be edited. <Link to={`${listPath}/${editId}`}>View it instead</Link></div>
  }
  return <Editor kind={kind} editId={editId} initial={formFromDocument(existing.data, fx.data)} />
}
