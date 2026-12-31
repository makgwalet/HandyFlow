// src/pages/portal/doors.ts — every portal that people sign in to with an email address and a password.
//
// One person has one portal login for all of them (portal_users on the server); what they see in each is decided by that module's own grants. So signing in,
// taking up an invitation, and a forgotten password are the same pages for all, and only the words and addresses below differ.
//
// `key`, `title` and `minPassword` must match PortalDoor.java on the server: PortalDoorsMatchTheWebTest compares them.
// Portals opened with a private link and no password (project view link, site portal, broker link, booking pages and so on) are not here.
import { BookOpen, Briefcase, Building2, Calculator, ClipboardCheck, Fuel, GraduationCap, Handshake, HardHat, Home, KeyRound, Mic2, Scale, ShieldCheck, Truck, UserRound, Users, Wallet, Warehouse, Wrench } from 'lucide-react'

export interface Door {
  key: string
  title: string
  /** The shortest password for a new login. 8 when left out. */
  minPassword?: number
  Icon: typeof Home
  /** What you can do there, for the sign-in page. Only what the portal really has. */
  say: string
  points: string[]
  /** Who to ask for access. */
  ask: string
  /** Where the signed-in pages start. Every page of the portal begins with this. */
  home: string
  login: string
  /** Where the invitation email leads. */
  accept: string
  api: { login: string; register: string; /** Only where the module sends its own email, from its own page (forgotPage). */ forgot?: string; reset?: string; /** Who the invitation is from and for. */ invite?: string }
  forgotPage?: string
  /** The invitation also asks for the last four characters of the ID or passport number. */
  idCheck?: boolean
}

const auth = (base: string, register = 'register') => ({ login: `/api/v1/${base}/auth/login`, register: `/api/v1/${base}/auth/${register}` })

