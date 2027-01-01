// src/pages/customers/CustomersPage.tsx
import { useState, useCallback, useEffect, useRef } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { responseMessage, isSimilarNameWarning } from './apiError'
import { deletedRange, deletedUrl, pageAfterRestore } from './deleted.logic'
import { createCandidate, mergeTagOptions, type TagUse } from './tags.logic'
import { exportParams, DEFAULT_SORT, SORT_CHOICES, ownerLabel, ownerNames, personName, sortOrDefault, NO_FILTERS, TYPE_CHOICES, STATUS_CHOICES, applyFilters, filterCount, isFiltered, type ListFilters } from './filters.logic'
import { confirmsErasure } from './erasure.logic'
import { BulkBar } from './BulkBar'
import { SavedViews } from './SavedViews'
import { loadViews, storeViews, type SavedView } from './views.logic'
import { useAuthStore } from '../../store/auth.store'
import { unwrapList } from './crmApi'
import { allText, offerText, pageState, selectAllOffer, toggleId, togglePage, type MatchingIds } from './bulk.logic'
import type { LucideIcon } from 'lucide-react'
import { LEAD_SOURCES, sourceLabel } from "./pipeline.logic"
import { CustomFieldInputs } from "./CustomFieldInputs"
import { activeFields, displayValue, firstValueProblem, valuesBody, type CustomField } from "./customFields.logic"
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import {
  Plus, Search, Trash2, Eye, Pencil, Mail, Phone, MapPin, Hash,
  AlertTriangle, AlertCircle, Users, ChevronLeft, ChevronRight, ChevronDown,
  RotateCcw, Clock, Tag, X, FileText, CheckCircle2, Ban, TrendingDown, Check, Upload, FileDown,
} from 'lucide-react'
import { apiClient } from '../../api/client'
import type {
  Customer, CustomerActivity, CreateCustomerRequest, UpdateCustomerRequest,
  SpringPage, CustomerType, CustomerStatus, LeadSource,
} from '../../types/crm.types'
import styles from './CustomersPage.module.css'
import { ExportButton }       from './ExportButton'
import { ImportModal }        from './ImportModal'
import { Customer360Panel }   from './Customer360Panel'
import { recordPath }         from './customerRecord.logic'
import { ConsentPanel }       from './ConsentPanel'
import { StageSelector }      from './StageSelector'
import { FollowUpPanel }      from './FollowUpPanel'
import { ContactsPanel }      from './ContactsPanel'
import { CommunicationPanel } from './CommunicationPanel'
import OpportunitiesPanel from './OpportunitiesPanel'
import { CompanyGroupPanel } from './CompanyGroupPanel'
import { usePermission } from '../../hooks/usePermission'

// ─────────────────────────────────────────────────────────────────────────────
// Predefined tag catalogue
// WHY predefined and not free-text?
// Free-text creates "vip", "VIP", "Vip", "viip" — four versions of the
// same concept.  A fixed catalogue enforces consistency.  Typing in the
// picker filters the list (fast UX) but cannot create new values (no typos).
// To add a new tag option, add it here — one place, propagates everywhere.
// ─────────────────────────────────────────────────────────────────────────────

interface TagDefinition {
  value: string
  label: string
  color: string   // dot colour in the picker
}

const TAG_CATALOGUE: TagDefinition[] = [
  { value: 'vip',              label: 'VIP',              color: 'var(--hf-violet-text)' },
  { value: 'key-account',      label: 'Key Account',      color: 'var(--hf-info-text)' },
  { value: 'enterprise',       label: 'Enterprise',       color: 'var(--hf-sky-text)' },
  { value: 'new-lead',         label: 'New Lead',         color: 'var(--hf-success-text)' },
  { value: 'at-risk',          label: 'At Risk',          color: 'var(--hf-danger-text)' },
  { value: 'overdue',          label: 'Overdue',          color: 'var(--hf-orange-text)' },
  { value: 'bad-debt',         label: 'Bad Debt',         color: 'var(--hf-danger-text-strong)' },
  { value: 'blocked',          label: 'Blocked',          color: 'var(--hf-text-muted)' },
  { value: 'follow-up',        label: 'Follow Up',        color: 'var(--hf-warning-text-strong)' },
  { value: 'seasonal',         label: 'Seasonal',         color: 'var(--hf-accent-text)' },
  { value: 'trade-show',       label: 'Trade Show',       color: 'var(--hf-violet-text)' },
  { value: 'agri',             label: 'Agriculture',      color: 'var(--hf-success-text-strong)' },
  { value: 'mining',           label: 'Mining',           color: 'var(--hf-warning-text-deep)' },
  { value: 'construction',     label: 'Construction',     color: 'var(--hf-warning-text-strong)' },
  { value: 'retail',           label: 'Retail',           color: 'var(--hf-sky-text-strong)' },
  { value: 'manufacturing',    label: 'Manufacturing',    color: 'var(--hf-indigo-text)' },
  { value: 'steel',            label: 'Steel',            color: 'var(--hf-text-secondary)' },
  // Common freeform tags that may already exist in your DB:
  { value: 'jse-listed',       label: 'JSE Listed',       color: 'var(--hf-info-text)' },
  { value: 'annual-contract',  label: 'Annual Contract',  color: 'var(--hf-sky-text)' },
  { value: 'preferred',        label: 'Preferred',        color: 'var(--hf-violet-text)' },
  { value: 'new',              label: 'New',              color: 'var(--hf-success-text)' },
  { value: 'inactive',         label: 'Inactive',         color: 'var(--hf-text-muted)' },
  { value: 'prospect',         label: 'Prospect',         color: 'var(--hf-warning-text-strong)' },
  { value: 'referral',         label: 'Referral',         color: 'var(--hf-accent-text)' },
  { value: 'government',       label: 'Government',       color: 'var(--hf-text-secondary)' },
  { value: 'ngo',              label: 'NGO',              color: 'var(--hf-success-text-strong)' },
]

// ─────────────────────────────────────────────────────────────────────────────
// Constants
// ─────────────────────────────────────────────────────────────────────────────

const SA_PROVINCES = [
  'Eastern Cape', 'Free State', 'Gauteng', 'KwaZulu-Natal',
  'Limpopo', 'Mpumalanga', 'North West', 'Northern Cape', 'Western Cape',
]

const PAGE_SIZE = 10

const EMPTY_FORM = {
  name: '', email: '', phone: '', taxNumber: '',
  street: '', suburb: '', city: '', province: '', postalCode: '',
  notes: '', customerType: 'CUSTOMER' as CustomerType, leadSource: '',
  status: 'ACTIVE' as CustomerStatus,
}

// ─────────────────────────────────────────────────────────────────────────────
// Display config maps
// ─────────────────────────────────────────────────────────────────────────────

const STATUS_CONFIG: Record<CustomerStatus, { label: string; className: string; Icon: LucideIcon }> = {
  ACTIVE:   { label: 'Active',   className: styles.badgeActive,   Icon: CheckCircle2 },
  INACTIVE: { label: 'Inactive', className: styles.badgeInactive, Icon: TrendingDown },
  BLOCKED:  { label: 'Blocked',  className: styles.badgeBlocked,  Icon: Ban          },
}

const TYPE_CONFIG: Record<CustomerType, { label: string; className: string }> = {
  CUSTOMER: { label: 'Customer', className: styles.typeCustomer },
  LEAD:     { label: 'Lead',     className: styles.typeLead     },
}

const ACTIVITY_LABELS: Record<string, string> = {
  CREATED:        'Customer created',
  UPDATED:        'Details updated',
  DELETED:        'Customer deleted',
  RESTORED:       'Customer restored',
  STATUS_CHANGED: 'Status changed',
  TAG_ADDED:      'Tag added',
  TAG_REMOVED:    'Tag removed',
  NOTE_ADDED:     'Note added',
  BOOKING_LINKED: 'Booking linked',
  INVOICE_LINKED: 'Invoice linked',
  QUOTE_LINKED:   'Quote linked',
  STAGE_CHANGED:  'Pipeline stage changed',
  OWNER_CHANGED:  'Owner changed',
  DEAL_UPDATED:   'Deal updated',
  LEAD_CONVERTED: 'Converted to customer',
  LEAD_CONVERSION_UNDONE: 'Conversion undone',
  MERGED: 'Another record merged in',
}

// ─────────────────────────────────────────────────────────────────────────────
// Hooks
// ─────────────────────────────────────────────────────────────────────────────

function useDebounce<T>(value: T, delay = 300): T {
  const [debounced, setDebounced] = useState(value)
  useEffect(() => {
    const id = setTimeout(() => setDebounced(value), delay)
    return () => clearTimeout(id)
  }, [value, delay])
  return debounced
}

function useFocusTrap(active: boolean) {
  const ref = useRef<HTMLDivElement>(null)
  useEffect(() => {
    if (!active || !ref.current) return
    const el = ref.current
    const focusable = el.querySelectorAll<HTMLElement>(
      'button, [href], input, select, textarea, [tabindex]:not([tabindex="-1"])'
    )
    const first = focusable[0]
    const last  = focusable[focusable.length - 1]
    first?.focus()
    const handler = (e: KeyboardEvent) => {
      if (e.key !== 'Tab') return
      if (e.shiftKey) {
        if (document.activeElement === first) { e.preventDefault(); last?.focus() }
      } else {
        if (document.activeElement === last)  { e.preventDefault(); first?.focus() }
      }
    }
    el.addEventListener('keydown', handler)
    return () => el.removeEventListener('keydown', handler)
  }, [active])
  return ref
}

