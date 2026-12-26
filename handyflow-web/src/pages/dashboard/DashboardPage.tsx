import { useState, useEffect, useRef } from 'react'
import { useQuery } from '@tanstack/react-query'
import { useNavigate } from 'react-router-dom'
import { Users, FileText, Package, Clock, Bell, Settings, ChevronDown, Search, ExternalLink, User, Lock, CreditCard, LogOut, TrendingUp, ChevronRight, Building2, Shield, Fuel, HardHat, Car, Briefcase, BookOpen, Calculator, Calendar, HeartPulse, PartyPopper, FilePen, Wallet, Palette, Headphones, CheckSquare, Megaphone, UserCheck, ShoppingCart, Truck, Receipt, Scale, Landmark, Handshake, Warehouse, ClipboardCheck, ShieldCheck, Wheat, GraduationCap, CalendarClock, Banknote, UserSearch, Wrench, FileSearch } from 'lucide-react'
import { apiClient } from '../../api/client'
import { useAuthStore } from '../../store/auth.store'
import type { Subscription } from '../../types/billing.types'
import { NotificationDrawer } from '../../components/layout/NotificationDrawer'

interface AppTile {
  key: string
  name: string
  description: string
  icon: React.ElementType
  bg: string
  iconColor: string
  route: string
}