export const DOORS: Door[] = [
  { key: 'accountant', title: 'Accounting client portal', Icon: Calculator, say: 'Your accountant and you, in one place.', ask: 'your accountant',
    points: ['See your fee notes and what is owing', 'Send the documents your accountant asks for', 'Know which tax deadlines are coming'],
    home: '/accountant/portal', login: '/accountant/portal/login', accept: '/accountant/portal/auth/accept-invite', forgotPage: '/accountant/portal/forgot-password',
    api: { ...auth('accountant/portal'), forgot: '/api/v1/accountant/portal/auth/forgot-password', reset: '/api/v1/accountant/portal/auth/reset-password' } },
  { key: 'auditor', title: 'Auditor portal', Icon: ClipboardCheck, say: 'Review the records you were given access to.', ask: 'the business you audit',
    points: ['Read the ledgers and records in your scope', 'Ask questions and follow the answers', 'One login for every business you audit'],
    home: '/auditor/portal', login: '/auditor/portal/login', accept: '/auditor/portal/auth/accept-invite', api: auth('auditor/portal') },
  { key: 'booking-agency', title: 'Booking agency client portal', Icon: Mic2, say: 'Your diary, bookings and invoices.', ask: 'your booking agency',
    points: ['See the diary and what is confirmed', 'Approve what is waiting for you', 'Follow invoices and reports'],
    home: '/booking-agency/portal', login: '/booking-agency/portal/login', accept: '/booking-agency/portal/auth/accept-invite', api: auth('booking-agency/portal') },
  { key: 'bookkeeping', title: 'Bookkeeping client portal', Icon: BookOpen, say: 'Keep your books moving together.', ask: 'your bookkeeper',
    points: ['Answer questions about bank lines', 'Send missing slips and documents', 'See your invoices and the time logged'],
    home: '/bookkeeping/portal/home', login: '/bookkeeping/portal/login', accept: '/bookkeeping/portal/auth/accept-invite', api: auth('bookkeeping/portal') },
  { key: 'collections-agency', title: 'Collections client portal', Icon: Handshake, say: 'Follow the accounts you handed over.', ask: 'your collections agency',
    points: ['See each placed portfolio', 'Follow what was collected', 'Read your trust statements'],
    home: '/collections-agency/portal', login: '/collections-agency/portal/login', accept: '/collections-agency/portal/auth/accept-invite', api: auth('collections-agency/portal') },
  { key: 'compliance-services', title: 'Compliance client portal', Icon: ShieldCheck, say: 'Your compliance work, without the phone calls.', ask: 'your compliance practice',
    points: ['Read quotes, agreements and invoices', 'Send documents and messages', 'Follow your tenders'],
    home: '/compliance-services/portal/home', login: '/compliance-services/portal/login', accept: '/compliance-services/portal/auth/accept-invite', forgotPage: '/compliance-services/portal/auth/forgot-password',
    api: { ...auth('compliance-services/portal'), forgot: '/api/v1/compliance-services/portal/auth/forgot-password', reset: '/api/v1/compliance-services/portal/auth/reset-password' } },
  { key: 'facilities', title: 'Facilities client portal', Icon: Wrench, say: 'Your buildings, looked after.', ask: 'your facilities company',
    points: ['Log a request and follow it', 'Approve quotes', 'See invoices, sites and equipment'],
    home: '/facilitiesmanagement/portal/home', login: '/facilitiesmanagement/portal/login', accept: '/facilitiesmanagement/portal/auth/accept-invite', api: auth('facilitiesmanagement/portal') },
  { key: 'fuel', title: 'Fuel account portal', Icon: Fuel, say: 'Order fuel and follow deliveries.', ask: 'your fuel supplier',
    points: ['Ask for a delivery', 'See your orders and what was delivered', 'Book truck stop stays where your supplier offers them'],
    home: '/fuel/portal', login: '/fuel/portal/login', accept: '/fuel/portal/auth/accept-invite', api: auth('fuel/portal') },
  { key: 'employee', title: 'Employee portal', Icon: UserRound, say: 'Your pay and leave, whenever you need them.', ask: 'your HR office',
    points: ['Download your payslips', 'Check your leave and ask for days off', 'Get your tax certificate'],
    home: '/hr-portal', login: '/hr-portal/login', accept: '/hr-portal/register', api: auth('hr/portal') },
  { key: 'legal', title: 'Legal client portal', Icon: Scale, say: 'Know where your matters stand.', ask: 'your law firm',
    points: ['Follow your matters', 'See your invoices and what is owing', 'Check what is held for you in trust'],
    home: '/legal-practice/portal/home', login: '/legal-practice/portal/login', accept: '/legal-practice/portal/auth/accept-invite', api: auth('legal-practice/portal', 'register-via-invite') },
  { key: 'payroll', title: 'Payroll client portal', Icon: Wallet, say: 'Payroll for your staff, ready to check.', ask: 'your payroll bureau',
    points: ['Send this month’s changes', 'Check and approve pay runs', 'See invoices and SARS deadlines'],
    home: '/payroll-bureau/portal', login: '/payroll-bureau/portal/login', accept: '/payroll-bureau/portal/auth/accept-invite', api: auth('payroll-bureau/portal') },
  { key: 'payroll-employee', title: 'Payslip portal', minPassword: 10, Icon: UserRound, say: 'Your payslips, leave and tax certificates.', ask: 'your employer’s payroll bureau', idCheck: true,
    points: ['Download your payslips', 'Check your leave and ask for days off', 'Get your tax certificate'],
    home: '/payroll-bureau/portal/employee', login: '/payroll-bureau/portal/employee/login', accept: '/payroll-bureau/portal/employee/accept-invite', api: auth('payroll-bureau/portal', 'employee-register') },
  { key: 'projects', title: 'Projects client portal', Icon: HardHat, say: 'See how your project is going.', ask: 'your project manager',
    points: ['Follow progress, dates and snags', 'Approve or dispute change orders', 'Ask questions and share files'],
    home: '/projects/client-portal', login: '/projects/client-portal/login', accept: '/projects/client-portal/accept-invite',
    api: { ...auth('project-client/portal'), invite: '/api/v1/project-client/portal/auth/invite-info' } },
  { key: 'property-owner', title: 'Property owner portal', minPassword: 10, Icon: KeyRound, say: 'Your properties at a glance.', ask: 'your letting agent',
    points: ['Read your monthly statements', 'See rent owing', 'Open your signed leases'],
    home: '/property-owner', login: '/property-owner/login', accept: '/property-owner/accept', api: { login: '/api/v1/property/portal/auth/login', register: '/api/v1/property/portal/auth/owner-register' } },
  { key: 'property-tenant', title: 'Tenant portal', Icon: Home, say: 'Everything about the place you rent.', ask: 'your landlord or agent',
    points: ['See your rent and what is owing', 'Log and follow maintenance requests', 'Open your signed lease and inspection reports'],
    home: '/property/portal', login: '/property/portal/login', accept: '/property/portal/auth/accept-invite', api: auth('property/portal') },
  { key: 'candidate', title: 'Candidate portal', Icon: Briefcase, say: 'Your details and applications, in your hands.', ask: 'your recruitment agency',
    points: ['Keep your profile and CV up to date', 'Apply for open roles', 'Decide what you agree to and download your data'],
    home: '/recruitment-agency/candidate-portal', login: '/recruitment-agency/candidate-portal/login', accept: '/recruitment-agency/candidate-portal/accept-invite', api: auth('recruitment-agency/portal', 'candidate/register') },
  { key: 'recruitment', title: 'Recruitment client portal', Icon: Users, say: 'Follow your vacancies and candidates.', ask: 'your recruitment agency',
    points: ['See your open requisitions', 'Give feedback on candidates', 'Find your invoices'],
    home: '/recruitment-agency/portal', login: '/recruitment-agency/portal/login', accept: '/recruitment-agency/portal/auth/accept-invite', api: auth('recruitment-agency/portal') },
  { key: 'supplier', title: 'Supplier portal', minPassword: 10, Icon: Truck, say: 'Quote for the work you are invited to.', ask: 'the company that buys from you',
    points: ['See requests for quotation', 'Send, revise or withdraw a quote', 'Know when each request closes'],
    home: '/supplier-portal', login: '/supplier-portal/login', accept: '/supplier-portal/register', api: auth('supplier/portal') },
  { key: 'training', title: 'Training client portal', Icon: Building2, say: 'The training of your people.', ask: 'your training provider',
    points: ['See who is enrolled in what', 'Follow attendance and results', 'Find your invoices'],
    home: '/training-provider/portal', login: '/training-provider/portal/login', accept: '/training-provider/portal/auth/accept-invite', api: auth('training-provider/portal') },
  { key: 'learner', title: 'Learner portal', Icon: GraduationCap, say: 'Your training record.', ask: 'your training provider',
    points: ['See your programmes and results', 'Check your attendance', 'Know your next sessions'],
    home: '/training-provider/portal/learner/home', login: '/training-provider/portal/learner/login', accept: '/training-provider/portal/learner/accept-invite', api: auth('training-provider/portal/learner') },
  { key: 'warehousing', title: 'Warehousing client portal', Icon: Warehouse, say: 'Your stock, without asking.', ask: 'your warehouse',
    points: ['See what is in store', 'Follow shipments', 'Check storage and handling charges'],
    home: '/warehousing/portal', login: '/warehousing/portal/login', accept: '/warehousing/portal/auth/accept-invite', api: auth('warehousing/portal') },
]