// ─────────────────────────────────────────────────────────────────────────────
// Helpers
// ─────────────────────────────────────────────────────────────────────────────

const initials = (name: string) =>
  name.split(' ').map(w => w[0]).join('').slice(0, 2).toUpperCase()

const addrLine = (c: Customer) =>
  [c.address?.suburb, c.address?.city].filter(Boolean).join(', ')

const formatDate = (iso: string) =>
  new Date(iso).toLocaleDateString('en-ZA', { day: 'numeric', month: 'short', year: 'numeric' })

const formatDateTime = (iso: string) =>
  new Date(iso).toLocaleString('en-ZA', {
    day: 'numeric', month: 'short', year: 'numeric',
    hour: '2-digit', minute: '2-digit',
  })

function parseApiError(e: unknown): { fieldMap: Record<string, string>; general: string } {
  const data = (e as { response?: { data?: { errors?: unknown; message?: string } } } | null)?.response?.data
  if (data?.errors && Array.isArray(data.errors)) {
    const fieldMap: Record<string, string> = {}
    for (const err of data.errors as { field: string; message: string }[]) fieldMap[err.field] = err.message
    return { fieldMap, general: '' }
  }
  return { fieldMap: {}, general: data?.message ?? 'Something went wrong. Please try again.' }
}

function validateForm(f: typeof EMPTY_FORM): Record<string, string> {
  const errs: Record<string, string> = {}
  if (!f.name.trim()) errs.name = 'Company name is required'
  if (f.email && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(f.email))
    errs.email = 'Enter a valid email address'
  if (f.phone && !/^(\+|0)[\d\s-]{7,}$/.test(f.phone))
    errs.phone = 'Phone must start with + or 0'
  if (f.taxNumber && !/^\d{10}$/.test(f.taxNumber))
    errs.taxNumber = 'SA VAT number must be exactly 10 digits'
  if (f.postalCode && !/^\d{4}$/.test(f.postalCode))
    errs.postalCode = 'SA postal code must be exactly 4 digits'
  return errs
}

const tagDef = (value: string): TagDefinition =>
  TAG_CATALOGUE.find(t => t.value === value) ?? { value, label: value, color: 'var(--hf-text-faint)' }

// ─────────────────────────────────────────────────────────────────────────────
// TagPicker — dropdown of predefined options, filterable by typing
// ─────────────────────────────────────────────────────────────────────────────

function TagPicker({
  currentTags,
  onAdd,
  onRemove,
}: {
  currentTags: string[]
  onAdd:       (tag: string) => void
  onRemove:    (tag: string) => void
}) {
  const [open, setOpen]         = useState(false)
  const [filter, setFilter]     = useState('')
  const wrapRef                 = useRef<HTMLDivElement>(null)
  const inputRef                = useRef<HTMLInputElement>(null)

  // Close on outside click
  useEffect(() => {
    if (!open) return
    const handler = (e: MouseEvent) => {
      if (wrapRef.current && !wrapRef.current.contains(e.target as Node)) {
        setOpen(false); setFilter('')
      }
    }
    document.addEventListener('mousedown', handler)
    return () => document.removeEventListener('mousedown', handler)
  }, [open])

  const openPicker = () => {
    setOpen(true)
    // Focus the search input after render
    setTimeout(() => inputRef.current?.focus(), 0)
  }

  const toggle = (value: string) => {
    if (currentTags.includes(value)) {
      onRemove(value)
    } else {
      onAdd(value)
    }
  }

  // The built-in tags plus every tag this account already uses, so a tag one person typed is offered to everyone.
  const { data: used } = useQuery<TagUse[]>({
    queryKey: ['customers', 'tags'],
    enabled: open,
    staleTime: 60_000,
    queryFn: async () => {
      const res = await apiClient.get('/api/v1/crm/customers/tags')
      const rows = (res.data?.data ?? res.data) as { tag: string; count: number }[] | undefined
      return Array.isArray(rows) ? rows : []
    },
  })
  const options = mergeTagOptions(TAG_CATALOGUE, used ?? [], 'var(--hf-text-faint)')
  const filtered = options.filter(t =>
    t.label.toLowerCase().includes(filter.toLowerCase()) ||
    t.value.toLowerCase().includes(filter.toLowerCase())
  )
  const creatable = createCandidate(filter, options)

  return (
    <div ref={wrapRef} className={styles.tagPickerWrap}>
      <button className={styles.tagAddBtn} onClick={openPicker} type="button">
        <Tag size={10} /> Add tag
      </button>

      {open && (
        <div className={styles.tagDropdown}>
          <input
            ref={inputRef}
            className={styles.tagSearch}
            value={filter}
            onChange={e => setFilter(e.target.value)}
            placeholder="Filter tags…"
            onKeyDown={e => { if (e.key === 'Escape') { setOpen(false); setFilter('') } }}
          />
          <div className={styles.tagOptions}>
            {creatable && (
              <button type="button" className={styles.tagOption} onClick={() => { onAdd(creatable); setFilter(''); setOpen(false) }}>
                <Tag size={12} /> Create tag “{creatable}”
              </button>
            )}
            {filtered.length === 0 ? (
              creatable ? null : <div className={styles.tagNoResults}>No matching tags</div>
            ) : filtered.map(t => {
              const selected = currentTags.includes(t.value)
              return (
                <button
                  key={t.value}
                  type="button"
                  className={`${styles.tagOption} ${selected ? styles.tagOptionSelected : ''}`}
                  onClick={() => toggle(t.value)}>
                  <span
                    className={styles.tagOptionDot}
                    style={{ background: t.color }}
                  />
                  {t.label}
                  {selected && <Check size={12} className={styles.tagOptionCheck} />}
                </button>
              )
            })}
          </div>
        </div>
      )}
    </div>
  )
}

// ─────────────────────────────────────────────────────────────────────────────
// Main Page
// ─────────────────────────────────────────────────────────────────────────────

type View  = 'active' | 'deleted'
type Modal = 'none' | 'view' | 'add' | 'edit' | 'delete' | 'erase' | 'timeline'