// ─────────────────────────────────────────────────────────────────────────────
// MODULE_REGISTRY
// Keys MUST match moduleKey values returned by GET /api/v1/billing/modules/mine
// Missing keys are silently filtered out — that's why tiles don't appear.
// ─────────────────────────────────────────────────────────────────────────────
const MODULE_REGISTRY: Record<string, AppTile> = {
  // ── Core (always shown — not gated by billing API) ────────────────────────
  crm:         { key: 'crm',         name: 'CRM',            description: 'Customers & contacts',          icon: Users,        bg: 'var(--hf-info-soft-strong)', iconColor: 'var(--hf-info-text)', route: '/customers'    },
  catalogue:   { key: 'catalogue',   name: 'Catalogue',      description: 'Products & services',           icon: Package,      bg: 'var(--hf-violet-soft-strong)', iconColor: 'var(--hf-violet-text)', route: '/catalogue'    },

  // ── Billing-gated modules ─────────────────────────────────────────────────
  invoicing:   { key: 'invoicing',   name: 'Invoicing',      description: 'Quotes & invoices',             icon: FileText,     bg: 'var(--hf-success-soft-strong)', iconColor: 'var(--hf-success-text-strong)', route: '/invoices'     },
  accounting:  { key: 'accounting',  name: 'Accounting',     description: 'Accounts & reports',            icon: Calculator,   bg: 'var(--hf-success-soft)', iconColor: 'var(--hf-success-text)', route: '/accounting'   },
  security:    { key: 'security',    name: 'Security',       description: 'Guards, sites & QR patrols',   icon: Shield,       bg: 'var(--hf-success-soft)', iconColor: 'var(--hf-accent-text)', route: '/security'     },
  fuel:        { key: 'fuel',        name: 'Fuel',           description: 'Tanks, dispatch & deliveries', icon: Fuel,         bg: 'var(--hf-warning-soft-strong)', iconColor: 'var(--hf-warning-text)', route: '/fuel'         },
  facilities:  { key: 'facilities',  name: 'Facilities',     description: 'Sites, assets & work orders',  icon: Wrench,       bg: 'var(--hf-info-soft-strong)', iconColor: 'var(--hf-info-text)', route: '/facilities'   },
  facilitiesmanagement: { key: 'facilitiesmanagement', name: 'Facilities Management', description: 'Client sites, work orders & shared documents', icon: Wrench, bg: 'var(--hf-info-soft-strong)', iconColor: 'var(--hf-info-text)', route: '/facilitiesmanagement' },
  earthmoving: { key: 'earthmoving', name: 'Earthmoving',    description: 'Assets & operators',           icon: HardHat,      bg: 'var(--hf-warning-soft)', iconColor: 'var(--hf-warning-text-deep)', route: '/earthmoving'  },
  property:    { key: 'property',    name: 'Property',       description: 'Units, leases & rent',         icon: Building2,    bg: 'var(--hf-violet-soft-strong)', iconColor: 'var(--hf-violet-text)', route: '/property'     },
  fleet:       { key: 'fleet',       name: 'Fleet',          description: 'Vehicles & trips',             icon: Car,          bg: 'var(--hf-sky-soft-strong)', iconColor: 'var(--hf-sky-text-strong)', route: '/fleet'        },
  hr:          { key: 'hr',          name: 'HR & Payroll',   description: 'Employees & pay runs',         icon: Briefcase,    bg: 'var(--hf-danger-soft)', iconColor: 'var(--hf-danger-text-strong)', route: '/hr'           },
  bookings:    { key: 'bookings',    name: 'Bookings',       description: 'Appointments & scheduling',    icon: Calendar,     bg: 'var(--hf-orange-soft)', iconColor: 'var(--hf-orange-text)', route: '/bookings'     },
  clinic:      { key: 'clinic',      name: 'Clinic',         description: 'Patients & consultations',     icon: HeartPulse,   bg: 'var(--hf-danger-soft)', iconColor: 'var(--hf-danger-text-strong)', route: '/clinic'       },
  events:      { key: 'events',      name: 'Events',         description: 'Ticketing & QR check-in',      icon: PartyPopper,  bg: 'var(--hf-sky-soft)', iconColor: 'var(--hf-sky-text)', route: '/events'       },
  contracting: { key: 'contracting', name: 'Contracting',    description: 'Contracts & OTP signing',      icon: FilePen,      bg: 'var(--hf-sky-soft)', iconColor: 'var(--hf-sky-text)', route: '/contracts'    },
  expenses:    { key: 'expenses',    name: 'Expenses',       description: 'Staff expense claims',         icon: Wallet,       bg: 'var(--hf-violet-soft)', iconColor: 'var(--hf-violet-text)', route: '/expenses'     },
  creative:    { key: 'creative',    name: 'Creative',       description: 'Design jobs & proofs',         icon: Palette,      bg: 'var(--hf-violet-soft)', iconColor: 'var(--hf-violet-text)', route: '/creative'     },
  desk:        { key: 'desk',        name: 'Desk Support',   description: 'Helpdesk & SLA tracking',      icon: Headphones,   bg: 'var(--hf-sky-soft)', iconColor: 'var(--hf-sky-text-strong)', route: '/desk'         },
  tasks:       { key: 'tasks',       name: 'Tasks',          description: 'Kanban boards & time logs',    icon: CheckSquare,  bg: 'var(--hf-success-soft)', iconColor: 'var(--hf-success-text)', route: '/tasks'        },
  marketing:   { key: 'marketing',   name: 'Marketing',      description: 'Email campaigns & contacts',   icon: Megaphone,    bg: 'var(--hf-orange-soft)', iconColor: 'var(--hf-orange-text)', route: '/marketing'    },
  recruiter:   { key: 'recruiter',   name: 'Recruiter',      description: 'Jobs, pipeline & hiring',      icon: UserCheck,    bg: 'var(--hf-success-soft)', iconColor: 'var(--hf-success-text)', route: '/recruiter'    },
  pos:         { key: 'pos',         name: 'POS & Stock',    description: 'Point of sale & inventory',    icon: ShoppingCart, bg: 'var(--hf-info-soft)', iconColor: 'var(--hf-info-text)', route: '/pos'          },
  bookkeeping: { key: 'bookkeeping', name: 'Bookkeeping',    description: 'Client books, bank lines & billing', icon: BookOpen,   bg: 'var(--hf-info-soft)', iconColor: 'var(--hf-info-text)', route: '/bookkeeping'  },
  legalpractice: { key: 'legalpractice', name: 'Legal Practice', description: 'Matters, time, trust & fee invoices', icon: Scale, bg: 'var(--hf-indigo-soft)', iconColor: 'var(--hf-indigo-text)', route: '/legal-practice' },
  insurance:   { key: 'insurance',   name: 'Insurance',      description: 'Your own policies & renewals',  icon: ShieldCheck,  bg: 'var(--hf-success-soft)', iconColor: 'var(--hf-success-text-strong)', route: '/insurance' },
  insurancebrokerage: { key: 'insurancebrokerage', name: 'Insurance Brokerage', description: 'Clients, insurers, policies & commission', icon: Handshake, bg: 'var(--hf-violet-soft)', iconColor: 'var(--hf-violet-text-strong)', route: '/insurance-brokerage' },
  accountant:  { key: 'accountant',  name: 'Accountant',     description: 'Clients, SARS & billing',      icon: BookOpen,     bg: 'var(--hf-info-soft)', iconColor: 'var(--hf-primary-text)', route: '/accountant'   },
  collectionsagency: { key: 'collectionsagency', name: 'Collections Agency', description: 'Client portfolios, placement & trust ledger', icon: Handshake, bg: 'var(--hf-violet-soft)', iconColor: 'var(--hf-violet-text-strong)', route: '/collections-agency' },
  warehousing: { key: 'warehousing', name: 'Warehousing', description: '3PL stock, shipments & billing', icon: Warehouse, bg: 'var(--hf-accent-soft)', iconColor: 'var(--hf-accent-text-strong)', route: '/warehousing' },
  legalcompliance: { key: 'legalcompliance', name: 'Legal & Compliance', description: 'Obligations, litigation & POPIA', icon: Scale, bg: 'var(--hf-indigo-soft)', iconColor: 'var(--hf-indigo-text)', route: '/legalcompliance' },
  compliancetender: { key: 'compliancetender', name: 'Business Compliance & Tender', description: 'CIPC, SARS, PSIRA registrations & tender workspace', icon: ClipboardCheck, bg: 'var(--hf-sky-soft-strong)', iconColor: 'var(--hf-sky-text-strong)', route: '/compliancetender' },
  complianceservices: { key: 'complianceservices', name: 'Compliance Services', description: 'Manage compliance and tender work for your client companies', icon: Building2, bg: 'var(--hf-success-soft)', iconColor: 'var(--hf-success-text-strong)', route: '/complianceservices' },
  'internal-audit': { key: 'internal-audit', name: 'Internal Audit', description: 'Risk-based audit planning, annual plan and engagement management', icon: ShieldCheck, bg: 'var(--hf-surface-sunken)', iconColor: 'var(--hf-text-secondary)', route: '/internal-audit' },
  trainingprovider: { key: 'trainingprovider', name: 'Training Provider', description: 'Courses, sessions & certificates', icon: GraduationCap, bg: 'var(--hf-warning-soft)', iconColor: 'var(--hf-warning-text-strong)', route: '/training-provider' },
  bookingagency: { key: 'bookingagency', name: 'Booking Agency', description: 'Resources, offerings, bookings & client invoicing', icon: CalendarClock, bg: 'var(--hf-sky-soft)', iconColor: 'var(--hf-sky-text-strong)', route: '/booking-agency' },
  payrollbureau: { key: 'payrollbureau', name: 'Payroll Bureau', description: 'Client employees, pay runs, deadlines & fee notes', icon: Banknote, bg: 'var(--hf-success-soft)', iconColor: 'var(--hf-success-text-strong)', route: '/payroll-bureau' },
  recruitmentagency: { key: 'recruitmentagency', name: 'Recruitment Agency', description: 'Candidate pool, requisitions & placements', icon: UserSearch, bg: 'var(--hf-orange-soft)', iconColor: 'var(--hf-orange-text-strong)', route: '/recruitment-agency' },
  externalaudit: { key: 'externalaudit', name: 'External Audit', description: 'For a business being audited: invite auditors, link your audit firm, answer requests and queries', icon: FileSearch, bg: 'var(--hf-info-soft)', iconColor: 'var(--hf-info-text)', route: '/external-audit' },
  auditpractice: { key: 'auditpractice', name: 'Auditor Practice', description: 'For audit firms: clients, engagements, workpapers, methodology & quality', icon: FileSearch, bg: 'var(--hf-info-soft)', iconColor: 'var(--hf-info-text)', route: '/auditor-practice' },
  training: { key: 'training', name: 'Training & L&D', description: 'Employee courses & certifications', icon: BookOpen, bg: 'var(--hf-success-soft)', iconColor: 'var(--hf-success-text)', route: '/training' },
  agriculture: { key: 'agriculture', name: 'Agriculture', description: 'Farms, livestock, health, breeding & feed', icon: Wheat, bg: 'var(--hf-success-soft)', iconColor: 'var(--hf-success-text-strong)', route: '/agriculture' },
  debtcollection: { key: 'debtcollection',  name: 'Debt Collection', description: 'Cases, contact trail & payment plans', icon: Landmark, bg: 'var(--hf-orange-soft)', iconColor: 'var(--hf-orange-text-strong)', route: '/debtcollection',

},

  // ── Previously missing — added to match API moduleKey values ─────────────
  // JWT has SCM_READ, SCM_ORDER, SCM_ADMIN, SCM_INVENTORY, SCM_INVOICE → supply_chain
  supply_chain: { key: 'supply_chain', name: 'Supply Chain', description: 'Suppliers, POs & inventory',    icon: Truck,        bg: 'var(--hf-warning-soft-strong)', iconColor: 'var(--hf-warning-text)', route: '/supply-chain' },

  // JWT has PM_READ, PM_WRITE, PM_APPROVE → projects
  projects:    { key: 'projects',    name: 'Projects',       description: 'Gantt, budget & field ops',    icon: HardHat,      bg: 'var(--hf-info-soft-strong)', iconColor: 'var(--hf-primary-text)', route: '/projects'     },

  // JWT has AP_MANAGE, AP_READ → ap
  ap:          { key: 'ap',          name: 'Accounts Payable', description: 'Supplier invoices & payments', icon: Receipt,      bg: 'var(--hf-success-soft)', iconColor: 'var(--hf-success-text)', route: '/ap'           },
}