const NAMED = new Map(DOORS.map(d => [d.key, d]))
export const findDoor = (key: string | undefined): Door | undefined => key ? NAMED.get(key) : undefined
export function door(key: string): Door {
  const d = findDoor(key)
  if (!d) throw new Error(`No portal "${key}"`)
  return d
}

const inside = (path: string, start: string) => path === start || path.startsWith(`${start}/`)
/** The portal that an address of the web app belongs to: the one with the longest start, so /training-provider/portal/learner is not the client portal. */
export function doorAt(path: string): Door | undefined {
  return DOORS.filter(d => inside(path, d.home.replace(/\/home$/, ''))).sort((a, b) => b.home.length - a.home.length)[0]
}

/** Works for every portal login, also for somebody who has no access to this portal yet. */
export const sharedForgotPath = (d: Door) => `/portal-login/${d.key}/forgot-password`
export const forgotPath = (d: Door) => d.forgotPage ?? sharedForgotPath(d)
export const minimum = (d: Door) => d.minPassword ?? 8

/** Back to where the person was, but only inside the same portal: the address comes from the page's own link and anyone can write one. */
export function safeReturn(d: Door, to: string | null): string {
  const start = d.home.replace(/\/home$/, '')
  return to && !to.includes('//') && !to.includes('\\') && inside(to.split(/[?#]/)[0], start) && ![d.login, d.accept].includes(to.split(/[?#]/)[0]) ? to : d.home
}