/** `only="LEAD"` is the Leads screen (0969): the same list, fixed to leads, with the type filter hidden and new records starting as leads. */
export function CustomersPage({ only }: { only?: 'LEAD' } = {}) {
  const qc = useQueryClient()

  const [activeView, setActiveView]     = useState<View>('active')
  const [modal, setModal]               = useState<Modal>('none')
  const [selectedCustomer, setSelected] = useState<Customer | null>(null)
  const [searchInput, setSearchInput]   = useState('')
  const [page, setPage]                 = useState(0)
  const [rawFilters, setFilters]      = useState<ListFilters>(NO_FILTERS)
  const filters: ListFilters = only ? { ...rawFilters, type: only } : rawFilters
  /** What the person chose, without the type the Leads screen fixes. */
  const userFilters: ListFilters = only ? { ...filters, type: '' } : filters
  const noun = only ? 'lead' : 'customer'
  const [sort, setSort]               = useState(DEFAULT_SORT)
  const [picked, setPicked]           = useState<Set<string>>(new Set())
  const [bulkNote, setBulkNote]         = useState('')
  const [matchingBusy, setMatchingBusy] = useState(false)
  const [matchingTotal, setMatchingTotal] = useState(0)
  useEffect(() => { if (picked.size > 0) setBulkNote('') }, [picked.size])
  const userId                          = useAuthStore(s => s.user?.userId ?? null)
  const [views, setViews]               = useState<SavedView[]>(() => loadViews(userId))
  const [deletedPage, setDeletedPage]   = useState(0)
  const debouncedSearch                 = useDebounce(searchInput, 300)
  const [form, setForm]                 = useState(EMPTY_FORM)
  const [fieldErrors, setFieldErrors]   = useState<Record<string, string>>({})
  const [generalError, setGeneralError] = useState('')
  const [noteText, setNoteText]         = useState('')
  const canExport = usePermission('CUSTOMER_EXPORT')
  const canErase  = usePermission('POPIA_ERASE')
  const canBulk   = usePermission('CUSTOMER_UPDATE')
  const [showImport, setShowImport]     = useState(false)

  // The account's own extra fields, shown on the form and the overview. If they cannot be loaded the form still works
  // and leaves the stored values alone (see buildPayload).
  const [customValues, setCustomValues] = useState<Record<string, string>>({})
  const { data: customFieldDefs = [] } = useQuery<CustomField[]>({
    queryKey: ['crm', 'custom-fields', 'active'], retry: false, staleTime: 60_000,
    queryFn: async () => { const r = await apiClient.get('/api/v1/crm/custom-fields'); const o = r.data as { data?: unknown } | null; const d = o && !Array.isArray(o) && typeof o === 'object' && 'data' in o ? o.data : r.data; return Array.isArray(d) ? (d as CustomField[]) : [] },
  })
  const fieldsInUse = activeFields(customFieldDefs)

  // Back to the first page when the search text changes (adjusting state while rendering, not in an effect).
  const filterKey = JSON.stringify(filters)
  const [searchSeen, setSearchSeen] = useState(debouncedSearch + filterKey + sort)
  if (searchSeen !== debouncedSearch + filterKey + sort) { setSearchSeen(debouncedSearch + filterKey + sort); setPage(0); setPicked(new Set()) }
  const [pageSeen, setPageSeen] = useState(page)
  if (pageSeen !== page) { setPageSeen(page); setPicked(new Set()) }
  const { data: people = [] } = useQuery<{ id: string; firstName?: string; lastName?: string; email?: string }[]>({
    queryKey: ['crm', 'task-users'], retry: false, staleTime: 60_000,
    queryFn: async () => unwrapList(await apiClient.get('/api/v1/identity/users', { params: { size: 200 } })),
  })
  const owners = ownerNames(people)
  const pickAllMatching = async () => {
    setMatchingBusy(true)
    try {
      const p = exportParams(debouncedSearch, filters)
      const res = await apiClient.get(`/api/v1/crm/customers/matching-ids?${p}`)
      const body = (res.data?.data ?? res.data) as MatchingIds
      setPicked(new Set(body.ids)); setMatchingTotal(body.total)
    } catch { setBulkNote('Could not pick everything that matches. Try again.') }
    finally { setMatchingBusy(false) }
  }
  const { data: tagChoices = [] } = useQuery<TagUse[]>({
    queryKey: ['customers', 'tags'], staleTime: 60_000, retry: false,
    queryFn: async () => {
      const res = await apiClient.get('/api/v1/crm/customers/tags')
      const rows = (res.data?.data ?? res.data) as TagUse[] | undefined
      return Array.isArray(rows) ? rows : []
    },
  })

  const closeModal = useCallback(() => {
    setModal('none'); setForm(EMPTY_FORM); setCustomValues({})
    setFieldErrors({}); setGeneralError(''); setNoteText('')
  }, [])

  // The address follows the record that is open: /customers/customers?open=<id>. A link from a notification, an email
  // or a colleague opens that record, a reload keeps it, and closing it takes the id off the address again.
  const [urlParams, setUrlParams] = useSearchParams()
  const openId = urlParams.get('open')
  const viewingId = (modal === 'view' || modal === 'timeline') && selectedCustomer ? selectedCustomer.id : null
  const loadingId = useRef<string | null>(null)
  // The id that has been on the screen. While it is still in the address just after closing, it must not open again.
  const shownId = useRef<string | null>(null)
  useEffect(() => {
    if (!openId || openId === viewingId) { shownId.current = openId; return }
    if (openId === shownId.current) return
    let cancelled = false
    loadingId.current = openId
    apiClient.get(`/api/v1/crm/customers/${openId}`)
      .then(res => { if (!cancelled) { setSelected((res.data?.data ?? res.data) as Customer); setModal('timeline') } })
      .catch(() => { if (!cancelled) setUrlParams({}, { replace: true }) }) // gone or not allowed: just show the list
      .finally(() => { if (loadingId.current === openId) loadingId.current = null })
    return () => { cancelled = true }
  }, [openId, viewingId, setUrlParams])
  useEffect(() => {
    if (viewingId && openId !== viewingId) setUrlParams({ open: viewingId }, { replace: true })
    else if (!viewingId && openId && loadingId.current !== openId) setUrlParams({}, { replace: true })
  }, [viewingId, openId, setUrlParams])

  useEffect(() => {
    const handler = (e: KeyboardEvent) => { if (e.key === 'Escape') closeModal() }
    window.addEventListener('keydown', handler)
    return () => window.removeEventListener('keydown', handler)
  }, [closeModal])

  // ── Queries ────────────────────────────────────────────────────────────────

  const { data: activeData, isLoading: activeLoading, isError: activeError } =
    useQuery<SpringPage<Customer>>({
      queryKey: ['customers', 'active', debouncedSearch, page, filterKey, sort],
      queryFn: async () => {
        const params = new URLSearchParams({
          page: String(page), size: String(PAGE_SIZE), sort: sortOrDefault(sort),
        })
        if (debouncedSearch.trim()) params.set('search', debouncedSearch.trim())
        applyFilters(params, filters)
        const res = await apiClient.get(`/api/v1/crm/customers?${params}`)
        return res.data?.data ?? res.data
      },
      placeholderData: prev => prev,
    })

  const { data: deletedData, isLoading: deletedLoading, isError: deletedError } =
    useQuery<SpringPage<Customer>>({
      queryKey: ['customers', 'deleted', deletedPage],
      queryFn: async () => {
        const res = await apiClient.get(deletedUrl(deletedPage))
        return res.data?.data ?? res.data
      },
      enabled: activeView === 'deleted',
      placeholderData: prev => prev,
    })

  const { data: timelineData, isLoading: timelineLoading } =
    useQuery<SpringPage<CustomerActivity>>({
      queryKey: ['customers', 'timeline', selectedCustomer?.id],
      queryFn: async () => {
        const res = await apiClient.get(
          `/api/v1/crm/customers/${selectedCustomer!.id}/activities?size=30&sort=createdAt,desc`
        )
        return res.data?.data ?? res.data
      },
      enabled: modal === 'timeline' && !!selectedCustomer,
    })

  // ── Mutations ──────────────────────────────────────────────────────────────

  const invalidate = () => qc.invalidateQueries({ queryKey: ['customers'] })

  const createMutation = useMutation({
    mutationFn: ({ body, confirmDuplicate }: { body: CreateCustomerRequest; confirmDuplicate?: boolean }) =>
      apiClient.post('/api/v1/crm/customers', body, confirmDuplicate ? { params: { confirmDuplicate: true } } : undefined),
    onSuccess: () => { invalidate(); closeModal() },
    onError: (e) => {
      const { fieldMap, general } = parseApiError(e)
      setFieldErrors(fieldMap); setGeneralError(general)
    },
  })

  const updateMutation = useMutation({
    mutationFn: ({ id, body }: { id: string; body: UpdateCustomerRequest }) =>
      apiClient.put(`/api/v1/crm/customers/${id}`, body),
    onSuccess: () => { invalidate(); closeModal() },
    onError: (e) => {
      const { fieldMap, general } = parseApiError(e)
      setFieldErrors(fieldMap); setGeneralError(general)
    },
  })

  const deleteMutation = useMutation({
    mutationFn: (id: string) => apiClient.delete(`/api/v1/crm/customers/${id}`),
    onSuccess: () => { invalidate(); closeModal() },
    onError: (e) => setGeneralError(parseApiError(e).general),
  })

  const eraseMutation = useMutation({
    mutationFn: ({ id, confirmName }: { id: string; confirmName: string }) => apiClient.post(`/api/v1/crm/customers/${id}/erase`, { confirmName }),
    onSuccess: () => { invalidate(); closeModal() },
    onError: (e) => setGeneralError(parseApiError(e).general),
  })

  const restoreMutation = useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/crm/customers/${id}/restore`),
    onSuccess: () => invalidate(),
    onError: (e) => setGeneralError(parseApiError(e).general),
  })

  const addTagMutation = useMutation({
    mutationFn: ({ id, tag }: { id: string; tag: string }) =>
      apiClient.put(`/api/v1/crm/customers/${id}/tags/${encodeURIComponent(tag)}`),
    onSuccess: () => invalidate(),
  })

  const removeTagMutation = useMutation({
    mutationFn: ({ id, tag }: { id: string; tag: string }) =>
      apiClient.delete(`/api/v1/crm/customers/${id}/tags/${encodeURIComponent(tag)}`),
    onSuccess: () => invalidate(),
  })

  const addNoteMutation = useMutation({
    mutationFn: ({ id, note }: { id: string; note: string }) =>
      apiClient.post(`/api/v1/crm/customers/${id}/notes`, { note }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['customers', 'timeline'] })
      setNoteText('')
    },
    onError: (e) => setGeneralError(parseApiError(e).general),
  })

  // ── Form helpers ───────────────────────────────────────────────────────────

  const openAdd = () => {
    setForm(only ? { ...EMPTY_FORM, customerType: 'LEAD' as CustomerType } : EMPTY_FORM); setCustomValues({}); setFieldErrors({}); setGeneralError(''); setModal('add')
  }

  const openEdit = (c: Customer) => {
    setSelected(c)
    setForm({
      name: c.name ?? '', email: c.email ?? '', phone: c.phone ?? '',
      taxNumber: c.taxNumber ?? '', notes: c.notes ?? '',
      street: c.address?.street ?? '', suburb: c.address?.suburb ?? '',
      city: c.address?.city ?? '', province: c.address?.province ?? '',
      postalCode: c.address?.postalCode ?? '',
      customerType: c.customerType ?? 'CUSTOMER', leadSource: c.leadSource ?? '',
      status: c.status ?? 'ACTIVE',
    })
    setCustomValues({ ...(c.customFields ?? {}) })
    setFieldErrors({}); setGeneralError(''); setModal('edit')
  }

  const f = (k: string, v: string) => setForm(p => ({ ...p, [k]: v }))

  const buildPayload = (frm: typeof EMPTY_FORM) => ({
    name:         frm.name,
    email:        frm.email        || undefined,
    phone:        frm.phone        || undefined,
    taxNumber:    frm.taxNumber    || undefined,
    notes:        frm.notes        || undefined,
    customerType: frm.customerType,
    leadSource:   (frm.leadSource || undefined) as LeadSource | undefined,
    // Only sent when the fields loaded: an empty list would otherwise wipe the stored values.
    customFields: fieldsInUse.length > 0 ? valuesBody(fieldsInUse, customValues) : undefined,
    address: {
      street:     frm.street     || undefined,
      suburb:     frm.suburb     || undefined,
      city:       frm.city       || undefined,
      province:   frm.province   || undefined,
      postalCode: frm.postalCode || undefined,
    },
  })

  const submitCreate = () => {
    const errs = validateForm(form)
    if (Object.keys(errs).length) { setFieldErrors(errs); return }
    const problem = firstValueProblem(fieldsInUse, customValues)
    if (problem) { setGeneralError(problem); return }
    setGeneralError('')
    createMutation.mutate({ body: buildPayload(form) })
  }

  /** The server said the name looks like an existing customer and the person says it is a different one. */
  const createAnyway = () => {
    setGeneralError('')
    createMutation.mutate({ body: buildPayload(form), confirmDuplicate: true })
  }

  const submitEdit = () => {
    if (!selectedCustomer) return
    const errs = validateForm(form)
    if (Object.keys(errs).length) { setFieldErrors(errs); return }
    const problem = firstValueProblem(fieldsInUse, customValues)
    if (problem) { setGeneralError(problem); return }
    updateMutation.mutate({
      id: selectedCustomer.id,
      body: { ...buildPayload(form), status: form.status as CustomerStatus },
    })
  }

  // ── Derived ────────────────────────────────────────────────────────────────

  const customers     = activeData?.content      ?? []
  const totalPages    = activeData?.totalPages    ?? 0
  const totalElements = activeData?.totalElements ?? 0
  const deletedList   = deletedData?.content      ?? []
  const timeline      = timelineData?.content     ?? []
  const isLoading     = activeView === 'active' ? activeLoading : deletedLoading
  const isError       = activeView === 'active' ? activeError   : deletedError

  const pageNumbers = (): (number | 'ellipsis')[] => {
    if (totalPages <= 7) return Array.from({ length: totalPages }, (_, i) => i)
    const items: (number | 'ellipsis')[] = [0]
    if (page > 2) items.push('ellipsis')
    for (let i = Math.max(1, page - 1); i <= Math.min(totalPages - 2, page + 1); i++) items.push(i)
    if (page < totalPages - 3) items.push('ellipsis')
    items.push(totalPages - 1)
    return items
  }

  // ── Render ─────────────────────────────────────────────────────────────────

  return (
    <div className={styles.page}>

      {/* Header */}
      <div className={styles.header}>
        <div>
          <h1 className={styles.title}>{only ? 'Leads' : 'Customers'}</h1>
          <p className={styles.subtitle}>
            {only ? 'People and companies who have not bought yet' : 'Manage your client relationships'}
            {activeView === 'active' && totalElements > 0 && (
              <span className={styles.count}> · {totalElements} total</span>
            )}
          </p>
        </div>
        <div className={styles.headerRight}>
          {canExport && <ExportButton narrowing={exportParams(debouncedSearch, filters)} />}
          <button className={styles.btnOutline} onClick={() => setShowImport(true)}>
            <Upload size={14} /> Import CSV
          </button>
          <button className={styles.btnPrimary} onClick={openAdd}>
            <Plus size={15} /> {only ? 'Add Lead' : 'Add Customer'}
          </button>
        </div>
      </div>

      {/* Tabs */}
      <div className={styles.tabs}>
        <button
          className={`${styles.tab} ${activeView === 'active' ? styles.tabActive : ''}`}
          onClick={() => { setActiveView('active'); setPage(0) }}>
          <Users size={14} /> Customers
        </button>
        <button
          className={`${styles.tab} ${activeView === 'deleted' ? styles.tabActive : ''}`}
          onClick={() => setActiveView('deleted')}>
          <Trash2 size={14} /> Deleted
          {deletedData && deletedData.totalElements > 0 && (
            <span className={styles.tabBadge}>{deletedData.totalElements}</span>
          )}
        </button>
      </div>

      {/* Search */}
      {activeView === 'active' && (
        <div className={styles.searchWrap}>
          <Search size={15} className={styles.searchIcon} />
          <input
            className={styles.searchInput}
            value={searchInput}
            onChange={e => setSearchInput(e.target.value)}
            placeholder="Search by name, email, phone or VAT number…"
            aria-label="Search customers"
          />
          {searchInput && (
            <button className={styles.searchClear} onClick={() => setSearchInput('')} aria-label="Clear search">
              <X size={14} />
            </button>
          )}
        </div>
      )}

      {activeView === 'active' && (
        <div className={styles.filterBar} role="group" aria-label="Filter customers">
          <SavedViews views={views} current={{ search: searchInput, filters, sort }}
            onChange={next => { setViews(next); storeViews(userId, next) }}
            onApply={st => { setSearchInput(st.search); setFilters(st.filters); setSort(st.sort) }} />
          {!only && <select aria-label="Filter by type" className={styles.filterSelect} value={filters.type} onChange={e => setFilters(f => ({ ...f, type: e.target.value }))}>
            <option value="">All types</option>
            {TYPE_CHOICES.map(t => <option key={t.id} value={t.id}>{t.label}</option>)}
          </select>}
          <select aria-label="Filter by status" className={styles.filterSelect} value={filters.status} onChange={e => setFilters(f => ({ ...f, status: e.target.value }))}>
            <option value="">Any status</option>
            {STATUS_CHOICES.map(t => <option key={t.id} value={t.id}>{t.label}</option>)}
          </select>
          <select aria-label="Filter by source" className={styles.filterSelect} value={filters.source} onChange={e => setFilters(f => ({ ...f, source: e.target.value }))}>
            <option value="">Any source</option>
            {LEAD_SOURCES.map(t => <option key={t.id} value={t.id}>{t.label}</option>)}
          </select>
          <select aria-label="Filter by tag" className={styles.filterSelect} value={filters.tag} onChange={e => setFilters(f => ({ ...f, tag: e.target.value }))}>
            <option value="">Any tag</option>
            {tagChoices.map(t => <option key={t.tag} value={t.tag}>{t.tag} ({t.count})</option>)}
          </select>
          <select aria-label="Filter by owner" className={styles.filterSelect} value={filters.ownerId} disabled={filters.unowned} onChange={e => setFilters(f => ({ ...f, ownerId: e.target.value }))}>
            <option value="">Any owner</option>
            {people.map(u => <option key={u.id} value={u.id}>{personName(u)}</option>)}
          </select>
          <label className={styles.filterCheck}>
            <input type="checkbox" checked={filters.unowned} onChange={e => setFilters(f => ({ ...f, unowned: e.target.checked }))} /> Nobody owns it
          </label>
          <select aria-label="Sort customers" className={styles.filterSelect} value={sort} onChange={e => setSort(e.target.value)} disabled={!!debouncedSearch.trim() && !isFiltered(userFilters)} title={debouncedSearch.trim() && !isFiltered(filters) ? 'Search results are ordered by best match' : undefined}>
            {SORT_CHOICES.map(t => <option key={t.id} value={t.id}>{t.label}</option>)}
          </select>
          {isFiltered(userFilters) && (
            <button className={styles.filterClear} onClick={() => setFilters(NO_FILTERS)}>Clear {filterCount(userFilters)} filter{filterCount(userFilters) === 1 ? '' : 's'}</button>
          )}
        </div>
      )}

      {activeView === 'active' && picked.size === 0 && bulkNote && (
        <div role="status" style={{ fontSize: 13, margin: '0 0 12px' }}>{bulkNote} <button type="button" onClick={() => setBulkNote('')}>Dismiss</button></div>
      )}
      {activeView === 'active' && canBulk && (() => {
        const offer = selectAllOffer(pageState(picked, customers.map(c => c.id)) === 'all', picked.size, customers.length, totalElements)
        if (offer === 'offer') return <div style={{ fontSize: 13, margin: '0 0 8px' }}>All {customers.length} on this page are selected. <button type="button" disabled={matchingBusy} onClick={pickAllMatching}>{matchingBusy ? 'Picking…' : offerText(totalElements)}</button></div>
        if (offer === 'all') return <div style={{ fontSize: 13, margin: '0 0 8px' }}>{allText(picked.size, matchingTotal || totalElements)}</div>
        return null
      })()}
      {activeView === 'active' && canBulk && picked.size > 0 && (
        <BulkBar selected={picked} tags={tagChoices} onClear={() => setPicked(new Set())} onResult={setBulkNote} onKeep={ids => setPicked(new Set(ids))} />
      )}

      {/* Table */}
      <div className={styles.card}>
        {isLoading ? (
          <div className={styles.stateCenter}>
            <div className={styles.spinner} aria-label="Loading" />
            <p className={styles.stateText}>Loading customers…</p>
          </div>
        ) : isError ? (
          <div className={styles.stateCenter}>
            <AlertCircle size={36} className={styles.errorIcon} />
            <p className={styles.stateHeading}>Failed to load customers</p>
            <p className={styles.stateText}>Refresh the page to try again.</p>
          </div>
        ) : activeView === 'deleted' ? (
          <DeletedView
            customers={deletedList}
            restoring={restoreMutation.isPending}
            onRestore={id => { const next = pageAfterRestore(deletedPage, deletedList.length); restoreMutation.mutate(id); if (next !== deletedPage) setDeletedPage(next) }}
            page={deletedPage}
            total={deletedData?.totalElements ?? 0}
            totalPages={deletedData?.totalPages ?? 1}
            onPage={setDeletedPage}
          />
        ) : customers.length === 0 ? (
          <div className={styles.stateCenter}>
            <Users size={40} className={styles.emptyIcon} />
            <p className={styles.stateHeading}>
              {debouncedSearch ? `No ${noun}s match your search` : isFiltered(userFilters) ? `No ${noun}s match these filters` : `No ${noun}s yet`}
            </p>
            <p className={styles.stateText}>
              {debouncedSearch || isFiltered(userFilters)
                ? (isFiltered(userFilters) ? 'Try a different search, or clear the filters.' : 'Try a different name, email, or VAT number.')
                : only ? 'Add your first lead to start working your pipeline.' : 'Add your first customer to start creating quotes and bookings.'}
            </p>
            {!debouncedSearch && !isFiltered(userFilters) && (
              <button className={styles.btnPrimary} style={{ marginTop: 16 }} onClick={openAdd}>
                <Plus size={14} /> {only ? 'Add Lead' : 'Add Customer'}
              </button>
            )}
          </div>
        ) : (
          <table className={styles.table}>
            <thead>
              <tr>
                {activeView === 'active' && canBulk && (
                  <th className={styles.th} style={{ width: 32 }}>
                    <input type="checkbox" aria-label="Select all on this page"
                      checked={pageState(picked, customers.map(c => c.id)) === 'all'}
                      ref={el => { if (el) el.indeterminate = pageState(picked, customers.map(c => c.id)) === 'some' }}
                      onChange={() => setPicked(p => togglePage(p, customers.map(c => c.id)))} />
                  </th>
                )}
                {['Customer', 'Contact', 'Location', 'Owner', 'VAT Number', 'Status', ''].map(h => (
                  <th key={h} className={styles.th}>{h}</th>
                ))}
              </tr>
            </thead>
            <tbody>
              {customers.map(c => (
                <CustomerRow
                  key={c.id}
                  customer={c}
                  owner={ownerLabel(owners, c.ownerId)}
                  pick={canBulk ? { checked: picked.has(c.id), onChange: () => setPicked(p => toggleId(p, c.id)) } : undefined}
                  onView={() => { setSelected(c); setModal('view') }}
                  onEdit={() => openEdit(c)}
                  onDelete={() => { setSelected(c); setGeneralError(''); setModal('delete') }}
                  onTimeline={() => { setSelected(c); setModal('timeline') }}
                  onAddTag={tag => addTagMutation.mutate({ id: c.id, tag })}
                  onRemoveTag={tag => removeTagMutation.mutate({ id: c.id, tag })}
                />
              ))}
            </tbody>
          </table>
        )}
      </div>

      {/* Pagination */}
      {activeView === 'active' && totalPages > 1 && (
        <div className={styles.pagination}>
          <span className={styles.pageInfo}>
            Showing {page * PAGE_SIZE + 1}–{Math.min((page + 1) * PAGE_SIZE, totalElements)} of {totalElements}
          </span>
          <div className={styles.pageControls}>
            <button className={styles.pageBtn} onClick={() => setPage(p => p - 1)} disabled={page === 0} aria-label="Previous page">
              <ChevronLeft size={14} /> Prev
            </button>
            {pageNumbers().map((item, idx) =>
              item === 'ellipsis'
                ? <span key={`e${idx}`} className={styles.ellipsis}>…</span>
                : <button
                    key={item}
                    className={`${styles.pageNum} ${item === page ? styles.pageNumActive : ''}`}
                    onClick={() => setPage(item)}
                    aria-current={item === page ? 'page' : undefined}>
                    {item + 1}
                  </button>
            )}
            <button className={styles.pageBtn} onClick={() => setPage(p => p + 1)} disabled={page >= totalPages - 1} aria-label="Next page">
              Next <ChevronRight size={14} />
            </button>
          </div>
        </div>
      )}

      {/* ── Modals ── */}

      {modal === 'view' && selectedCustomer && (
        <ViewModal
          customer={selectedCustomer}
          customFields={fieldsInUse}
          onClose={closeModal}
          onEdit={() => openEdit(selectedCustomer)}
          onErase={canErase ? () => { setGeneralError(''); setModal('erase') } : undefined}
          onTimeline={() => { setModal('timeline') }}
          onAddTag={tag => addTagMutation.mutate({ id: selectedCustomer.id, tag })}
          onRemoveTag={tag => removeTagMutation.mutate({ id: selectedCustomer.id, tag })}
        />
      )}

      {(modal === 'add' || modal === 'edit') && (
        <CustomerFormModal
          mode={modal}
          customer={modal === 'edit' ? selectedCustomer ?? undefined : undefined}
          form={form}
          fieldErrors={fieldErrors}
          generalError={generalError}
          isPending={modal === 'add' ? createMutation.isPending : updateMutation.isPending}
          onSubmit={modal === 'add' ? submitCreate : submitEdit}
          onCreateAnyway={modal === 'add' && isSimilarNameWarning(generalError) ? createAnyway : undefined}
          onClose={closeModal}
          f={f}
          customFields={fieldsInUse}
          customValues={customValues}
          onCustomChange={(k, v) => setCustomValues(p => ({ ...p, [k]: v }))}
        />
      )}

      {modal === 'delete' && selectedCustomer && (
        <DeleteModal
          customer={selectedCustomer}
          isPending={deleteMutation.isPending}
          error={generalError}
          onConfirm={() => deleteMutation.mutate(selectedCustomer.id)}
          onCancel={closeModal}
        />
      )}

      {modal === 'erase' && selectedCustomer && (
        <ErasureModal
          customer={selectedCustomer}
          isPending={eraseMutation.isPending}
          error={generalError}
          onConfirm={typed => eraseMutation.mutate({ id: selectedCustomer.id, confirmName: typed })}
          onCancel={closeModal}
        />
      )}

      {modal === 'timeline' && selectedCustomer && (
        <TimelineModal
          customer={selectedCustomer}
          activities={timeline}
          isLoading={timelineLoading}
          noteText={noteText}
          onNoteChange={setNoteText}
          isAddingNote={addNoteMutation.isPending}
          onAddNote={() => {
            if (!noteText.trim()) return
            addNoteMutation.mutate({ id: selectedCustomer.id, note: noteText.trim() })
          }}
          onClose={closeModal}
        />
      )}

      {showImport && <ImportModal onClose={() => setShowImport(false)} />}
    </div>
  )
}

// ─────────────────────────────────────────────────────────────────────────────
// CustomerRow
// ─────────────────────────────────────────────────────────────────────────────

function CustomerRow({
  customer: c, owner, pick, onView, onEdit, onDelete, onTimeline, onAddTag, onRemoveTag,
}: {
  customer:    Customer
  owner:       string
  pick?:       { checked: boolean; onChange: () => void }
  onView:      () => void
  onEdit:      () => void
  onDelete:    () => void
  onTimeline:  () => void
  onAddTag:    (tag: string) => void
  onRemoveTag: (tag: string) => void
}) {
  const statusCfg = STATUS_CONFIG[c.status]
  const typeCfg   = TYPE_CONFIG[c.customerType]

  return (
    <tr className={styles.tr}>
      {pick && (
        <td className={styles.td}>
          <input type="checkbox" aria-label={`Select ${c.name}`} checked={pick.checked} onChange={pick.onChange} />
        </td>
      )}
      <td className={styles.td}>
        <div className={styles.customerCell}>
          <div className={`${styles.avatar} ${c.status === 'BLOCKED' ? styles.avatarBlocked : ''}`}>
            {initials(c.name)}
          </div>
          <div className={styles.customerInfo}>
            <div className={styles.customerName}>{c.name}</div>
            <div className={styles.customerMeta}>
              <span className={`${styles.typeBadge} ${typeCfg.className}`}>{typeCfg.label}</span>
              {c.tags.slice(0, 3).map(tag => {
                const def = tagDef(tag)
                return (
                  <span key={tag} className={styles.tag}>
                    <span style={{ width: 6, height: 6, borderRadius: '50%', background: def.color, flexShrink: 0, display: 'inline-block' }} />
                    {def.label}
                    <button
                      className={styles.tagRemove}
                      onClick={() => onRemoveTag(tag)}
                      aria-label={`Remove tag ${def.label}`}>
                      <X size={9} />
                    </button>
                  </span>
                )
              })}
              {c.tags.length > 3 && (
                <span className={styles.tagMore}>+{c.tags.length - 3}</span>
              )}
              <TagPicker
                currentTags={c.tags}
                onAdd={onAddTag}
                onRemove={onRemoveTag}
              />
            </div>
          </div>
        </div>
      </td>

      <td className={styles.td}>
        <div className={styles.contactCell}>
          {c.email && <span className={styles.contactLine}><Mail size={12} />{c.email}</span>}
          {c.phone && <span className={styles.contactLine}><Phone size={12} />{c.phone}</span>}
          {!c.email && !c.phone && <span className={styles.muted}>—</span>}
        </div>
      </td>

      <td className={styles.td}>
        <span className={styles.muted}>{addrLine(c) || '—'}</span>
      </td>

      <td className={styles.td}>
        <span className={styles.muted}>{owner}</span>
      </td>

      <td className={styles.td}>
        <span className={styles.muted}>{c.taxNumber || '—'}</span>
      </td>

      <td className={styles.td}>
        <span className={`${styles.statusBadge} ${statusCfg.className}`}>
          <statusCfg.Icon size={11} />{statusCfg.label}
        </span>
      </td>

      <td className={styles.td}>
        <div className={styles.actions}>
          <button className={styles.btnGhost} onClick={onView} title="View details">
            <Eye size={13} /> View
          </button>
          <button className={styles.btnBlue} onClick={onEdit} title="Edit customer">
            <Pencil size={13} /> Edit
          </button>
          <button className={styles.btnTimeline} onClick={onTimeline} title="Activity timeline">
            <Clock size={13} />
          </button>
          <button className={styles.btnDanger} onClick={onDelete} title="Delete customer">
            <Trash2 size={13} />
          </button>
        </div>
      </td>
    </tr>
  )
}

// ─────────────────────────────────────────────────────────────────────────────
// DeletedView
// ─────────────────────────────────────────────────────────────────────────────

function DeletedView({ customers, restoring, onRestore, page, total, totalPages, onPage }: {
  customers: Customer[]; restoring: boolean; onRestore: (id: string) => void
  page: number; total: number; totalPages: number; onPage: (p: number) => void
}) {
  if (customers.length === 0) {
    return (
      <div className={styles.stateCenter}>
        <CheckCircle2 size={36} className={styles.successIcon} />
        <p className={styles.stateHeading}>No deleted customers</p>
        <p className={styles.stateText}>All customers are active.</p>
      </div>
    )
  }
  return (
    <>
    <table className={styles.table}>
      <thead>
        <tr>
          {['Customer', 'Email', 'Deleted', ''].map(h => (
            <th key={h} className={styles.th}>{h}</th>
          ))}
        </tr>
      </thead>
      <tbody>
        {customers.map(c => (
          <tr key={c.id} className={`${styles.tr} ${styles.trDeleted}`}>
            <td className={styles.td}>
              <div className={styles.customerCell}>
                <div className={`${styles.avatar} ${styles.avatarDeleted}`}>{initials(c.name)}</div>
                <span className={styles.customerName} style={{ opacity: 0.6 }}>{c.name}</span>
              </div>
            </td>
            <td className={styles.td}><span className={styles.muted}>{c.email || '—'}</span></td>
            <td className={styles.td}><span className={styles.muted}>{formatDate(c.updatedAt)}</span></td>
            <td className={styles.td}>
              <button className={styles.btnRestore} disabled={restoring} onClick={() => onRestore(c.id)}>
                <RotateCcw size={13} /> Restore
              </button>
            </td>
          </tr>
        ))}
      </tbody>
    </table>
    {totalPages > 1 && (
      <div className={styles.pagination}>
        <span className={styles.pageInfo}>{deletedRange(page, customers.length, total)}</span>
        <div className={styles.pageControls}>
          <button className={styles.pageBtn} onClick={() => onPage(page - 1)} disabled={page === 0} aria-label="Previous page">‹</button>
          <button className={styles.pageBtn} onClick={() => onPage(page + 1)} disabled={page >= totalPages - 1} aria-label="Next page">›</button>
        </div>
      </div>
    )}
    </>
  )
}

// ─────────────────────────────────────────────────────────────────────────────
// ViewModal
// ─────────────────────────────────────────────────────────────────────────────

function ViewModal({ customer: c, customFields, onClose, onEdit, onErase, onTimeline, onAddTag, onRemoveTag }: {
  customer:   Customer; customFields: CustomField[]; onClose: () => void; onEdit: () => void; onErase?: () => void
  onTimeline: () => void; onAddTag: (tag: string) => void; onRemoveTag: (tag: string) => void
}) {
  const trapRef   = useFocusTrap(true)
  const statusCfg = STATUS_CONFIG[c.status]
  const typeCfg   = TYPE_CONFIG[c.customerType]
  const [activeTab, setActiveTab] = useState<'overview' | 'contacts' | 'opportunities' | 'group' | 'followups' | 'communications' | 'consent'>('overview')

  const downloadProfilePdf = async (id: string, name: string) => {
    try {
      const res      = await apiClient.get(`/api/v1/crm/customers/${id}/profile.pdf`, { responseType: 'blob' })
      const filename = `customer-profile-${name.replace(/[^a-z0-9]/gi, '-').toLowerCase()}.pdf`
      const url      = URL.createObjectURL(new Blob([res.data], { type: 'application/pdf' }))
      const link     = document.createElement('a')
      link.href = url; link.download = filename
      document.body.appendChild(link); link.click()
      document.body.removeChild(link); URL.revokeObjectURL(url)
    } catch {
      // silent — PDF is non-critical enrichment
    }
  }

  // FIX: "the POPIA data-subject export isn't reachable from the UI" —
  // PopiaExportController implements exactly what POPIA Section 23
  // requires, but nothing in the UI called it; fulfilling a "what data do
  // you hold on me" request meant someone calling the API directly.
  // Deliberately NOT silent-fail like the profile PDF above — that one is
  // enrichment a user can live without noticing; this is a compliance
  // request a staff member is actively fulfilling for a customer, so a
  // failure needs to be visible, not swallowed.
  const [popiaError, setPopiaError] = useState<string | null>(null)
  const [popiaMenuOpen, setPopiaMenuOpen] = useState(false)
  const downloadPopiaExport = async (id: string, name: string, format: 'json' | 'pdf') => {
    setPopiaError(null); setPopiaMenuOpen(false)
    try {
      const path = format === 'pdf' ? `/api/v1/crm/customers/${id}/popia-export.pdf` : `/api/v1/crm/customers/${id}/popia-export`
      const res      = await apiClient.get(path, { responseType: 'blob' })
      const slug      = name.replace(/[^a-z0-9]/gi, '-').toLowerCase()
      const filename = `popia-export-${slug}-${new Date().toISOString().slice(0, 10)}.${format}`
      const mime     = format === 'pdf' ? 'application/pdf' : 'application/json'
      const url      = URL.createObjectURL(new Blob([res.data], { type: mime }))
      const link     = document.createElement('a')
      link.href = url; link.download = filename
      document.body.appendChild(link); link.click()
      document.body.removeChild(link); URL.revokeObjectURL(url)
    } catch (e) {
      setPopiaError(responseMessage(e) ?? 'Failed to generate POPIA export')
    }
  }

  return (
    <Overlay onClose={onClose}>
      <div ref={trapRef} className={`${styles.modal} ${styles.modalWide}`} role="dialog" aria-modal="true" aria-label={c.name}>

        <div className={styles.modalHeader}>
          <div className={styles.viewAvatarWrap}>
            <div className={styles.viewAvatar}>{initials(c.name)}</div>
            <div>
              <div className={styles.viewName}>{c.name}</div>
              <div className={styles.viewMeta}>
                <span className={`${styles.typeBadge} ${typeCfg.className}`}>{typeCfg.label}</span>
                <span className={`${styles.statusBadge} ${statusCfg.className}`}>
                  <statusCfg.Icon size={11} />{statusCfg.label}
                </span>
                <span className={styles.muted}>Added {formatDate(c.createdAt)}</span>
              </div>
            </div>
          </div>
          <Link to={recordPath(c.id)} className={styles.btnGhostSm} style={{ marginLeft: 'auto', marginRight: 8 }}>Open as page</Link>
          <button onClick={onClose} className={styles.closeBtn} aria-label="Close"><X size={20} /></button>
        </div>

        <StageSelector customerId={c.id} customerType={c.customerType} />

        {/* FIX: "view modal is getting long" — Consent/Follow-ups/
            Communications were all stacked inline (on top of the detail
            grid, tags, notes, and Customer 360), making the modal an
            ever-growing scroll. Activity Timeline already opened as its
            own separate view (onTimeline, unchanged below) — this applies
            that same decision consistently instead of leaving two
            different patterns (a separate view vs. inline collapsible
            panels) side by side. */}
        <div style={{ display: 'flex', gap: 4, borderBottom: '1px solid var(--hf-border)', marginBottom: 16 }}>
          {([
            { key: 'overview', label: 'Overview' },
            { key: 'contacts', label: 'Contacts' },
            { key: 'opportunities', label: 'Opportunities' },
            { key: 'group', label: 'Group' },
            { key: 'followups', label: 'Follow-ups' },
            { key: 'communications', label: 'Communications' },
            { key: 'consent', label: 'Consent' },
          ] as const).map(tab => (
            <button key={tab.key} onClick={() => setActiveTab(tab.key)}
              style={{
                padding: '8px 4px', marginRight: 16, background: 'none', border: 'none',
                borderBottom: activeTab === tab.key ? '2px solid var(--hf-info)' : '2px solid transparent',
                fontSize: 13, fontWeight: activeTab === tab.key ? 700 : 500,
                color: activeTab === tab.key ? 'var(--hf-info-text)' : 'var(--hf-text-muted)',
                cursor: 'pointer', fontFamily: 'inherit',
              }}>
              {tab.label}
            </button>
          ))}
        </div>

        {activeTab === 'overview' && (
          <>
            <div className={styles.detailGrid}>
              {c.email     && <Detail icon={Mail}     label="Email"      value={c.email} />}
              {c.phone     && <Detail icon={Phone}    label="Phone"      value={c.phone} />}
              {c.taxNumber && <Detail icon={Hash}     label="VAT Number" value={c.taxNumber} />}
              {c.leadSource && <Detail icon={Hash}    label="Source"     value={sourceLabel(c.leadSource)} />}
              {customFields.filter(cf => c.customFields?.[cf.key]).map(cf => <Detail key={cf.key} icon={Hash} label={cf.label} value={displayValue(cf, c.customFields?.[cf.key])} />)}
              {c.address && Object.values(c.address).some(Boolean) && (
                <Detail icon={MapPin} label="Address" fullWidth
                  value={[c.address.street, c.address.suburb, c.address.city,
                          c.address.province, c.address.postalCode].filter(Boolean).join(', ')}
                />
              )}
            </div>

            {/* Tags — same TagPicker used in the table row */}
            <div className={styles.section}>
              <div className={styles.sectionLabel}><Tag size={12} /> Tags</div>
              <div className={styles.tagList}>
                {c.tags.map(tag => {
                  const def = tagDef(tag)
                  return (
                    <span key={tag} className={styles.tag}>
                      <span style={{ width: 6, height: 6, borderRadius: '50%', background: def.color, flexShrink: 0, display: 'inline-block' }} />
                      {def.label}
                      <button className={styles.tagRemove} onClick={() => onRemoveTag(tag)} aria-label={`Remove ${def.label}`}>
                        <X size={9} />
                      </button>
                    </span>
                  )
                })}
                <TagPicker currentTags={c.tags} onAdd={onAddTag} onRemove={onRemoveTag} />
              </div>
            </div>

            {c.notes && (
              <div className={styles.notesBox}>
                <div className={styles.sectionLabel}><FileText size={12} /> Notes</div>
                <p className={styles.notesText}>{c.notes}</p>
              </div>
            )}

            {/* Customer 360 — linked bookings & invoice summary */}
            <Customer360Panel customerId={c.id} />
          </>
        )}

        {activeTab === 'contacts' && <ContactsPanel customerId={c.id} />}
        {activeTab === 'opportunities' && <OpportunitiesPanel customerId={c.id} />}
        {activeTab === 'group' && <CompanyGroupPanel customerId={c.id} />}
        {activeTab === 'followups' && <FollowUpPanel customerId={c.id} />}
        {activeTab === 'communications' && <CommunicationPanel customerId={c.id} />}
        {activeTab === 'consent' && <ConsentPanel customerId={c.id} />}

        <p className={styles.updatedLine}>Last updated {formatDateTime(c.updatedAt)}</p>

        {popiaError && (
          <div style={{
            display: 'flex', alignItems: 'flex-start', gap: 8,
            background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)',
            borderRadius: 8, padding: '8px 12px', fontSize: 12, color: 'var(--hf-danger-text)',
            marginBottom: 12,
          }} role="alert">
            <AlertCircle size={13} style={{ flexShrink: 0, marginTop: 1 }} />
            <span style={{ flex: 1, lineHeight: 1.4 }}>{popiaError}</span>
          </div>
        )}

        <div className={styles.modalFooter}>
          <button className={styles.btnGhostSm} onClick={onTimeline}>
            <Clock size={14} /> Activity timeline
          </button>
          <button
            className={styles.btnGhostSm}
            onClick={() => downloadProfilePdf(c.id, c.name)}
            title="Download customer profile as PDF">
            <FileDown size={14} /> Profile PDF
          </button>
          <div style={{ position: 'relative' }}>
            <button
              className={styles.btnGhostSm}
              onClick={() => setPopiaMenuOpen(o => !o)}
              title="Download the full POPIA Section 23 data subject export"
              aria-haspopup="menu"
              aria-expanded={popiaMenuOpen}>
              <FileDown size={14} /> POPIA Export <ChevronDown size={12} />
            </button>
            {popiaMenuOpen && (
              <div role="menu" style={{
                position: 'absolute', bottom: 'calc(100% + 6px)', left: 0,
                background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 10,
                boxShadow: '0 4px 16px rgba(0,0,0,.1)', minWidth: 160, zIndex: 200, overflow: 'hidden',
              }}>
                <button role="menuitem" onClick={() => downloadPopiaExport(c.id, c.name, 'pdf')}
                  style={{ display: 'block', width: '100%', padding: '9px 14px', background: 'none', border: 'none', cursor: 'pointer', textAlign: 'left', fontSize: 13, color: 'var(--hf-text)', borderBottom: '1px solid var(--hf-border-subtle)' }}
                  onMouseEnter={e => (e.currentTarget.style.background = 'var(--hf-surface-muted)')}
                  onMouseLeave={e => (e.currentTarget.style.background = 'none')}>
                  PDF (readable document)
                </button>
                <button role="menuitem" onClick={() => downloadPopiaExport(c.id, c.name, 'json')}
                  style={{ display: 'block', width: '100%', padding: '9px 14px', background: 'none', border: 'none', cursor: 'pointer', textAlign: 'left', fontSize: 13, color: 'var(--hf-text)' }}
                  onMouseEnter={e => (e.currentTarget.style.background = 'var(--hf-surface-muted)')}
                  onMouseLeave={e => (e.currentTarget.style.background = 'none')}>
                  JSON (machine-readable)
                </button>
              </div>
            )}
          </div>
          {onErase && (
            <button className={styles.btnGhostSm} onClick={onErase} title="Erase this person's personal data under POPIA (cannot be undone)">
              <Trash2 size={14} /> Erase data
            </button>
          )}
          <button className={styles.btnPrimary} onClick={onEdit}>
            <Pencil size={14} /> Edit Customer
          </button>
        </div>
      </div>
    </Overlay>
  )
}

// ─────────────────────────────────────────────────────────────────────────────
// CustomerFormModal (Add + Edit)
// ─────────────────────────────────────────────────────────────────────────────

function CustomerFormModal({
  mode, customer, form, fieldErrors, generalError, isPending, onSubmit, onCreateAnyway, onClose, f, customFields, customValues, onCustomChange,
}: {
  mode:         'add' | 'edit'
  customer?:    Customer
  form:         typeof EMPTY_FORM
  fieldErrors:  Record<string, string>
  generalError: string
  isPending:    boolean
  onSubmit:     () => void
  /** Set only when the server refused the name as too like an existing customer. */
  onCreateAnyway?: () => void
  onClose:      () => void
  f:            (k: string, v: string) => void
  customFields:   CustomField[]
  customValues:   Record<string, string>
  onCustomChange: (key: string, value: string) => void
}) {
  const trapRef = useFocusTrap(true)
  const title   = mode === 'add' ? 'Add Customer' : `Edit — ${customer?.name}`

  return (
    <Overlay onClose={onClose}>
      <div ref={trapRef} className={`${styles.modal} ${styles.modalWide}`} role="dialog" aria-modal="true" aria-label={title}>
        <div className={styles.modalHeader}>
          <h3 className={styles.modalTitle}>{title}</h3>
          <button onClick={onClose} className={styles.closeBtn} aria-label="Close"><X size={20} /></button>
        </div>

        <div className={styles.formGrid}>
          <div className={styles.formFieldFull}>
            <FLabel required>Company / Contact Name</FLabel>
            <input className={inputCls(fieldErrors, 'name')} value={form.name}
              onChange={e => f('name', e.target.value)} placeholder="Tau Mining (Pty) Ltd" autoFocus />
            <FError msg={fieldErrors.name} />
          </div>

          <div>
            <FLabel>Type</FLabel>
            <select className={styles.select} value={form.customerType} disabled={mode === 'edit'}
              title={mode === 'edit' ? 'Use Convert to customer / Move back to lead to change the type' : undefined}
              onChange={e => f('customerType', e.target.value)}>
              <option value="CUSTOMER">Customer</option>
              <option value="LEAD">Lead</option>
            </select>
          </div>

          <div>
            <FLabel>Where did they come from?</FLabel>
            <select className={styles.select} aria-label="Lead source" value={form.leadSource}
              onChange={e => f('leadSource', e.target.value)}>
              <option value="">Not recorded</option>
              {LEAD_SOURCES.map(s => <option key={s.id} value={s.id}>{s.label}</option>)}
            </select>
          </div>

          {mode === 'edit' && (
            <div>
              <FLabel>Status</FLabel>
              <select className={styles.select} value={form.status}
                onChange={e => f('status', e.target.value)}>
                <option value="ACTIVE">Active</option>
                <option value="INACTIVE">Inactive</option>
                <option value="BLOCKED">Blocked</option>
              </select>
            </div>
          )}

          <div>
            <FLabel>Email</FLabel>
            <input type="email" className={inputCls(fieldErrors, 'email')} value={form.email}
              onChange={e => f('email', e.target.value)} placeholder="contact@company.co.za" />
            <FError msg={fieldErrors.email} />
          </div>

          <div>
            <FLabel>Phone</FLabel>
            <input className={inputCls(fieldErrors, 'phone')} value={form.phone}
              onChange={e => f('phone', e.target.value.replace(/[^\d\s\-+]/g, ''))}
              placeholder="+27 82 341 5567" />
            <FError msg={fieldErrors.phone} />
          </div>

          <div>
            <FLabel>VAT Number</FLabel>
            <input className={inputCls(fieldErrors, 'taxNumber')} value={form.taxNumber}
              onChange={e => f('taxNumber', e.target.value.replace(/\D/g, '').slice(0, 10))}
              placeholder="4198765432" inputMode="numeric" />
            <FError msg={fieldErrors.taxNumber} />
          </div>

          <div className={styles.formFieldFull}>
            <FLabel>Notes</FLabel>
            <textarea className={styles.textarea} value={form.notes}
              onChange={e => f('notes', e.target.value)}
              placeholder="Key account, prefers invoice on the 25th…" rows={2} />
          </div>

          {customFields.length > 0 && (
            <div className={styles.formFieldFull}>
              <CustomFieldInputs fields={customFields} values={customValues} onChange={onCustomChange} />
            </div>
          )}

          <div className={styles.formFieldFull}>
            <div className={styles.sectionDivider}>Address</div>
          </div>

          <div className={styles.formFieldFull}>
            <FLabel>Street</FLabel>
            <input className={styles.input} value={form.street}
              onChange={e => f('street', e.target.value)} placeholder="45 Mine Road" />
          </div>

          <div>
            <FLabel>Suburb</FLabel>
            <input className={styles.input} value={form.suburb}
              onChange={e => f('suburb', e.target.value)} placeholder="Carletonville" />
          </div>

          <div>
            <FLabel>City</FLabel>
            <input className={styles.input} value={form.city}
              onChange={e => f('city', e.target.value)} placeholder="Merafong" />
          </div>

          <div>
            <FLabel>Province</FLabel>
            <select className={styles.select} value={form.province}
              onChange={e => f('province', e.target.value)}>
              <option value="">Select province…</option>
              {SA_PROVINCES.map(p => <option key={p} value={p}>{p}</option>)}
            </select>
          </div>

          <div>
            <FLabel>Postal Code</FLabel>
            <input className={inputCls(fieldErrors, 'postalCode')} value={form.postalCode}
              onChange={e => f('postalCode', e.target.value.replace(/\D/g, '').slice(0, 4))}
              placeholder="2499" inputMode="numeric" maxLength={4} />
            <FError msg={fieldErrors.postalCode} />
          </div>
        </div>

        {generalError && <ErrorBanner msg={generalError} />}

        <div className={styles.modalFooter}>
          <button className={styles.btnOutline} onClick={onClose} disabled={isPending}>Cancel</button>
          {onCreateAnyway && (
            <button className={styles.btnOutline} onClick={onCreateAnyway} disabled={isPending}>Create anyway</button>
          )}
          <button className={styles.btnPrimary} onClick={onSubmit} disabled={isPending}>
            {isPending
              ? (mode === 'add' ? 'Creating…' : 'Saving…')
              : (mode === 'add' ? 'Create Customer' : 'Save Changes')}
          </button>
        </div>
      </div>
    </Overlay>
  )
}

// ─────────────────────────────────────────────────────────────────────────────
// DeleteModal
// ─────────────────────────────────────────────────────────────────────────────

function DeleteModal({ customer, isPending, error, onConfirm, onCancel }: {
  customer: Customer; isPending: boolean; error: string
  onConfirm: () => void; onCancel: () => void
}) {
  const trapRef = useFocusTrap(true)
  return (
    <Overlay onClose={onCancel}>
      <div ref={trapRef} className={`${styles.modal} ${styles.modalNarrow}`} role="alertdialog" aria-modal="true" aria-label="Delete customer">
        <div className={styles.deleteIcon}><AlertTriangle size={24} style={{ color: 'var(--hf-orange-text)' }} /></div>
        <h3 className={styles.deleteTitle}>Delete Customer?</h3>
        <div className={styles.deleteChip}>
          <div className={styles.avatar} style={{ width: 28, height: 28, fontSize: 11 }}>
            {initials(customer.name)}
          </div>
          <span>{customer.name}</span>
        </div>
        <p className={styles.deleteBody}>
          This customer will be soft-deleted and can be restored from the <strong>Deleted</strong> tab.
          Active bookings or invoices will remain intact.
        </p>
        {error && <ErrorBanner msg={error} />}
        <div className={styles.modalFooter}>
          <button className={styles.btnOutline} onClick={onCancel} disabled={isPending}>Cancel</button>
          <button className={styles.btnDelete} onClick={onConfirm} disabled={isPending}>
            {isPending ? 'Deleting…' : 'Yes, Delete'}
          </button>
        </div>
      </div>
    </Overlay>
  )
}

// ─────────────────────────────────────────────────────────────────────────────
// ErasureModal — POPIA right to erasure. The person must type the customer's name.
// ─────────────────────────────────────────────────────────────────────────────

function ErasureModal({ customer, isPending, error, onConfirm, onCancel }: {
  customer: Customer; isPending: boolean; error: string
  onConfirm: (typedName: string) => void; onCancel: () => void
}) {
  const trapRef = useFocusTrap(true)
  const [typed, setTyped] = useState('')
  const matches = confirmsErasure(customer.name, typed)
  return (
    <Overlay onClose={onCancel}>
      <div ref={trapRef} className={`${styles.modal} ${styles.modalNarrow}`} role="alertdialog" aria-modal="true" aria-label="Erase customer data">
        <div className={styles.deleteIcon}><AlertTriangle size={24} style={{ color: 'var(--hf-danger-text)' }} /></div>
        <h3 className={styles.deleteTitle}>Erase personal data?</h3>
        <div className={styles.deleteChip}>
          <div className={styles.avatar} style={{ width: 28, height: 28, fontSize: 11 }}>{initials(customer.name)}</div>
          <span>{customer.name}</span>
        </div>
        <p className={styles.deleteBody}>
          This wipes the name, contact details, address, VAT number, notes, tags, contacts, logged communications and timeline details.
          Invoices and bookings stay, pointing at an anonymous record. <strong>It cannot be undone and the customer cannot be restored.</strong>
          Not allowed while there are active bookings, branches or unpaid invoices.
        </p>
        <label style={{ display: 'grid', gap: 4, fontSize: 13, margin: '8px 0' }}>
          Type the customer's name to confirm
          <input aria-label="Type the customer name to confirm" className={styles.select} value={typed} onChange={e => setTyped(e.target.value)} autoComplete="off" />
        </label>
        {error && <ErrorBanner msg={error} />}
        <div className={styles.modalFooter}>
          <button className={styles.btnOutline} onClick={onCancel} disabled={isPending}>Cancel</button>
          <button className={styles.btnDelete} onClick={() => onConfirm(typed)} disabled={isPending || !matches}>
            {isPending ? 'Erasing…' : 'Erase permanently'}
          </button>
        </div>
      </div>
    </Overlay>
  )
}

// ─────────────────────────────────────────────────────────────────────────────
// TimelineModal
// ─────────────────────────────────────────────────────────────────────────────

function TimelineModal({ customer, activities, isLoading, noteText, onNoteChange, isAddingNote, onAddNote, onClose }: {
  customer:     Customer
  activities:   CustomerActivity[]
  isLoading:    boolean
  noteText:     string
  onNoteChange: (v: string) => void
  isAddingNote: boolean
  onAddNote:    () => void
  onClose:      () => void
}) {
  const trapRef = useFocusTrap(true)
  return (
    <Overlay onClose={onClose}>
      <div ref={trapRef} className={`${styles.modal} ${styles.modalWide}`} role="dialog" aria-modal="true" aria-label="Activity timeline">
        <div className={styles.modalHeader}>
          <div>
            <h3 className={styles.modalTitle}>Activity Timeline</h3>
            <p className={styles.modalSubtitle}>{customer.name}</p>
          </div>
          <button onClick={onClose} className={styles.closeBtn} aria-label="Close"><X size={20} /></button>
        </div>

        <div className={styles.noteBox}>
          <textarea
            className={styles.noteTextarea}
            value={noteText}
            onChange={e => onNoteChange(e.target.value)}
            placeholder="Add a note — e.g. 'Called Sipho to follow up on quote Q-0042…'"
            rows={2}
            maxLength={5000}
          />
          <button
            className={styles.btnPrimary}
            onClick={onAddNote}
            disabled={isAddingNote || !noteText.trim()}
            style={{ alignSelf: 'flex-end' }}>
            {isAddingNote ? 'Adding…' : 'Add Note'}
          </button>
        </div>

        <div className={styles.timeline}>
          {isLoading ? (
            <div className={styles.stateCenter} style={{ padding: 40 }}>
              <div className={styles.spinner} />
            </div>
          ) : activities.length === 0 ? (
            <p className={styles.muted} style={{ padding: '20px 0', textAlign: 'center' }}>
              No activity recorded yet.
            </p>
          ) : activities.map((a, i) => (
            <div key={a.id} className={styles.timelineItem}>
              <div className={`${styles.timelineDot} ${(styles as Record<string, string>)[`dot_${a.activityType}`] ?? ''}`} />
              {i < activities.length - 1 && <div className={styles.timelineLine} />}
              <div className={styles.timelineContent}>
                <div className={styles.timelineLabel}>
                  {ACTIVITY_LABELS[a.activityType] ?? a.activityType}
                </div>
                {a.note && <p className={styles.timelineNote}>{a.note}</p>}
                {a.payload && a.activityType === 'STATUS_CHANGED' && (
                  <p className={styles.timelineDetail}>
                    {String((a.payload as { from?: unknown }).from)} → {String((a.payload as { to?: unknown }).to)}
                  </p>
                )}
                <time className={styles.timelineTime}>{formatDateTime(a.createdAt)}</time>
              </div>
            </div>
          ))}
        </div>
      </div>
    </Overlay>
  )
}

// ─────────────────────────────────────────────────────────────────────────────
// Shared primitives
// ─────────────────────────────────────────────────────────────────────────────

function Overlay({ children, onClose }: { children: React.ReactNode; onClose: () => void }) {
  return (
    <div className={styles.overlay} onClick={e => { if (e.target === e.currentTarget) onClose() }}>
      {children}
    </div>
  )
}

function Detail({ icon: Icon, label, value, fullWidth = false }: {
  icon: LucideIcon; label: string; value: string; fullWidth?: boolean
}) {
  return (
    <div className={`${styles.detailCard} ${fullWidth ? styles.detailCardFull : ''}`}>
      <div className={styles.detailLabel}><Icon size={12} />{label}</div>
      <div className={styles.detailValue}>{value}</div>
    </div>
  )
}

function FLabel({ children, required }: { children: React.ReactNode; required?: boolean }) {
  return (
    <label className={styles.flabel}>
      {children}{required && <span className={styles.required}>*</span>}
    </label>
  )
}

function FError({ msg }: { msg?: string }) {
  if (!msg) return null
  return <div className={styles.ferror}><AlertCircle size={12} />{msg}</div>
}

function ErrorBanner({ msg }: { msg: string }) {
  return (
    <div className={styles.errorBanner} role="alert">
      <AlertCircle size={15} style={{ flexShrink: 0 }} />{msg}
    </div>
  )
}

const inputCls = (errors: Record<string, string>, key: string) =>
  `${styles.input} ${errors[key] ? styles.inputError : ''}`