const DAY_NAMES = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday']

// NEW: replaces the hardcoded "Good morning" — picks a time-of-day- and
// day-aware greeting. Deterministic on purpose: the pick uses day-of-year
// as its seed, not Math.random(), so refreshing the page mid-session
// always shows the SAME phrase (same day + same hour bucket => same
// index), while the phrase still naturally rotates day to day and
// switches the moment the clock crosses into a new bucket. Weekend
// flavor only blends into the morning/afternoon buckets — "Happy
// Saturday" at 2am doesn't make sense, so evening/night stay mood-based
// regardless of weekday.
function getGreeting(firstName: string | undefined): string {
  const now  = new Date()
  const day  = now.getDay()
  const hour = now.getHours()
  const isWeekend = day === 0 || day === 6
  const dayOfYear = Math.floor(
    (now.getTime() - new Date(now.getFullYear(), 0, 0).getTime()) / 86_400_000
  )
  const name = firstName ? `, ${firstName}` : ''

  let options: string[]

  if (hour < 5) {
    options = [`Burning the midnight oil${name}`, `Still up${name}?`, `Night owl hours${name}`]
  } else if (hour < 8) {
    options = [`Early start${name}`, `Rise and grind${name}`, `Coffee time${name}`]
  } else if (hour < 12) {
    options = isWeekend
      ? [`Happy ${DAY_NAMES[day]}${name}`, `Good morning${name}`, `Lazy ${DAY_NAMES[day]} morning${name}`]
      : [`Good morning${name}`, `Morning${name}`, `Hope your day's off to a good start${name}`]
  } else if (hour < 17) {
    options = isWeekend
      ? [`Happy ${DAY_NAMES[day]}${name}`, `Good afternoon${name}`, `Enjoying the ${DAY_NAMES[day]}${name}`]
      : [`Good afternoon${name}`, `Good day${name}`, `Halfway through the day${name}`]
  } else if (hour < 21) {
    options = [`Good evening${name}`, `Evening${name}`, `Winding down${name}?`]
  } else {
    options = [`Burning the midnight oil${name}`, `Working late${name}?`, `Night shift${name}`]
  }

  return options[dayOfYear % options.length]
}

function AppTileCard({ app, onClick }: { app: AppTile; onClick: () => void }) {
  const [hovered, setHovered] = useState(false)
  return (
    <button
      onClick={onClick}
      onMouseEnter={() => setHovered(true)}
      onMouseLeave={() => setHovered(false)}
      style={{
        background: hovered ? 'var(--hf-surface-muted)' : 'var(--hf-surface)',
        border: `1.5px solid ${hovered ? 'var(--hf-primary)' : 'var(--hf-primary-border)'}`,
        borderRadius: 16,
        padding: '28px 16px 20px',
        display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 10,
        cursor: 'pointer', position: 'relative',
        transform: hovered ? 'translateY(-3px)' : 'translateY(0)',
        boxShadow: hovered ? '0 8px 24px rgba(27,58,107,0.12)' : '0 1px 4px rgba(0,0,0,0.04)',
        transition: 'all 0.18s ease',
        textAlign: 'center', width: '100%',
      }}
    >
      {hovered && <ExternalLink size={12} style={{ color: 'var(--hf-text-faint)', position: 'absolute', top: 12, right: 12 }} />}
      <div style={{ width: 56, height: 56, borderRadius: 16, background: app.bg, display: 'flex', alignItems: 'center', justifyContent: 'center', boxShadow: `0 2px 8px ${app.bg}` }}>
        <app.icon size={26} style={{ color: app.iconColor }} />
      </div>
      <div>
        <p style={{ fontSize: 14, fontWeight: 700, color: 'var(--hf-text)', margin: '0 0 3px' }}>{app.name}</p>
        <p style={{ fontSize: 12, color: 'var(--hf-text-faint)', margin: 0, lineHeight: 1.4 }}>{app.description}</p>
      </div>
    </button>
  )
}

export function DashboardPage() {
  const navigate = useNavigate()
  const { user, logout } = useAuthStore()
  const [notifDrawerOpen, setNotifDrawerOpen] = useState(false)
  const [profileOpen, setProfileOpen] = useState(false)
  const profileRef = useRef<HTMLDivElement>(null)

  // FIX: "fix notifications on the dashboard" — this page had its own,
  // completely separate notification implementation (MOCK_NOTIFICATIONS,
  // its own dropdown, its own click handler that just flipped local mock
  // state and never navigated anywhere) — entirely disconnected from the
  // real one in ModuleLayout. Now shares the exact same drawer component
  // and the exact same unread-count query key, so there's one
  // notification system in the app, not two.
  const { data: unreadData } = useQuery<{ unreadCount: number }>({
    queryKey: ['notifications-unread-count'],
    queryFn: async () => (await apiClient.get('/api/v1/notifications/unread-count')).data,
    refetchInterval: 60_000,
  })
  const unreadCount = unreadData?.unreadCount ?? 0

  useEffect(() => {
    function handler(e: MouseEvent) {
      if (profileRef.current && !profileRef.current.contains(e.target as Node)) setProfileOpen(false)
    }
    document.addEventListener('mousedown', handler)
    return () => document.removeEventListener('mousedown', handler)
  }, [])

  const { data: billing } = useQuery<{ next: { from: string; total: { incVat: string } } | null }>({
    queryKey: ['billing-overview'],
    queryFn: async () => (await apiClient.get('/api/v1/billing/overview')).data,
  })

  const { data: subscription } = useQuery<Subscription>({
    queryKey: ['subscription'],
    queryFn: async () => (await apiClient.get('/api/v1/billing/subscription')).data,
  })

  const { data: customersData } = useQuery({
    queryKey: ['dashboard-customers'],
    queryFn: async () => { const res = await apiClient.get('/api/v1/crm/customers?size=100'); return res.data.content as { id: string; createdAt: string }[] },
  })
  const { data: quotesData } = useQuery({
    queryKey: ['dashboard-quotes'],
    queryFn: async () => { const res = await apiClient.get('/api/v1/invoicing/quotes?size=100'); return res.data.content as { id: string; status: string; total: number }[] },
  })
  const { data: invoicesData } = useQuery({
    queryKey: ['dashboard-invoices'],
    queryFn: async () => { const res = await apiClient.get('/api/v1/invoicing/invoices?size=100'); return res.data.content as { id: string; status: string; total: number; createdAt: string }[] },
  })

  const now           = new Date()
  const startOfMonth  = new Date(now.getFullYear(), now.getMonth(), 1)
  const customers     = customersData || []
  const quotes        = quotesData    || []
  const invoices      = invoicesData  || []
  const customerCount      = customers.length
  const customersThisMonth = customers.filter(c => new Date(c.createdAt) >= startOfMonth).length
  const activeQuotes   = quotes.filter(q => ['DRAFT', 'SENT'].includes(q.status)).length
  const invoicedQuotes = quotes.filter(q => q.status === 'INVOICED').length
  const revenueMTD     = invoices.filter(i => i.status === 'PAID' && new Date(i.createdAt) >= startOfMonth).reduce((s, i) => s + (i.total || 0), 0)
  const totalQuoted    = quotes.reduce((s, q) => s + (q.total || 0), 0)

  const { data: tenantModules = [] } = useQuery<{ moduleKey: string; accessible: boolean }[]>({
    queryKey: ['tenant-modules-dashboard'],
    queryFn: async () => { const r = await apiClient.get('/api/v1/billing/modules/mine'); return r.data || [] },
    staleTime: 5 * 60 * 1000,
  })

  // Free core always shows regardless of billing API response
  // Free core (decision M1): CRM, Catalogue and Invoicing. Same list as moduleRules.FREE_CORE.
  const CORE_ALWAYS = ['crm', 'catalogue', 'invoicing']
  const apiModuleKeys = new Set(tenantModules.filter(m => m.accessible).map(m => m.moduleKey))
  const allActiveKeys = [...CORE_ALWAYS, ...Array.from(apiModuleKeys)]
  const activeApps = allActiveKeys
    .filter(key => MODULE_REGISTRY[key])   // silently drops keys not in registry
    .map(key => MODULE_REGISTRY[key])

  const today = new Date().toLocaleDateString('en-ZA', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' })

  const stats = [
    { label: 'Customers',     value: customerCount,  sub: customersThisMonth > 0 ? `↑ ${customersThisMonth} this month` : 'No new this month', positive: customersThisMonth > 0, icon: Users,       bg: 'var(--hf-info-soft)', iconColor: 'var(--hf-info-text)' },
    { label: 'Active quotes', value: activeQuotes,   sub: invoicedQuotes > 0 ? `${invoicedQuotes} invoiced` : 'None invoiced yet',                                                icon: FileText,    bg: 'var(--hf-success-soft)', iconColor: 'var(--hf-success-text)' },
    { label: 'Revenue MTD',   value: revenueMTD > 0 ? `R ${(revenueMTD / 1000).toFixed(0)}K` : 'R 0', sub: totalQuoted > 0 ? `R ${(totalQuoted / 1000).toFixed(0)}K quoted` : 'No quotes yet',   icon: TrendingUp,  bg: 'var(--hf-warning-soft)', iconColor: 'var(--hf-warning-text)' },
    // FIX: this was 'Active apps' with the same count already shown right
    // below in the Your Apps section header ("N active apps on your
    // plan") — a duplicate sitting directly above its own duplicate.
    // The date and amount of the next invoice are genuinely new information instead, and isn't
    // shown anywhere else now that the detailed subscription card was
    // simplified to a link-out prompt.
    subscription?.status === 'PILOT'
      ? { label: 'Pilot days',    value: subscription?.pilotDaysRemaining ?? '—', sub: subscription?.pilotEndsAt ? `Ends ${new Date(subscription.pilotEndsAt).toLocaleDateString('en-ZA')}` : 'Loading…', icon: Clock, bg: 'var(--hf-danger-soft)', iconColor: 'var(--hf-danger-text-strong)' }
      : { label: 'Next invoice',  value: billing?.next ? new Date(billing.next.from).toLocaleDateString('en-ZA', { day: 'numeric', month: 'short' }) : '—', sub: billing?.next ? `R ${Number(billing.next.total.incVat).toLocaleString('en-ZA', { minimumFractionDigits: 2 })} incl. VAT` : '', icon: Clock, bg: 'var(--hf-info-soft)', iconColor: 'var(--hf-info-text)' },
  ]

  return (
    <div style={{ minHeight: '100vh', background: 'var(--hf-surface-sunken)', fontFamily: "'Inter', system-ui, sans-serif" }}>

      {/* TOP BAR */}
      <header style={{ background: 'var(--hf-primary)', height: 60, display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '0 32px', position: 'sticky', top: 0, zIndex: 100, boxShadow: '0 2px 12px rgba(0,0,0,0.2)' }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 16 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            <div style={{ width: 34, height: 34, background: 'var(--hf-accent)', borderRadius: 9, display: 'flex', alignItems: 'center', justifyContent: 'center', boxShadow: '0 2px 8px rgba(13,148,136,0.4)' }}>
              <Building2 size={18} style={{ color: "var(--hf-text-on-solid)" }} strokeWidth={2.5} />
            </div>
            <span style={{ color: 'var(--hf-text-on-solid)', fontWeight: 700, fontSize: 17, letterSpacing: '-0.3px' }}>HandyFlow</span>
          </div>
          <div style={{ display: 'flex', alignItems: 'center', gap: 8, background: 'rgba(255,255,255,0.08)', border: '1px solid rgba(255,255,255,0.12)', borderRadius: 10, padding: '7px 14px', width: 240 }}>
            <Search size={13} style={{ color: "rgba(255,255,255,0.35)" }} />
            <span style={{ color: 'rgba(255,255,255,0.3)', fontSize: 13 }}>Search anything…</span>
          </div>
        </div>

        <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
          {/* Notifications — see the FIX note above the unreadCount query */}
          <button onClick={() => setNotifDrawerOpen(true)}
            style={{ background: notifDrawerOpen ? 'rgba(255,255,255,0.12)' : 'none', border: 'none', cursor: 'pointer', color: 'rgba(255,255,255,0.7)', padding: '8px 10px', borderRadius: 9, display: 'flex', alignItems: 'center', position: 'relative' }}>
            <Bell size={20} />
            {unreadCount > 0 && (
              <span style={{ position: 'absolute', top: 4, right: 5, width: 17, height: 17, background: 'var(--hf-danger)', borderRadius: '50%', fontSize: 10, color: 'var(--hf-text-on-solid)', display: 'flex', alignItems: 'center', justifyContent: 'center', border: '2px solid var(--hf-primary)', fontWeight: 700 }}>{unreadCount > 99 ? '99+' : unreadCount}</span>
            )}
          </button>

          <div style={{ width: 1, height: 22, background: 'rgba(255,255,255,0.12)', margin: '0 4px' }} />

          {/* Profile */}
          <div ref={profileRef} style={{ position: 'relative' }}>
            <button onClick={() => { setProfileOpen(o => !o) }}
              style={{ display: 'flex', alignItems: 'center', gap: 9, background: profileOpen ? 'rgba(255,255,255,0.12)' : 'none', border: 'none', borderRadius: 10, padding: '5px 10px 5px 6px', cursor: 'pointer' }}>
              <div style={{ width: 32, height: 32, borderRadius: '50%', background: 'var(--hf-accent)', display: 'flex', alignItems: 'center', justifyContent: 'center', color: 'var(--hf-text-on-solid)', fontSize: 12, fontWeight: 700 }}>
                {user?.firstName?.[0]}{user?.lastName?.[0]}
              </div>
              <span style={{ color: 'rgba(255,255,255,0.9)', fontSize: 14, fontWeight: 500 }}>{user?.firstName}</span>
              <ChevronDown size={14} style={{ color: "rgba(255,255,255,0.4)" }} />
            </button>
            {profileOpen && (
              <div style={{ position: 'absolute', top: 'calc(100% + 10px)', right: 0, width: 260, background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 16, boxShadow: '0 12px 40px rgba(0,0,0,0.15)', zIndex: 200, overflow: 'hidden' }}>
                <div style={{ padding: '16px 18px', borderBottom: '1px solid var(--hf-border-subtle)' }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginBottom: 10 }}>
                    <div style={{ width: 40, height: 40, borderRadius: '50%', background: 'var(--hf-primary)', display: 'flex', alignItems: 'center', justifyContent: 'center', color: 'var(--hf-text-on-solid)', fontSize: 14, fontWeight: 700 }}>
                      {user?.firstName?.[0]}{user?.lastName?.[0]}
                    </div>
                    <div>
                      <p style={{ fontSize: 14, fontWeight: 700, color: 'var(--hf-text)', margin: 0 }}>{user?.firstName} {user?.lastName}</p>
                      <p style={{ fontSize: 11, color: 'var(--hf-text-faint)', margin: '2px 0 0' }}>{user?.email}</p>
                    </div>
                  </div>
                  <div style={{ background: 'var(--hf-surface-sunken)', borderRadius: 6, padding: '3px 10px', fontSize: 11, color: 'var(--hf-text-muted)', display: 'inline-block' }}>Essential · Pilot</div>
                </div>
                <div style={{ padding: '6px 0' }}>
                  {[
                    { icon: User,       label: 'Update profile',  action: () => navigate('/profile')  },
                    { icon: Lock,       label: 'Change password', action: () => navigate('/profile')  },
                    { icon: CreditCard, label: 'Billing & plan',  action: () => navigate('/billing')  },
                    { icon: Settings,   label: 'Settings',        action: () => navigate('/settings') },
                  ].map(item => (
                    <button key={item.label} onClick={() => { item.action(); setProfileOpen(false) }}
                      style={{ width: '100%', display: 'flex', alignItems: 'center', gap: 10, padding: '10px 18px', border: 'none', background: 'none', cursor: 'pointer', fontSize: 13, color: 'var(--hf-text-secondary)', textAlign: 'left' }}
                      onMouseEnter={e => e.currentTarget.style.background = 'var(--hf-surface-muted)'} onMouseLeave={e => e.currentTarget.style.background = 'none'}>
                      <item.icon size={16} style={{ color: 'var(--hf-text-faint)' }} />{item.label}
                    </button>
                  ))}
                  <div style={{ height: 1, background: 'var(--hf-surface-sunken)', margin: '4px 0' }} />
                  <button onClick={() => { logout(); navigate('/login') }}
                    style={{ width: '100%', display: 'flex', alignItems: 'center', gap: 10, padding: '10px 18px', border: 'none', background: 'none', cursor: 'pointer', fontSize: 13, color: 'var(--hf-danger-text)', textAlign: 'left' }}
                    onMouseEnter={e => e.currentTarget.style.background = 'var(--hf-danger-soft)'} onMouseLeave={e => e.currentTarget.style.background = 'none'}>
                    <LogOut size={16} style={{ color: 'var(--hf-danger-text)' }} />Sign out
                  </button>
                </div>
              </div>
            )}
          </div>
        </div>
      </header>

      <NotificationDrawer open={notifDrawerOpen} onClose={() => setNotifDrawerOpen(false)} />

      {/* PAGE CONTENT */}
      <main style={{ maxWidth: 1100, margin: '0 auto', padding: '36px 32px' }}>

        {/* Welcome row */}
        <div style={{ display: 'flex', alignItems: 'flex-start', justifyContent: 'space-between', marginBottom: 28 }}>
          <div>
            <h1 style={{ fontSize: 26, fontWeight: 800, color: 'var(--hf-text)', margin: '0 0 6px', letterSpacing: '-0.5px' }}>{getGreeting(user?.firstName)}</h1>
            <p style={{ fontSize: 13, color: 'var(--hf-text-faint)', margin: 0 }}>
              {today}{subscription && <> &nbsp;·&nbsp; <strong style={{ color: 'var(--hf-text-muted)' }}>{subscription.planDisplayName} plan</strong></>}
            </p>
          </div>
          {subscription?.status === 'PILOT' && (
            <div style={{ display: 'flex', alignItems: 'center', gap: 10, background: 'linear-gradient(135deg, var(--hf-warning-soft), var(--hf-warning-soft-strong))', border: '1px solid var(--hf-warning-border-strong)', borderRadius: 24, padding: '8px 16px 8px 12px', boxShadow: '0 2px 8px rgba(245,158,11,0.15)' }}>
              <div style={{ width: 28, height: 28, background: 'var(--hf-warning)', borderRadius: '50%', display: 'flex', alignItems: 'center', justifyContent: 'center' }}><Clock size={15} style={{ color: "var(--hf-text-on-solid)" }} strokeWidth={2.5} /></div>
              <div>
                <p style={{ fontSize: 12, fontWeight: 700, color: 'var(--hf-warning-text-deep)', margin: 0 }}>{subscription.pilotDaysRemaining} days left in pilot</p>
                <p style={{ fontSize: 11, color: 'var(--hf-warning-text-strong)', margin: 0 }}>Ends {new Date(subscription.pilotEndsAt!).toLocaleDateString('en-ZA')}</p>
              </div>
              <button onClick={() => navigate('/billing')} style={{ background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 8, padding: '5px 12px', fontSize: 12, fontWeight: 700, cursor: 'pointer', marginLeft: 4 }}>Upgrade</button>
            </div>
          )}
        </div>

        {/* Stats */}
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, 1fr)', gap: 14, marginBottom: 36 }}>
          {stats.map(s => (
            <div key={s.label} style={{ background: 'var(--hf-surface)', border: '1px solid var(--hf-primary-border)', borderRadius: 16, padding: '20px', display: 'flex', alignItems: 'center', justifyContent: 'space-between', boxShadow: '0 1px 6px rgba(0,0,0,0.04)' }}>
              <div>
                <p style={{ fontSize: 12, color: 'var(--hf-text-faint)', margin: '0 0 6px', fontWeight: 600, textTransform: 'uppercase', letterSpacing: '0.04em' }}>{s.label}</p>
                <p style={{ fontSize: 28, fontWeight: 800, color: 'var(--hf-text)', margin: '0 0 4px', letterSpacing: '-0.5px' }}>{s.value}</p>
                <p style={{ fontSize: 12, margin: 0, color: (s as any).positive ? 'var(--hf-success-text)' : 'var(--hf-text-faint)', fontWeight: (s as any).positive ? 600 : 400 }}>{s.sub}</p>
              </div>
              <div style={{ width: 48, height: 48, borderRadius: 14, background: s.bg, display: 'flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                <s.icon size={22} style={{ color: s.iconColor }} strokeWidth={2} />
              </div>
            </div>
          ))}
        </div>

        {/* Your Apps */}
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 16 }}>
          <div>
            <p style={{ fontSize: 11, fontWeight: 700, color: 'var(--hf-text-faint)', textTransform: 'uppercase', letterSpacing: '0.08em', margin: '0 0 2px' }}>Your apps</p>
            <p style={{ fontSize: 13, color: 'var(--hf-text-muted)', margin: 0 }}>{activeApps.length} active {activeApps.length === 1 ? 'app' : 'apps'} on your plan</p>
          </div>
          <button onClick={() => navigate('/billing')}
            style={{ background: 'none', border: '1px solid var(--hf-border)', cursor: 'pointer', fontSize: 13, color: 'var(--hf-primary-text)', fontWeight: 600, padding: '7px 14px', borderRadius: 9 }}>
            Explore more apps →
          </button>
        </div>

        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(5, 1fr)', gap: 14, marginBottom: 36 }}>
          {activeApps.map(app => <AppTileCard key={app.key} app={app} onClick={() => navigate(app.route)} />)}
        </div>

        {/* Subscription */}
        {/* FIX: this used to duplicate BillingPage.tsx's own subscription
            summary (Status/Plan/Price/Period, plus a pilot-days circle)
            almost field-for-field — but with none of Billing's actual
            controls (add/remove apps, cancel, etc.), so it was read-only
            information sitting in two places at once. The plan name and
            pilot countdown are already visible in the welcome row above;
            this is now just a lightweight prompt pointing at the one page
            that actually manages the subscription, instead of a second,
            static copy of the same numbers. */}
        {subscription && (
          <button onClick={() => navigate('/billing')}
            style={{
              width: '100%', display: 'flex', alignItems: 'center', justifyContent: 'space-between',
              background: 'var(--hf-surface)', border: '1px solid var(--hf-primary-border)', borderRadius: 16, padding: '18px 24px',
              boxShadow: '0 1px 6px rgba(0,0,0,0.04)', cursor: 'pointer', textAlign: 'left',
            }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 14 }}>
              <div style={{ width: 40, height: 40, borderRadius: 12, background: 'var(--hf-indigo-soft)', display: 'flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                <CreditCard size={18} style={{ color: 'var(--hf-primary-text)' }} />
              </div>
              <div>
                <p style={{ fontSize: 14, fontWeight: 700, color: 'var(--hf-text)', margin: '0 0 2px' }}>
                  {subscription.planDisplayName} plan
                  <span style={{ marginLeft: 8, background: subscription.status === 'PILOT' ? 'var(--hf-warning-soft-strong)' : 'var(--hf-success-soft-strong)', color: subscription.status === 'PILOT' ? 'var(--hf-warning-text-deep)' : 'var(--hf-success-text-strong)', fontSize: 11, fontWeight: 700, padding: '3px 10px', borderRadius: 20 }}>{subscription.status}</span>
                </p>
                <p style={{ fontSize: 12, color: 'var(--hf-text-faint)', margin: 0 }}>
                  {activeApps.length} active {activeApps.length === 1 ? 'app' : 'apps'} · manage billing and apps
                </p>
              </div>
            </div>
            <ChevronRight size={18} style={{ color: 'var(--hf-text-disabled)' }} />
          </button>
        )}
      </main>
    </div>
  )
}
