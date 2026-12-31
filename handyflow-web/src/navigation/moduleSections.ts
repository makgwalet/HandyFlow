// src/navigation/moduleSections.ts
//
// Modules with many sections register them here. Inside such a module the
// sidebar switches to "context mode": the module's grouped sections replace
// the global module list, and each section is a real route
// (`${basePath}/${section.id}`), so it can be deep-linked, bookmarked and
// reached with the back button.
//
// Kept separate from the page components so the sidebar never has to import
// (and bundle) a module's pages just to render its navigation.
import type { ElementType } from 'react'
import {
  Boxes, Eye, Timer,
  AlertTriangle, Bell, CheckCircle2, Coins, Camera, ClipboardList, Clock, Crosshair, DoorOpen, FileBarChart,
  GitBranch, Key, LayoutDashboard, Lock, MapPin, Radio, RefreshCw, Repeat, Route,
  Footprints, QrCode, Gauge, Shield, ShieldCheck, Siren, Tablet, DollarSign, Wheat, Tractor, PawPrint,
  Droplets, Archive, Smartphone, ArrowDownToLine, Fuel, Truck, Users, TrendingUp, Car, Wrench,
  Hexagon, Calculator, BookOpen, GitBranch as JournalIcon, Landmark, BarChart2, FileText,
  Upload, Store, Sparkles, Briefcase, Calendar, FolderOpen, AlertOctagon, CalendarCheck, Settings,
  Building2, Search, GraduationCap, CalendarDays, Award, Scale, Gavel, FileSearch, MapPin as PinIcon, Globe, HardHat,
  ShoppingCart, Package, CalendarClock, ClipboardCheck, FileCheck,
  PartyPopper, FilePlus, LayoutTemplate, CreditCard,
  Stethoscope, ListPlus, ArrowRightLeft, FileClock,
  Megaphone, Warehouse, Handshake, UserCog,
  Database, CalendarRange, MessageSquare, Send, BookOpen as BookIcon,
  UserCheck, Palette, Headphones, Wallet, Receipt, CheckSquare, LayoutGrid, ListChecks, ScanBarcode, PackageCheck, ArrowDownUp, Sprout, FlaskConical,
  Columns3, Zap, History, Plug, Filter, Copy, SlidersHorizontal, Tags, Target, Ruler,
  UserPlus, Mail, KeyRound, Layers, Thermometer,
  BarChart3, FileSignature, Undo2, ShieldAlert, PackageSearch,
  Workflow, UserSearch,
  GitCompare, BookMarked, ShieldHalf, ScrollText, HeartHandshake, BadgeCheck, LifeBuoy, Leaf, Flag,
  Radar,
  Network,
  ShieldOff,
} from 'lucide-react'

export interface ModuleSection {
  id: string
  label: string
  icon: ElementType
  /** Short live/status marker shown next to the label, e.g. "LIVE". */
  badge?: string
  /**
   * A count fetched live for this section (see sectionBadges.ts), shown as
   * the badge while it is above zero. Hidden while the section is open.
   */
  liveBadge?: 'bookings-pending' | 'posting-failures'
  /**
   * Permission required to see this section. Hidden from the sidebar and
   * redirected away from in the page when missing. This mirrors the server's
   * own check to avoid showing a section that would 403; it does not replace it.
   */
  permission?: string
  /** Alternative to `permission`: visible when the user holds at least one of these. */
  anyPermission?: string[]
  /**
   * Operating divisions this section belongs to (Fuel). Visible when at least one is active for the company. Like
   * `permission`, this only avoids showing a dead end: the server enforces divisions on every route.
   */
  divisions?: string[]
  /** Contracting feature switch this section belongs to. Hidden while a company has it off; the server enforces it too. */
  feature?: string
}

export interface ModuleSectionGroup {
  label: string
  sections: ModuleSection[]
}

export interface ModuleSections {
  /** Key in MODULE_ROUTES. */
  moduleKey: string
  basePath: string
  title: string
  icon: ElementType
  defaultSection: string
  groups: ModuleSectionGroup[]
}

export const SECURITY_SECTIONS: ModuleSections = {
  moduleKey: 'security',
  basePath: '/security',
  title: 'Security',
  icon: Shield,
  defaultSection: 'dashboard',
  groups: [
    {
      label: 'Overview',
      sections: [
        { id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard },
        { id: 'control-room', label: 'Control Room', icon: Siren, badge: 'LIVE' },
        { id: 'live', label: 'Live Operations', icon: Radio },
      ],
    },
    {
      label: 'Operations',
      sections: [
        { id: 'shifts', label: 'Shifts', icon: Clock },
        { id: 'scheduler', label: 'Scheduler', icon: CalendarDays },
        { id: 'coverage', label: 'Coverage', icon: Users },
        { id: 'incidents', label: 'Incidents', icon: AlertTriangle },
        { id: 'sla', label: 'Service levels', icon: Timer },
        { id: 'patrols', label: 'Patrols', icon: Footprints },
        { id: 'patrol-routes', label: 'Patrol Routes', icon: Route },
        { id: 'checkpoints', label: 'Checkpoints', icon: QrCode },
        { id: 'post-orders', label: 'Post Orders', icon: ClipboardList },
        { id: 'gate-dashboard', label: 'Gate Dashboard', icon: LayoutDashboard },
        { id: 'gate-access', label: 'Gate Access', icon: DoorOpen },
      ],
    },
    {
      label: 'Workforce',
      sections: [
        { id: 'guards', label: 'Guards', icon: Shield },
        { id: 'guard-screening', label: 'Guard Screening', icon: ShieldCheck },
        { id: 'complaints', label: 'Complaints', icon: AlertOctagon },
        { id: 'risk-rules', label: 'Risk Rules', icon: Gauge },
        { id: 'rotation-patterns', label: 'Rotation Patterns', icon: RefreshCw },
        { id: 'shift-swaps', label: 'Shift Swaps', icon: Repeat },
        { id: 'payroll', label: 'Payroll', icon: DollarSign },
      ],
    },
    {
      label: 'Sites & assets',
      sections: [
        { id: 'sites', label: 'Sites', icon: MapPin },
        { id: 'branches', label: 'Branches', icon: GitBranch },
        { id: 'site-access', label: 'Site access', icon: UserCheck, permission: 'SECURITY_ADMIN' },
        { id: 'invoice-drafts', label: 'Invoice drafts', icon: Receipt, permission: 'SECURITY_BILLING_MANAGE' },
        { id: 'armoury', label: 'Armoury', icon: Crosshair },
        { id: 'cctv', label: 'CCTV', icon: Camera },
        { id: 'sessions', label: 'Devices', icon: Tablet },
      ],
    },
    {
      label: 'Services',
      sections: [
        { id: 'close-protection', label: 'Close Protection', icon: Lock, permission: 'VIP_DETAIL_ACCESS' },
      ],
    },
    {
      label: 'Insights & integration',
      sections: [
        { id: 'reports', label: 'Reports', icon: FileBarChart },
        { id: 'public-api', label: 'Public API', icon: Key },
        { id: 'access-log', label: 'Access log', icon: Eye, permission: 'SECURITY_ADMIN' },
      ],
    },
  ],
}

export const AGRICULTURE_SECTIONS: ModuleSections = {
  moduleKey: 'agriculture',
  basePath: '/agriculture',
  title: 'Agriculture',
  icon: Wheat,
  defaultSection: 'dashboard',
  groups: [
    {
      label: 'Farm operations',
      sections: [
        { id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard },
        { id: 'farms', label: 'Farms', icon: Tractor },
        { id: 'species', label: 'Species', icon: PawPrint },
        { id: 'job-cards', label: 'Job cards', icon: ClipboardCheck, anyPermission: ['AGRICULTURE_TASK_EXECUTE', 'AGRICULTURE_TASK_MANAGE'] },
      ],
    },
    {
      label: 'Crops',
      sections: [
        { id: 'crop-cycles', label: 'Crop cycles', icon: Sprout },
        { id: 'seasons', label: 'Seasons', icon: CalendarRange },
        { id: 'crop-types', label: 'Crop types', icon: Wheat },
      ],
    },
    {
      label: 'Insights',
      sections: [
        { id: 'profitability', label: 'Profitability', icon: Scale },
        { id: 'budgets', label: 'Budgets', icon: Target, anyPermission: ['AGRICULTURE_FINANCE'] },
        { id: 'trends', label: 'Trends', icon: TrendingUp },
        { id: 'costs', label: 'Cost reports', icon: BarChart2 },
        { id: 'ledger', label: 'Cost ledger', icon: Receipt },
        { id: 'sales', label: 'Sales', icon: Wallet },
        { id: 'labour', label: 'Labour', icon: Users },
        { id: 'equipment', label: 'Equipment & fuel', icon: Tractor },
      ],
    },
  ],
}

const FACILITIES_READ_ANY = ['FACILITIES_READ', 'FACILITIES_MANAGE', 'FACILITIES_ADMIN']

export const FACILITIES_SECTIONS: ModuleSections = {
  moduleKey: 'facilities',
  basePath: '/facilities',
  title: 'Facilities',
  icon: Wrench,
  defaultSection: 'dashboard',
  groups: [
    {
      label: 'Overview',
      sections: [
        { id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard },
        { id: 'action-centre', label: 'Action centre', icon: AlertTriangle, anyPermission: [...FACILITIES_READ_ANY, 'FACILITIES_COMPLIANCE_MANAGE'] },
      ],
    },
    { label: 'Work', sections: [{ id: 'work-orders', label: 'Work orders', icon: Wrench }] },
    {
      label: 'Maintenance',
      sections: [
        { id: 'inspections', label: 'Inspections', icon: ClipboardCheck, anyPermission: [...FACILITIES_READ_ANY, 'FACILITIES_TECHNICIAN', 'FACILITIES_INSPECT', 'FACILITIES_COMPLIANCE_MANAGE'] },
        { id: 'corrective-actions', label: 'Corrective actions', icon: ClipboardList, anyPermission: [...FACILITIES_READ_ANY, 'FACILITIES_TECHNICIAN', 'FACILITIES_INSPECT', 'FACILITIES_COMPLIANCE_MANAGE'] },
        { id: 'ppm', label: 'Planned maintenance', icon: CalendarClock, anyPermission: [...FACILITIES_READ_ANY, 'FACILITIES_PPM_MANAGE'] },
        { id: 'inspection-schedules', label: 'Inspection schedules', icon: CalendarClock, anyPermission: [...FACILITIES_READ_ANY, 'FACILITIES_COMPLIANCE_MANAGE', 'FACILITIES_INSPECT', 'FACILITIES_TECHNICIAN'] },
      ],
    },
    {
      label: 'Sites & assets',
      sections: [
        { id: 'sites', label: 'Sites', icon: MapPin },
        { id: 'assets', label: 'Assets', icon: Building2 },
        { id: 'compliance', label: 'Compliance', icon: ShieldCheck, anyPermission: [...FACILITIES_READ_ANY, 'FACILITIES_COMPLIANCE_MANAGE'] },
      ],
    },
    {
      label: 'Supply',
      sections: [
        { id: 'stock', label: 'Stock', icon: Package },
        { id: 'stores', label: 'Stores & valuation', icon: Warehouse, anyPermission: [...FACILITIES_READ_ANY, 'FACILITIES_TECHNICIAN'] },
        { id: 'purchase-orders', label: 'Purchase orders', icon: ShoppingCart, anyPermission: FACILITIES_READ_ANY },
        { id: 'vendor-invoices', label: 'Vendor invoices', icon: FileText, anyPermission: FACILITIES_READ_ANY },
        { id: 'vendors', label: 'Vendors', icon: Handshake, anyPermission: FACILITIES_READ_ANY },
        { id: 'technicians', label: 'Technicians', icon: HardHat, anyPermission: FACILITIES_READ_ANY },
      ],
    },
    { label: 'Insight', sections: [{ id: 'reports', label: 'Reports & exports', icon: FileBarChart, anyPermission: FACILITIES_READ_ANY }] },
  ],
}

export const FUEL_SECTIONS: ModuleSections = {
  moduleKey: 'fuel',
  basePath: '/fuel',
  title: 'Fuel & Logistics',
  icon: Droplets,
  defaultSection: 'dashboard',
  groups: [
    { label: 'Overview', sections: [{ id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard }] },
    {
      label: 'Stock',
      sections: [
        { id: 'tanks', label: 'Tanks', icon: Droplets },
        { id: 'stock', label: 'Stock & Ledger', icon: Layers },
        { id: 'receipts', label: 'Stock In', icon: ArrowDownToLine },
        { id: 'dispatches', label: 'Dispatches', icon: Fuel },
        { id: 'gauge-readings', label: 'Gauge readings', icon: Gauge, anyPermission: ['FUEL_MANAGE', 'FUEL_DIP_RECORD'] },
      ],
    },
    {
      label: 'Customers',
      sections: [
        { id: 'customers', label: 'Customer accounts', icon: Users, divisions: ['WHOLESALE_SUPPLY', 'DISTRIBUTION'] },
        { id: 'account-statements', label: 'Account statements', icon: FileText, anyPermission: ['FUEL_READ', 'FUEL_TRUCKSTOP_MANAGE', 'FUEL_MANAGE'], divisions: ['WHOLESALE_SUPPLY', 'DISTRIBUTION', 'TRUCK_STOP'] },
        { id: 'enquiries', label: 'Enquiries', icon: MessageSquare, divisions: ['WHOLESALE_SUPPLY', 'DISTRIBUTION'] },
        { id: 'contracts', label: 'Contracts', icon: FileText, divisions: ['WHOLESALE_SUPPLY', 'DISTRIBUTION'] },
        { id: 'orders', label: 'Orders', icon: ClipboardList, divisions: ['WHOLESALE_SUPPLY', 'DISTRIBUTION'] },
        { id: 'pricing', label: 'Price lists', icon: Tags, divisions: ['WHOLESALE_SUPPLY', 'DISTRIBUTION'] },
        { id: 'invoicing', label: 'Delivered, not invoiced', icon: FileText, divisions: ['WHOLESALE_SUPPLY', 'DISTRIBUTION'] },
      ],
    },
    {
      label: 'Distribution',
      sections: [
        { id: 'planning', label: 'Planning & tankers', icon: CalendarDays, divisions: ['DISTRIBUTION'] },
        { id: 'fleet-map', label: 'Tanker map', icon: MapPin, divisions: ['DISTRIBUTION'] },
        { id: 'compartments', label: 'Tanker compartments', icon: Columns3, divisions: ['DISTRIBUTION'] },
        { id: 'eligibility', label: 'Site & tanker rules', icon: ShieldCheck, divisions: ['DISTRIBUTION'] },
        { id: 'driver', label: 'My loads', icon: Truck, divisions: ['DISTRIBUTION'] },
        { id: 'returned-fuel', label: 'Returned fuel', icon: Droplets, divisions: ['DISTRIBUTION'] },
      ],
    },
    {
      label: 'Logistics',
      sections: [
        { id: 'deliveries', label: 'Deliveries', icon: Truck, divisions: ['WHOLESALE_SUPPLY', 'DISTRIBUTION'] },
        { id: 'variances', label: 'Load variances', icon: Scale, anyPermission: ['FUEL_READ', 'FUEL_VARIANCE_REVIEW'], divisions: ['WHOLESALE_SUPPLY', 'DISTRIBUTION'] },
        { id: 'suppliers', label: 'Suppliers', icon: Users },
        { id: 'purchase-orders', label: 'Purchase orders', icon: ShoppingCart, divisions: ['WHOLESALE_SUPPLY', 'RETAIL_FORECOURT'] },
        { id: 'supplier-invoices', label: 'Supplier invoices', icon: FileText, divisions: ['WHOLESALE_SUPPLY', 'RETAIL_FORECOURT'] },
        { id: 'automation', label: 'Reorder rules', icon: Settings, divisions: ['WHOLESALE_SUPPLY', 'RETAIL_FORECOURT'] },
        { id: 'compliance', label: 'Compliance', icon: ShieldCheck },
      ],
    },
    {
      label: 'Truck stop',
      sections: [
        { id: 'truck-stop', label: 'Truck stop', icon: Car, anyPermission: ['FUEL_READ', 'FUEL_TRUCKSTOP_MANAGE', 'FUEL_MANAGE'], divisions: ['TRUCK_STOP'] },
        { id: 'overnight-stays', label: 'Overnight stays', icon: Car, anyPermission: ['FUEL_READ', 'FUEL_TRUCKSTOP_MANAGE', 'FUEL_MANAGE'], divisions: ['TRUCK_STOP'] },
        { id: 'stay-requests', label: 'Stay requests', icon: Car, anyPermission: ['FUEL_READ', 'FUEL_TRUCKSTOP_MANAGE', 'FUEL_MANAGE'], divisions: ['TRUCK_STOP'] },
        { id: 'driver-tabs', label: 'Driver tabs', icon: Car, anyPermission: ['FUEL_READ', 'FUEL_TRUCKSTOP_MANAGE', 'FUEL_MANAGE'], divisions: ['TRUCK_STOP'] },
      ],
    },
    {
      label: 'Retail',
      sections: [
        { id: 'forecourt', label: 'Forecourt', icon: Fuel, anyPermission: ['FUEL_READ', 'FUEL_FORECOURT', 'FUEL_MANAGE', 'FUEL_FORECOURT_MANAGE'], divisions: ['RETAIL_FORECOURT'] },
        { id: 'imports', label: 'Imported shifts', icon: ArrowDownToLine, anyPermission: ['FUEL_SHIFT_SUPERVISE', 'FUEL_MANAGE', 'FUEL_FORECOURT_MANAGE'], divisions: ['RETAIL_FORECOURT'] },
      ],
    },
    {
      label: 'Insights',
      sections: [
        { id: 'overview', label: 'Manager overview', icon: BarChart2 },
        { id: 'margin', label: 'Cost & Margin', icon: TrendingUp, permission: 'FUEL_MARGIN_READ' },
        { id: 'cost-to-serve', label: 'Cost to serve', icon: TrendingUp, permission: 'FUEL_MARGIN_READ' },
        { id: 'landed-cost', label: 'Landed cost', icon: TrendingUp, permission: 'FUEL_MARGIN_READ' },
        { id: 'division-sales', label: 'Sales by division', icon: BarChart3 },
        { id: 'group-report', label: 'Group report', icon: Building2 },
      ],
    },
    {
      label: 'Setup',
      sections: [
        { id: 'setup', label: 'Setup & divisions', icon: Layers, anyPermission: ['FUEL_CONFIGURATION_READ', 'FUEL_CONFIGURATION_MANAGE'] },
        { id: 'access-limits', label: 'Access limits', icon: ShieldCheck, anyPermission: ['FUEL_CONFIGURATION_READ', 'FUEL_CONFIGURATION_MANAGE'] },
        { id: 'operations-policy', label: 'Operations policy', icon: ShieldCheck, permission: 'FUEL_READ' },
        { id: 'legal-entities', label: 'Legal entities', icon: Building2, anyPermission: ['FUEL_CONFIGURATION_READ', 'FUEL_CONFIGURATION_MANAGE'] },
        { id: 'settings', label: 'Settings', icon: Settings, permission: 'FUEL_MANAGE' },
      ],
    },
  ],
}

export const FLEET_SECTIONS: ModuleSections = {
  moduleKey: 'fleet',
  basePath: '/fleet',
  title: 'Fleet',
  icon: Car,
  defaultSection: 'dashboard',
  groups: [
    { label: 'Overview', sections: [{ id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard }, { id: 'maintenance', label: 'Maintenance', icon: Wrench }, { id: 'fuel-energy', label: 'Fuel & Energy', icon: Fuel }, { id: 'live-map', label: 'Live Map', icon: MapPin }, { id: 'geofences', label: 'Geofences', icon: Hexagon }, { id: 'tracking-setup', label: 'Tracking Setup', icon: Radio }, { id: 'alerts', label: 'Alerts', icon: Bell }] },
    {
      label: 'Fleet',
      sections: [
        { id: 'vehicles', label: 'Vehicles', icon: Car },
        { id: 'drivers', label: 'Drivers', icon: Users },
        { id: 'equipment', label: 'Equipment', icon: Tractor },
        { id: 'import', label: 'Import', icon: Upload },
      ],
    },
    {
      label: 'Operations',
      sections: [
        { id: 'trips', label: 'Logbook', icon: Route },
        { id: 'services', label: 'Service History', icon: Wrench },
        { id: 'fuel', label: 'Fuel Log', icon: Fuel },
        { id: 'fuel-analytics', label: 'Fuel Analytics', icon: TrendingUp },
        { id: 'workshop', label: 'Workshop', icon: Wrench },
        { id: 'tyres', label: 'Tyres & Batteries', icon: Gauge },
        { id: 'inspections', label: 'Inspections', icon: ClipboardList },
        { id: 'defects', label: 'Defects', icon: AlertTriangle },
        { id: 'accidents', label: 'Accidents', icon: AlertTriangle },
        { id: 'fines', label: 'Fines', icon: Gavel },
      ],
    },
    { label: 'Compliance', sections: [{ id: 'compliance', label: 'Compliance', icon: Shield }] },
    { label: 'Reports', sections: [{ id: 'reports', label: 'Reports', icon: FileBarChart }] },
  ],
}

export const ACCOUNTING_SECTIONS: ModuleSections = {
  moduleKey: 'accounting',
  basePath: '/accounting',
  title: 'Accounting',
  icon: Calculator,
  defaultSection: 'dashboard',
  groups: [
    { label: 'Overview', sections: [{ id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard }] },
    {
      label: 'Books',
      sections: [
        { id: 'accounts', label: 'Chart of Accounts', icon: BookOpen },
        // Finance patch F24: cost centres, departments, branches and projects.
        { id: 'centres', label: 'Cost centres', icon: LayoutGrid, permission: 'ACCOUNTING_READ' },
        // Finance patch F28: automatic tagging of journal lines.
        { id: 'tagrules', label: 'Tagging rules', icon: GitBranch, permission: 'ACCOUNTING_READ' },
        // Finance patch F25: fixed-asset register and monthly depreciation.
        { id: 'assets', label: 'Fixed assets', icon: Package, permission: 'ACCOUNTING_READ' },
        { id: 'depreciation', label: 'Depreciation', icon: CalendarClock, permission: 'ACCOUNTING_READ' },
        { id: 'journal', label: 'Journal Entries', icon: JournalIcon },
        // Audit finding 1.5: financial year, opening balances, bank statement opening balances.
        { id: 'opening', label: 'Opening balances', icon: Flag, permission: 'ACCOUNTING_READ' },
        { id: 'bank', label: 'Bank Accounts', icon: Landmark },
        // Finance patch F12: reconcile to the statement, sign off, matching rules.
        { id: 'reconcile', label: 'Bank reconciliation', icon: CheckSquare, permission: 'ACCOUNTING_READ' },
        // Finance patch F4: postings that failed, to retry or dismiss.
        { id: 'posting', label: 'Posting problems', icon: AlertTriangle, liveBadge: 'posting-failures', permission: 'ACCOUNTING_READ' },
        // INV-01: issued invoices that never reached the ledger, signed off and posted by two administrators.
        { id: 'invrepair', label: 'Invoice ledger repair', icon: Wrench, permission: 'ACCOUNTING_READ' },
        // Finance patch F5: the lock date that closes the books.
        { id: 'lock', label: 'Period lock', icon: Lock, permission: 'ACCOUNTING_READ' },
        // Finance patch F13: month-end checklist that ends by closing the books.
        // Finance patch F17: journals made on a schedule, accruals, prepayments.
        { id: 'recurring', label: 'Recurring journals', icon: Repeat, permission: 'ACCOUNTING_READ' },
        { id: 'close', label: 'Month-end close', icon: ListChecks, permission: 'ACCOUNTING_READ' },
      ],
    },
    {
      label: 'Reporting',
      sections: [
        { id: 'reports', label: 'Reports', icon: BarChart2 },
        { id: 'ledger', label: 'General ledger', icon: BookOpen },
        // Reproducible schedules for an external audit; the server needs ACCOUNTING_READ and AUDIT_ADMIN.
        { id: 'auditpack', label: 'Audit pack', icon: Archive, permission: 'AUDIT_ADMIN' },
        // Finance patch F13
        { id: 'cashflow', label: 'Cash flow', icon: TrendingUp, permission: 'ACCOUNTING_READ' },
        // Finance patch F21: yearly budgets against actual, and 13 weeks of expected cash.
        { id: 'budgets', label: 'Budgets', icon: Wallet, permission: 'ACCOUNTING_READ' },
        { id: 'forecast', label: 'Cash forecast', icon: TrendingUp, permission: 'ACCOUNTING_READ' },
        { id: 'bycentre', label: 'By cost centre', icon: FileBarChart, permission: 'ACCOUNTING_READ' },
        { id: 'profitability', label: 'Profitability', icon: TrendingUp, permission: 'ACCOUNTING_READ' },
        // Finance patch F26: groups of companies and consolidated statements.
        { id: 'group', label: 'Company group', icon: Building2, permission: 'ACCOUNTING_READ' },
        { id: 'consolidation', label: 'Consolidation', icon: Scale, permission: 'ACCOUNTING_READ' },
        { id: 'aging', label: 'AR / AP Aging', icon: Users },
      ],
    },
    { label: 'Tax', sections: [{ id: 'vat', label: 'VAT Returns', icon: FileText }] },
  ],
}

export const ACCOUNTANT_SECTIONS: ModuleSections = {
  moduleKey: 'accountant',
  basePath: '/accountant',
  title: 'Accountant',
  icon: Briefcase,
  defaultSection: 'dashboard',
  groups: [
    { label: 'Overview', sections: [{ id: 'dashboard', label: 'Dashboard', icon: BarChart2 }] },
    {
      label: 'Clients',
      sections: [
        { id: 'clients', label: 'Clients', icon: Users },
        { id: 'groups', label: 'Client groups', icon: Users },
        { id: 'branches', label: 'Branches', icon: Building2 },
        { id: 'deadlines', label: 'Compliance', icon: Calendar },
      ],
    },
    {
      label: 'Work & billing',
      sections: [
        { id: 'time', label: 'Time', icon: Clock },
        { id: 'billing', label: 'Billing', icon: FileText },
        // Finance patch F22: recurring services with runs to bill, and who has how much on.
        { id: 'services', label: 'Recurring services', icon: Repeat },
        { id: 'workload', label: 'Workload & WIP', icon: BarChart2 },
        { id: 'attention', label: 'Needs attention', icon: AlertTriangle },
      ],
    },
    {
      label: 'Records',
      sections: [
        { id: 'journals', label: 'Journals', icon: BookOpen },
        { id: 'workpapers', label: 'Workpapers', icon: FolderOpen },
        { id: 'taxrules', label: 'Tax rules', icon: ScrollText },
        { id: 'riskrules', label: 'Risk rules', icon: ShieldAlert },
        { id: 'usage', label: 'Usage', icon: BarChart3 },
      ],
    },
  ],
}

export const HR_SECTIONS: ModuleSections = {
  moduleKey: 'hr',
  basePath: '/hr',
  title: 'HR & Payroll',
  icon: Users,
  // HR has always opened on the employee register, not the dashboard.
  defaultSection: 'employees',
  groups: [
    { label: 'Overview', sections: [{ id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard }] },
    {
      label: 'People',
      sections: [
        { id: 'employees', label: 'Employees', icon: Users },
        { id: 'leave', label: 'Leave', icon: Calendar },
        { id: 'attendance', label: 'Attendance', icon: Clock },
        { id: 'onboarding', label: 'Onboarding', icon: UserPlus, anyPermission: ['HR_READ', 'HR_MANAGE', 'HR_TEAM_READ', 'HR_ONBOARDING_MANAGE'] },
        { id: 'disciplinary', label: 'Employee relations', icon: AlertOctagon },
        { id: 'letters', label: 'Letters', icon: Mail },
        { id: 'performance', label: 'Performance', icon: Target },
        { id: 'my-training', label: 'My training', icon: GraduationCap },
        { id: 'my-profile', label: 'My profile', icon: UserCheck },
        { id: 'my-pay', label: 'My pay', icon: Wallet },
        { id: 'my-leave', label: 'My leave', icon: CalendarCheck },
        { id: 'my-tax-certificates', label: 'My tax certificates', icon: FileText },
        { id: 'team-training', label: 'Team training', icon: UserCheck },
        { id: 'hr-reports', label: 'Reports', icon: FileBarChart, anyPermission: ['HR_REPORT_READ'] },
      ],
    },
    {
      label: 'Payroll & compliance',
      sections: [
        { id: 'payroll', label: 'Payroll', icon: DollarSign },
        { id: 'payroll-checks', label: 'Payroll checks', icon: ShieldCheck, anyPermission: ['PAYROLL_READ', 'PAYROLL_RUN', 'PAYROLL_PREPARE', 'PAYROLL_APPROVE', 'PAYROLL_FINALISE', 'PAYROLL_CONFIGURATION_ADMIN'] },
        { id: 'tax-certificates', label: 'Tax certificates', icon: FileCheck, anyPermission: ['PAYROLL_STATUTORY_EXPORT', 'PAYROLL_CERTIFICATE_ISSUE', 'PAYROLL_READ', 'PAYROLL_RUN'] },
        { id: 'compliance', label: 'Compliance', icon: FileText },
      ],
    },
  ],
}

export const BOOKINGS_SECTIONS: ModuleSections = {
  moduleKey: 'bookings',
  basePath: '/bookings',
  title: 'Bookings',
  icon: CalendarCheck,
  defaultSection: 'dashboard',
  groups: [
    { label: 'Overview', sections: [{ id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard }] },
    {
      label: 'Schedule',
      sections: [
        { id: 'calendar', label: 'Calendar', icon: Calendar },
        { id: 'bookings', label: 'Bookings', icon: Clock, liveBadge: 'bookings-pending' },
        { id: 'report', label: 'Reports', icon: BarChart3, anyPermission: ['BOOKINGS_MANAGE', 'BOOKINGS_ADMIN'] },
      ],
    },
    {
      label: 'Setup',
      sections: [
        { id: 'services', label: 'Services', icon: Briefcase },
        { id: 'staff', label: 'Staff', icon: Users },
        { id: 'rooms', label: 'Rooms', icon: DoorOpen },
        { id: 'availability', label: 'Availability', icon: Settings },
        { id: 'online', label: 'Online booking', icon: Globe },
        { id: 'privacy', label: 'Privacy', icon: ShieldCheck },
      ],
    },
  ],
}

export const TRAINING_PROVIDER_SECTIONS: ModuleSections = {
  moduleKey: 'trainingprovider',
  // Note: /training-provider/portal/* is the client portal, routed separately
  // outside the staff shell, and is unaffected.
  basePath: '/training-provider',
  title: 'Training Provider',
  icon: GraduationCap,
  defaultSection: 'dashboard',
  groups: [
    { label: 'Overview', sections: [{ id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard }] },
    {
      label: 'Clients & courses',
      sections: [
        { id: 'clients', label: 'Clients', icon: Building2 },
        { id: 'courses', label: 'Courses', icon: GraduationCap },
      ],
    },
    {
      label: 'Delivery',
      sections: [
        { id: 'sessions', label: 'Sessions', icon: CalendarDays },
        { id: 'certificates', label: 'Certificates', icon: Award },
      ],
    },
    {
      label: 'Accreditation & programmes',
      sections: [
        { id: 'accreditation', label: 'Accreditation', icon: ShieldCheck },
        { id: 'catalogue', label: 'Programme catalogue', icon: BookOpen },
        { id: 'learners', label: 'Learners', icon: Users },
        { id: 'practitioners', label: 'Facilitators & assessors', icon: UserCheck },
        { id: 'cohorts', label: 'Cohorts & timetable', icon: CalendarRange },
        { id: 'assessment', label: 'Assessment', icon: ClipboardCheck },
        { id: 'quality', label: 'Quality audits', icon: ListChecks },
        { id: 'reporting', label: 'Reporting', icon: CalendarClock },
      ],
    },
    { label: 'Setup', sections: [{ id: 'profile', label: 'Academy Profile', icon: Landmark }] },
  ],
}

export const LEGAL_COMPLIANCE_SECTIONS: ModuleSections = {
  moduleKey: 'legalcompliance',
  basePath: '/legalcompliance',
  title: 'Legal & Compliance',
  icon: Scale,
  defaultSection: 'dashboard',
  groups: [
    {
      label: 'Overview',
      sections: [
        { id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard },
        { id: 'executive', label: 'Executive overview', icon: Gauge },
      ],
    },
    {
      label: 'Regulatory',
      sections: [
        { id: 'regulatory', label: 'Regulatory register', icon: BookMarked },
        { id: 'applicability', label: 'Applicability', icon: ListChecks },
        { id: 'changes', label: 'Regulatory changes', icon: GitCompare },
        { id: 'monitoring', label: 'Regulatory monitoring', icon: Radar },
        { id: 'obligations', label: 'Obligations', icon: ClipboardList },
        { id: 'calendar', label: 'Calendar', icon: CalendarDays },
      ],
    },
    {
      label: 'Risk & controls',
      sections: [
        { id: 'risks', label: 'Risk register', icon: ShieldAlert },
        { id: 'controls', label: 'Controls', icon: ShieldCheck },
        { id: 'testing', label: 'Control testing', icon: FlaskConical },
      ],
    },
    {
      label: 'Assurance',
      sections: [
        { id: 'audits', label: 'Audits', icon: ClipboardCheck },
        { id: 'findings', label: 'Findings', icon: Flag },
        { id: 'capa', label: 'Corrective actions', icon: Wrench },
      ],
    },
    {
      label: 'Governance',
      sections: [
        { id: 'policies', label: 'Policies', icon: ScrollText },
        { id: 'attestations', label: 'Attestations', icon: FileSignature },
        { id: 'declarations', label: 'Declarations', icon: UserCheck },
        { id: 'committees', label: 'Committees', icon: Users },
        { id: 'written-resolutions', label: 'Written resolutions', icon: FileSignature },
        { id: 'ethics', label: 'Conflicts & ethics', icon: HeartHandshake },
        { id: 'licences', label: 'Licences & permits', icon: BadgeCheck },
      ],
    },
    {
      label: 'Privacy & incidents',
      sections: [
        { id: 'privacy', label: 'Privacy & PAIA', icon: ShieldHalf },
        { id: 'popia', label: 'POPIA register', icon: Lock },
        { id: 'dsar', label: 'DSAR requests', icon: FileSearch },
        { id: 'incidents', label: 'Incidents', icon: Siren },
        { id: 'fica', label: 'FICA', icon: Landmark, anyPermission: ['LEGALCOMPLIANCE_FICA_MANAGE', 'LEGALCOMPLIANCE_ADMIN'] },
      ],
    },
    {
      label: 'Third parties & matters',
      sections: [
        { id: 'thirdparties', label: 'Third parties', icon: Building2 },
        { id: 'litigation', label: 'Litigation', icon: Gavel },
        {
          id: 'providers', label: 'Clients & providers', icon: Handshake,
          anyPermission: ['LEGALCOMPLIANCE_PROVIDER_MANAGE', 'LEGALCOMPLIANCE_PROVIDER_CONSULT', 'LEGALCOMPLIANCE_ADMIN'],
        },
      ],
    },
    {
      label: 'Resilience & ESG',
      sections: [
        { id: 'continuity', label: 'Business continuity', icon: LifeBuoy },
        { id: 'esg', label: 'ESG', icon: Leaf },
      ],
    },
    { label: 'Insights', 
      sections: [
        { id: 'reports', label: 'Reports', icon: FileBarChart },
        { id: 'ecosystem', label: 'Across HandyFlow', icon: Network, anyPermission: ['LEGALCOMPLIANCE_MANAGE', 'LEGALCOMPLIANCE_ADMIN'] },
    ] },
  ],
}

export const EARTHMOVING_SECTIONS: ModuleSections = {
  moduleKey: 'earthmoving',
  basePath: '/earthmoving',
  title: 'Earthmoving',
  icon: HardHat,
  defaultSection: 'dashboard',
  groups: [
    { label: 'Overview', sections: [{ id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard }] },
    {
      label: 'Fleet & sites',
      sections: [
        { id: 'assets', label: 'Fleet', icon: Truck },
        { id: 'sites', label: 'Sites', icon: MapPin },
        { id: 'deployments', label: 'Deployments', icon: PinIcon },
        { id: 'hire', label: 'Hire charges', icon: Receipt, permission: 'EARTHMOVING_ADMIN' },
        { id: 'billing', label: 'Monthly billing', icon: CalendarClock, permission: 'EARTHMOVING_ADMIN' },
        { id: 'field', label: 'Field capture', icon: Smartphone },
        { id: 'tracking', label: 'Tracking', icon: MapPin },
        { id: 'disposals', label: 'Disposals', icon: Archive },
      ],
    },
    {
      label: 'Operations',
      sections: [
        { id: 'inspections', label: 'Inspections', icon: CheckSquare },
        { id: 'checklists', label: 'Checklists', icon: ListChecks },
        { id: 'documents', label: 'Documents', icon: FileText },
        { id: 'workorders', label: 'Work Orders', icon: ClipboardList },
        { id: 'plans', label: 'Service Plans', icon: CalendarClock },
        { id: 'maintenance', label: 'Maintenance', icon: Wrench },
        { id: 'operators', label: 'Operator Logs', icon: Users },
      ],
    },
    { label: 'Safety', sections: [
      { id: 'incidents', label: 'Incidents', icon: AlertTriangle },
      { id: 'alerts', label: 'Alerts', icon: Bell },
    ] },
    { label: 'Reports', sections: [
      { id: 'profitability', label: 'Profitability', icon: FileBarChart, permission: 'EARTHMOVING_ADMIN' },
      { id: 'report-revenue', label: 'Revenue by customer', icon: Coins, permission: 'EARTHMOVING_ADMIN' },
      { id: 'report-utilisation', label: 'Machine utilisation', icon: Gauge },
      { id: 'report-downtime', label: 'Downtime', icon: AlertTriangle },
      { id: 'report-compliance', label: 'Service compliance', icon: ShieldCheck },
    ] },
  ],
}

export const SUPPLY_CHAIN_SECTIONS: ModuleSections = {
  // The sidebar registry key uses an underscore; the URL uses a hyphen.
  moduleKey: 'supply_chain',
  basePath: '/supply-chain',
  title: 'Supply Chain',
  icon: Truck,
  defaultSection: 'dashboard',
  groups: [
    { label: 'Overview', sections: [{ id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard }] },
    {
      label: 'Purchasing',
      sections: [
        { id: 'suppliers', label: 'Suppliers', icon: Users },
        { id: 'purchase-orders', label: 'Purchase Orders', icon: ShoppingCart },
        { id: 'invoices', label: 'Supplier Invoices', icon: FileText },
        { id: 'requisitions', label: 'Requisitions', icon: ClipboardList, anyPermission: ['SCM_REQUISITION_CREATE', 'SCM_REQUISITION_APPROVE', 'SCM_ADMIN'] },
        { id: 'rfqs', label: 'Tenders & RFQs', icon: Scale, anyPermission: ['SCM_RFQ_MANAGE', 'SCM_ORDER', 'SCM_READ', 'SCM_ADMIN'] },
        { id: 'budgets', label: 'Budgets', icon: Wallet, anyPermission: ['SCM_BUDGET_READ', 'SCM_BUDGET_MANAGE', 'SCM_ADMIN'] },
        { id: 'contracts', label: 'Contracts', icon: FileSignature, anyPermission: ['SCM_READ', 'SCM_CONTRACT_READ', 'SCM_CONTRACT_MANAGE', 'SCM_ADMIN'] },
        { id: 'policy', label: 'Policy & price approvals', icon: Scale, anyPermission: ['SCM_READ', 'SCM_PRICE_OVERRIDE_APPROVE', 'SCM_ADMIN'] },
      ],
    },
    {
      label: 'Stock',
      sections: [
        { id: 'inventory', label: 'Inventory', icon: Package },
        { id: 'replenishment', label: 'Replenishment', icon: PackageSearch, anyPermission: ['SCM_READ', 'SCM_REQUISITION_CREATE', 'SCM_ADMIN'] },
        { id: 'stock-counts', label: 'Stock counts', icon: ClipboardCheck, anyPermission: ['SCM_READ', 'SCM_COUNT', 'SCM_VARIANCE_APPROVE', 'SCM_ADMIN'] },
        { id: 'quality', label: 'Quality & quarantine', icon: ShieldAlert, anyPermission: ['SCM_READ', 'SCM_QUALITY_MANAGE', 'SCM_ADMIN'] },
        { id: 'returns', label: 'Returns & claims', icon: Undo2, anyPermission: ['SCM_READ', 'SCM_RETURN_MANAGE', 'SCM_RETURN_APPROVE', 'SCM_ADMIN'] },
      ],
    },
    { label: 'Insight', sections: [{ id: 'analytics', label: 'Analytics', icon: BarChart3, anyPermission: ['SCM_READ', 'SCM_ADMIN'] }] },
    { label: 'Administration', sections: [{ id: 'access', label: 'Roles & approvals', icon: ShieldCheck, anyPermission: ['ROLE_READ', 'ROLE_MANAGE'] }] },
  ],
}

export const COMPLIANCE_TENDER_SECTIONS: ModuleSections = {
  moduleKey: 'compliancetender',
  // Tender detail pages live at /compliancetender/tenders/:id (a separate,
  // more specific route); the "Tenders" section stays highlighted on them.
  basePath: '/compliancetender',
  title: 'Business Compliance & Tender',
  icon: ClipboardCheck,
  defaultSection: 'dashboard',
  groups: [
    { label: 'Overview', sections: [{ id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard }] },
    {
      label: 'Compliance',
      sections: [
        { id: 'registrations', label: 'Registrations', icon: ShieldCheck },
        { id: 'documents', label: 'Documents', icon: FileText },
        { id: 'deadlines', label: 'Deadlines', icon: CalendarClock },
        { id: 'requirements', label: 'Requirements', icon: ListChecks },
      ],
    },
    { label: 'Tenders', sections: [{ id: 'tenders', label: 'Tenders', icon: Briefcase }, { id: 'rates', label: 'Rates library', icon: Coins }] },
  ],
}

export const EVENTS_SECTIONS: ModuleSections = {
  moduleKey: 'events',
  basePath: '/events',
  title: 'Events',
  icon: PartyPopper,
  // Opens on the list, as it always has.
  defaultSection: 'events',
  groups: [
    { label: 'Overview', sections: [{ id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard }] },
    { label: 'Events', sections: [{ id: 'events', label: 'Events', icon: Calendar }, { id: 'calendar', label: 'Calendar', icon: CalendarDays }] },
    {
      // These work on the event picked in the list; the page shows the
      // current selection under its title.
      label: 'Selected event',
      sections: [
        { id: 'overview', label: 'Overview', icon: LayoutDashboard },
        { id: 'tickets', label: 'Ticket types', icon: Tags },
        { id: 'guests', label: 'Guests', icon: Users },
        { id: 'add-guests', label: 'Add guests', icon: UserPlus },
        { id: 'waitlist', label: 'Waitlist', icon: ListPlus },
        { id: 'payments', label: 'Payments', icon: CreditCard },
        { id: 'budget', label: 'Budget & costs', icon: Wallet },
        { id: 'programme', label: 'Run sheet', icon: CalendarClock },
        { id: 'checklist', label: 'Checklist', icon: ListChecks },
        { id: 'staff', label: 'Roster', icon: UserCheck },
        { id: 'incidents', label: 'Incidents', icon: Siren },
        { id: 'vendors', label: 'Vendors', icon: Truck },
        { id: 'analytics', label: 'Analytics', icon: BarChart2 },
        { id: 'event-reports', label: 'Reports & close-out', icon: FileBarChart },
        { id: 'audit', label: 'Audit trail', icon: History },
      ],
    },
  ],
}

export const CONTRACTING_SECTIONS: ModuleSections = {
  moduleKey: 'contracting',
  basePath: '/contracts',
  title: 'Contracting',
  icon: FilePlus,
  // Contracting has always opened on the contract list, not the dashboard.
  defaultSection: 'contracts',
  groups: [
    { label: 'Overview', sections: [{ id: 'dashboard', label: 'Dashboard', icon: BarChart2, anyPermission: ['CONTRACTS_READ', 'CONTRACTS_MANAGE', 'CONTRACTS_ADMIN'] }] },
    {
      label: 'Contracts',
      sections: [
        { id: 'contracts', label: 'Contracts', icon: FileText, anyPermission: ['CONTRACTS_READ', 'CONTRACTS_MANAGE', 'CONTRACTS_ADMIN'] },
        { id: 'templates', label: 'Templates', icon: LayoutTemplate, anyPermission: ['CONTRACTS_READ', 'CONTRACTS_TEMPLATES', 'CONTRACTS_MANAGE', 'CONTRACTS_ADMIN'] },
        { id: 'approvals', label: 'Approvals', icon: ShieldCheck, anyPermission: ['CONTRACTS_READ', 'CONTRACTS_TEMPLATES', 'CONTRACTS_MANAGE', 'CONTRACTS_ADMIN'] },
        { id: 'authority', label: 'Signing authority', icon: KeyRound, feature: 'AUTHORITY', anyPermission: ['CONTRACTS_READ', 'CONTRACTS_TEMPLATES', 'CONTRACTS_MANAGE', 'CONTRACTS_ADMIN'] },
        { id: 'clauses', label: 'Clause library', icon: BookOpen, feature: 'CLAUSES', anyPermission: ['CONTRACTS_READ', 'CONTRACTS_TEMPLATES', 'CONTRACTS_MANAGE', 'CONTRACTS_ADMIN'] },
        { id: 'risk-rules', label: 'Risk rules', icon: ShieldAlert, feature: 'RISK', anyPermission: ['CONTRACTS_READ', 'CONTRACTS_TEMPLATES', 'CONTRACTS_MANAGE', 'CONTRACTS_ADMIN'] },
      ],
    },
    {
      label: 'Lifecycle',
      sections: [
        { id: 'obligations', label: 'Obligations', icon: ListChecks, anyPermission: ['CONTRACTS_READ', 'CONTRACTS_MANAGE', 'CONTRACTS_ADMIN'] },
        { id: 'renewals', label: 'Renewals', icon: CalendarClock, anyPermission: ['CONTRACTS_READ', 'CONTRACTS_MANAGE', 'CONTRACTS_ADMIN'] },
        { id: 'reports', label: 'Reports', icon: BarChart2, anyPermission: ['CONTRACTS_READ', 'CONTRACTS_MANAGE', 'CONTRACTS_ADMIN'] },
        { id: 'usage', label: 'Usage', icon: BarChart2, anyPermission: ['CONTRACTS_ADMIN'] },
      ],
    },
  ],
}

export const AP_SECTIONS: ModuleSections = {
  moduleKey: 'ap',
  basePath: '/ap',
  title: 'Accounts Payable',
  icon: CreditCard,
  defaultSection: 'bills',
  groups: [
    {
      label: 'Payables',
      sections: [
        { id: 'bills', label: 'Bills', icon: FileText },
        { id: 'batches', label: 'EFT Batches', icon: CreditCard },
        { id: 'credit-notes', label: 'Credit Notes', icon: FileText },
        { id: 'recurring', label: 'Recurring', icon: RefreshCw },
      ],
    },
    {
      label: 'Suppliers & reporting',
      sections: [
        { id: 'suppliers', label: 'Suppliers', icon: Landmark },
        { id: 'aging', label: 'Aging', icon: Users },
      ],
    },
  ],
}

export const PROPERTY_SECTIONS: ModuleSections = {
  moduleKey: 'property',
  basePath: '/property',
  title: 'Property',
  icon: Building2,
  defaultSection: 'dashboard',
  groups: [
    { label: 'Overview', sections: [{ id: 'dashboard', label: 'Dashboard', icon: BarChart2 }] },
    {
      label: 'Portfolio',
      sections: [
        { id: 'properties', label: 'Properties', icon: Building2 },
        { id: 'leases', label: 'Leases', icon: FileText },
      ],
    },
    {
      label: 'Operations',
      sections: [
        { id: 'payments', label: 'Payments', icon: CreditCard },
        { id: 'inspections', label: 'Inspections', icon: ClipboardList },
        { id: 'maintenance', label: 'Maintenance', icon: HardHat },
      ],
    },
    {
      label: 'Money',
      sections: [
        { id: 'billing', label: 'Billing run', icon: Calculator },
        { id: 'ledger', label: 'Tenant accounts', icon: Receipt },
        { id: 'arrears', label: 'Arrears', icon: AlertTriangle },
        { id: 'deposits', label: 'Deposits', icon: Wallet },
        { id: 'bank', label: 'Bank import', icon: Receipt },
        { id: 'debit', label: 'Debit orders', icon: CreditCard },
      ],
    },
    {
      label: 'Compliance',
      sections: [
        { id: 'notices', label: 'Notices', icon: Gavel },
        { id: 'screening', label: 'Screening', icon: ShieldCheck },
        { id: 'commercial', label: 'Commercial leases', icon: Building2 },
        { id: 'late', label: 'Late fees and interest', icon: Clock },
        { id: 'settings', label: 'Settings', icon: Settings },
      ],
    },
    {
      label: 'Owners',
      sections: [
        { id: 'owners', label: 'Owners', icon: Users },
        { id: 'ownerstatements', label: 'Owner statements', icon: FileText },
        { id: 'trust', label: 'Trust account', icon: Wallet },
      ],
    },
    {
      label: 'Control',
      sections: [
        { id: 'access', label: 'Staff access', icon: Users },
        { id: 'approvals', label: 'Approvals', icon: CheckCircle2 },
        { id: 'rules', label: 'Approval rules', icon: Settings },
        { id: 'privacy', label: 'Privacy (POPIA)', icon: ShieldCheck },
      ],
    },
  ],
}

export const CLINIC_SECTIONS: ModuleSections = {
  moduleKey: 'clinic',
  basePath: '/clinic',
  title: 'Clinic',
  icon: Stethoscope,
  defaultSection: 'dashboard',
  groups: [
    { label: 'Overview', sections: [{ id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard }] },
    {
      label: 'Front desk',
      sections: [
        { id: 'schedule', label: 'Schedule', icon: CalendarDays, anyPermission: ['CLINIC_APPOINTMENT_READ', 'CLINIC_READ'] },
        { id: 'waiting-room', label: "Today's queue", icon: UserCheck, anyPermission: ['CLINIC_APPOINTMENT_READ', 'CLINIC_READ'] },
        { id: 'waitlist', label: 'Cancellation list', icon: ListPlus, anyPermission: ['CLINIC_APPOINTMENT_READ', 'CLINIC_READ'] },
        { id: 'recalls', label: 'Recalls', icon: CalendarClock, anyPermission: ['CLINIC_RECALL_READ', 'CLINIC_READ'] },
      ],
    },
    {
      label: 'Patient care',
      sections: [
        { id: 'patients', label: 'Patients', icon: Users, anyPermission: ['CLINIC_PATIENT_READ', 'CLINIC_READ'] },
        { id: 'drafts', label: 'Drafts', icon: FileClock, anyPermission: ['CLINIC_CONSULTATION_UPDATE', 'CLINIC_CLINICAL_WRITE'] },
        { id: 'handoff', label: 'Handoff queue', icon: ArrowRightLeft, anyPermission: ['CLINIC_NURSE_HANDOFF', 'CLINIC_CLINICAL_WRITE'] },
        { id: 'lab-inbox', label: 'Results inbox', icon: FlaskConical, anyPermission: ['CLINIC_RESULT_READ', 'CLINIC_READ'] },
      ],
    },
    {
      label: 'Money',
      sections: [
        { id: 'claims', label: 'Claims', icon: CreditCard, anyPermission: ['CLINIC_CLAIM_READ', 'CLINIC_BILLING_READ'] },
        { id: 'billing', label: 'Billing', icon: BarChart2, anyPermission: ['CLINIC_BILL_READ', 'CLINIC_BILLING_READ'] },
        { id: 'reports', label: 'Reports', icon: FileBarChart, anyPermission: ['CLINIC_REPORT_READ'] },
      ],
    },
    {
      label: 'Practice setup',
      sections: [
        { id: 'practitioners', label: 'Practitioners', icon: Stethoscope, anyPermission: ['CLINIC_PRACTITIONER_READ', 'CLINIC_READ'] },
        { id: 'rooms', label: 'Rooms', icon: DoorOpen, anyPermission: ['CLINIC_APPOINTMENT_READ', 'CLINIC_READ'] },
        { id: 'working-hours', label: 'Working hours', icon: Clock, anyPermission: ['CLINIC_APPOINTMENT_READ', 'CLINIC_READ'] },
        { id: 'time-off', label: 'Time off', icon: CalendarRange, anyPermission: ['CLINIC_APPOINTMENT_READ', 'CLINIC_READ'] },
        { id: 'closures', label: 'Closures', icon: Lock, anyPermission: ['CLINIC_APPOINTMENT_READ', 'CLINIC_READ'] },
        { id: 'letterheads', label: 'Letterheads', icon: FileText, anyPermission: ['CLINIC_LETTERHEAD_MANAGE', 'CLINIC_ADMIN'] },
        { id: 'ai-help', label: 'AI help', icon: Sparkles, anyPermission: ['CLINIC_ADMIN'] },
      ],
    },
    {
      label: 'Governance',
      sections: [
        { id: 'access-log', label: 'Access log', icon: ShieldCheck, anyPermission: ['CLINIC_ACCESS_LOG_READ', 'CLINIC_ADMIN'] },
        { id: 'break-glass', label: 'Break-glass review', icon: Siren, anyPermission: ['CLINIC_BREAK_GLASS_REVIEW'] },
        { id: 'question-library', label: 'Question library', icon: ListChecks, anyPermission: ['CLINIC_CONTENT_ADMIN', 'CLINIC_CONTENT_APPROVE'] },
        { id: 'visit-stages', label: 'Required stages', icon: ClipboardCheck, anyPermission: ['CLINIC_CONTENT_ADMIN', 'CLINIC_CONTENT_APPROVE'] },
        { id: 'growth-reference', label: 'Growth references', icon: Sprout, anyPermission: ['CLINIC_CONTENT_ADMIN', 'CLINIC_CONTENT_APPROVE'] },
        { id: 'issued-documents', label: 'Issued documents', icon: FileCheck, anyPermission: ['CLINIC_DOCUMENT_VOID', 'CLINIC_ADMIN'] },
      ],
    },
  ],
}

export const DEBT_COLLECTION_SECTIONS: ModuleSections = {
  moduleKey: 'debtcollection',
  basePath: '/debtcollection',
  title: 'Debt Collection',
  icon: Landmark,
  defaultSection: 'dashboard',
  groups: [
    { label: 'Overview', sections: [{ id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard }] },
    { label: 'Collections', sections: [{ id: 'work', label: 'My Work', icon: ListChecks }, { id: 'cases', label: 'Cases', icon: Landmark }, { id: 'intake', label: 'Overdue, no case', icon: ListChecks, anyPermission: ['DEBTCOLLECTION_MANAGE', 'DEBTCOLLECTION_ADMIN'] }, { id: 'duplicates', label: 'Possible duplicates', icon: ListChecks, anyPermission: ['DEBTCOLLECTION_MANAGE', 'DEBTCOLLECTION_ADMIN'] }, { id: 'write-offs', label: 'Write-off requests', icon: ListChecks, permission: 'DEBTCOLLECTION_ADMIN' }, { id: 'settlements', label: 'Settlement offers', icon: ListChecks, permission: 'DEBTCOLLECTION_ADMIN' }, { id: 'do-not-contact', label: 'Do not contact', icon: ListChecks, anyPermission: ['DEBTCOLLECTION_MANAGE', 'DEBTCOLLECTION_ADMIN'] }] },
    // Finance patch F23: when to call, remind, demand or review, by balance and days overdue.
    { label: 'Setup', sections: [{ id: 'strategies', label: 'Strategies', icon: GitBranch, permission: 'DEBTCOLLECTION_READ' }, { id: 'templates', label: 'Message templates', icon: GitBranch, permission: 'DEBTCOLLECTION_READ' }, { id: 'fees', label: 'Fee rules', icon: Coins, anyPermission: ['DEBTCOLLECTION_MANAGE', 'DEBTCOLLECTION_ADMIN'] }, { id: 'allocation', label: 'Allocation', icon: UserCheck, anyPermission: ['DEBTCOLLECTION_MANAGE', 'DEBTCOLLECTION_ADMIN'] }, { id: 'teams', label: 'Teams', icon: UserCheck, permission: 'DEBTCOLLECTION_READ' }, { id: 'case-rules', label: 'Case rules', icon: GitBranch, anyPermission: ['DEBTCOLLECTION_MANAGE', 'DEBTCOLLECTION_ADMIN'] }, { id: 'prescription', label: 'Prescription watch', icon: Gavel, anyPermission: ['DEBTCOLLECTION_MANAGE', 'DEBTCOLLECTION_ADMIN'] }] },
  ],
}

/**
 * Audit Readiness (key externalaudit, called External Audit until V1545) is for the business being audited: invite auditors, link your audit firm, evidence requests, queries,
 * audit pack. The audit firm's own workspace is Audit Firm (below); the two used to share one module.
 */
export const EXTERNAL_AUDIT_SECTIONS: ModuleSections = {
  moduleKey: 'externalaudit',
  basePath: '/external-audit',
  title: 'Audit Readiness',
  icon: FileSearch,
  defaultSection: 'overview',
  groups: [
    { label: 'Overview', sections: [{ id: 'overview', label: 'Overview', icon: LayoutDashboard }] },
    { label: 'Your audit', sections: [
      { id: 'auditors', label: 'Auditors & audit firm', icon: ShieldCheck },
      { id: 'received', label: 'From your auditors', icon: FileText },
      { id: 'shared', label: 'Shared with auditors', icon: ShieldCheck },
      { id: 'requests', label: 'Requests & queries', icon: ListChecks },
      { id: 'pack', label: 'Audit pack', icon: FileCheck },
      { id: 'engagements', label: 'Engagements', icon: FileSearch },
    ] },
  ],
}

/** Audit Firm (key auditpractice, called Auditor Practice until V1545): the audit firm's workspace. Needs that module and AUDITPRACTICE_READ. */
export const AUDITOR_PRACTICE_SECTIONS: ModuleSections = {
  moduleKey: 'auditpractice',
  basePath: '/auditor-practice',
  title: 'Audit Firm',
  icon: FileSearch,
  defaultSection: 'engagements',
  groups: [
    { label: 'Audit work', sections: [
      { id: 'engagements', label: 'Engagements', icon: FileSearch, permission: 'AUDITPRACTICE_READ' },
      { id: 'clients', label: 'Clients', icon: Building2, permission: 'AUDITPRACTICE_READ' },
    ] },
    { label: 'Firm', sections: [
      { id: 'methodology', label: 'Methodology', icon: ListChecks, permission: 'AUDITPRACTICE_READ' },
      { id: 'quality', label: 'Quality', icon: ClipboardCheck, permission: 'AUDITPRACTICE_READ' },
      { id: 'inspection', label: 'Inspection summary', icon: FileCheck, permission: 'AUDITPRACTICE_READ' },
      { id: 'firm', label: 'Firm profile', icon: UserCheck, permission: 'AUDITPRACTICE_READ' },
    ] },
  ],
}

export const MARKETING_SECTIONS: ModuleSections = {
  moduleKey: 'marketing',
  basePath: '/marketing',
  title: 'Marketing',
  icon: Megaphone,
  defaultSection: 'dashboard',
  groups: [
    { label: 'Overview', sections: [{ id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard }] },
    {
      label: 'Campaigns',
      sections: [
        { id: 'campaigns', label: 'Campaigns', icon: Megaphone },
        { id: 'templates', label: 'Templates', icon: FileText },
      ],
    },
    {
      label: 'Audience',
      sections: [
        { id: 'contacts', label: 'Contacts', icon: Users },
        { id: 'segments', label: 'Segments', icon: Filter },
      ],
    },
    { label: 'Automation', sections: [{ id: 'automation', label: 'Automation', icon: Workflow }] },
    { label: 'Insights', sections: [{ id: 'reports', label: 'Reports', icon: BarChart2 }] },
    { label: 'Setup', sections: [{ id: 'settings', label: 'Settings', icon: Settings }] },
  ],
}

export const TRAINING_SECTIONS: ModuleSections = {
  moduleKey: 'training',
  basePath: '/training',
  title: 'Training & L&D',
  icon: GraduationCap,
  defaultSection: 'dashboard',
  groups: [
    { label: 'Overview', sections: [{ id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard }] },
    {
      label: 'Learning',
      sections: [
        { id: 'courses', label: 'Courses', icon: GraduationCap },
        { id: 'sessions', label: 'Sessions', icon: CalendarDays },
        { id: 'certificates', label: 'Certificates', icon: Award },
        { id: 'required', label: 'Required training', icon: ListChecks },
      ],
    },
    { label: 'Settings', sections: [{ id: 'audit', label: 'Audit trail', icon: ShieldCheck, permission: 'TRAINING_AUDIT' }] },
  ],
}

export const WAREHOUSING_SECTIONS: ModuleSections = {
  moduleKey: 'warehousing',
  // /warehousing/portal/* is the client portal, routed separately outside the shell.
  basePath: '/warehousing',
  title: 'Warehousing',
  icon: Warehouse,
  defaultSection: 'dashboard',
  groups: [
    { label: 'Overview', sections: [{ id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard }] },
    {
      label: 'Clients & locations',
      sections: [
        { id: 'clients', label: 'Clients', icon: Building2 },
        { id: 'locations', label: 'Locations', icon: PinIcon },
      ],
    },
    {
      label: 'Operations',
      sections: [
        { id: 'stock', label: 'Stock', icon: Boxes },
        { id: 'scan', label: 'Scan', icon: ScanBarcode },
        { id: 'tasks', label: 'Tasks', icon: ListChecks },
        { id: 'replenishment', label: 'Replenishment', icon: PackageCheck },
        { id: 'slotting', label: 'Slotting', icon: ArrowDownUp },
        { id: 'transfers', label: 'Transfers', icon: ArrowRightLeft },
        { id: 'kitting', label: 'Kitting', icon: Boxes },
        { id: 'waves', label: 'Pick waves', icon: Layers },
        { id: 'cold', label: 'Cold chain', icon: Thermometer },
        { id: 'labour', label: 'Labour', icon: Timer },
        { id: 'labels', label: 'Labels', icon: QrCode },
        { id: 'dock', label: 'Dock', icon: DoorOpen },
        { id: 'dispatch', label: 'Dispatch', icon: Truck },
        { id: 'inspection', label: 'Inspection', icon: ClipboardCheck },
        { id: 'returns', label: 'Returns', icon: ArrowRightLeft },
        { id: 'lots', label: 'Lots & expiry', icon: CalendarClock },
        { id: 'webhooks', label: 'Webhooks', icon: Plug, anyPermission: ['WAREHOUSING_ADMIN', 'WAREHOUSING_INTEGRATIONS'] },
      ],
    },
    {
      label: 'Controls',
      sections: [
        { id: 'approvals', label: 'Approvals', icon: ShieldCheck, anyPermission: ['WAREHOUSING_MANAGE', 'WAREHOUSING_ADMIN', 'WAREHOUSING_ADJUST_APPROVE'] },
        { id: 'setup', label: 'Setup', icon: SlidersHorizontal, anyPermission: ['WAREHOUSING_ADMIN', 'WAREHOUSING_CONFIG', 'WAREHOUSING_TARIFF_MANAGE'] },
      ],
    },
  ],
}

export const COLLECTIONS_AGENCY_SECTIONS: ModuleSections = {
  moduleKey: 'collectionsagency',
  // /collections-agency/portal/* is the creditor-client portal, routed separately.
  basePath: '/collections-agency',
  title: 'Collections Agency',
  icon: Handshake,
  defaultSection: 'dashboard',
  groups: [
    { label: 'Overview', sections: [{ id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard }] },
    {
      label: 'Portfolio',
      sections: [
        { id: 'my-work', label: 'My work', icon: Gavel, anyPermission: ['COLLECTIONSAGENCY_MANAGE', 'COLLECTIONSAGENCY_ADMIN'] },
        { id: 'allocation', label: 'Allocation', icon: Gavel, anyPermission: ['COLLECTIONSAGENCY_MANAGE', 'COLLECTIONSAGENCY_ADMIN'] },
        { id: 'strategies', label: 'Strategies', icon: Gavel },
        { id: 'clients', label: 'Clients', icon: Users },
        { id: 'collectors', label: 'Collectors', icon: UserCog },
        { id: 'disputes', label: 'Disputes', icon: Gavel },
        { id: 'prescription', label: 'Prescription watch', icon: Gavel, anyPermission: ['COLLECTIONSAGENCY_MANAGE', 'COLLECTIONSAGENCY_ADMIN'] },
        { id: 'bank-check', label: 'Bank statement check', icon: Gavel, anyPermission: ['COLLECTIONSAGENCY_MANAGE', 'COLLECTIONSAGENCY_ADMIN'] },
      ],
    },
    { label: 'Setup', sections: [{ id: 'profile', label: 'Agency Profile', icon: Gavel }, { id: 'contact-hours', label: 'Contact hours', icon: Gavel }] },
  ],
}

export const INTERNAL_AUDIT_SECTIONS: ModuleSections = {
  moduleKey: 'internal-audit',
  basePath: '/internal-audit',
  title: 'Internal Audit',
  icon: ShieldCheck,
  // Reports is the landing section because it is the one section everybody who can reach the module may open: reviewers and
  // recipients of a report have no other audit permission, and a forbidden default section would redirect forever.
  defaultSection: 'reports',
  groups: [
    {
      label: 'Overview',
      sections: [
        { id: 'reports', label: 'Reports', icon: FileText },
        { id: 'committee', label: 'Risk & Control Report', icon: ShieldCheck, anyPermission: ['AUDIT_COMMITTEE_READ', 'AUDIT_READ'] },
        { id: 'committee-meetings', label: 'Committee meetings', icon: Users, anyPermission: ['AUDIT_COMMITTEE_READ', 'AUDIT_READ'] },
        { id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard, permission: 'AUDIT_READ' },
        { id: 'my-tasks', label: 'My Tasks', icon: ListChecks, permission: 'AUDIT_READ' },
      ],
    },
    {
      label: 'Audit programme',
      sections: [
        { id: 'universe', label: 'Audit Universe', icon: Database, permission: 'AUDIT_READ' },
        { id: 'risks', label: 'Risk register', icon: AlertTriangle, permission: 'AUDIT_READ' },
        { id: 'heat-map', label: 'Risk Heat Map', icon: Gauge, permission: 'AUDIT_READ' },
        { id: 'plans', label: 'Annual Plans', icon: CalendarRange, permission: 'AUDIT_READ' },
        { id: 'engagements', label: 'Engagements', icon: ClipboardList, permission: 'AUDIT_READ' },
        { id: 'findings', label: 'Findings & Remediation', icon: AlertTriangle, permission: 'AUDIT_READ' },
        { id: 'quality', label: 'Quality', icon: CheckCircle2, permission: 'AUDIT_READ' },
        { id: 'programme', label: 'Programme library', icon: ClipboardList, permission: 'AUDIT_READ' },
        { id: 'monitoring', label: 'Monitoring', icon: Radio, permission: 'AUDIT_READ' },
        { id: 'follow-ups', label: 'Follow-ups', icon: Repeat, permission: 'AUDIT_READ' },
        { id: 'investigations', label: 'Investigations', icon: Lock, permission: 'AUDIT_INVESTIGATE' },
      ],
    },
    {
      label: 'Setup',
      sections: [
        { id: 'settings', label: 'Audit Settings', icon: Settings, permission: 'AUDIT_READ' },
      ],
    },
  ],
}

// Modules that used to keep their own tab bar (or a single screen) inside the page. They now use the
// same sidebar context mode as the rest: "All modules", the module name, then its sections.

export const RECRUITER_SECTIONS: ModuleSections = {
  moduleKey: 'recruiter',
  basePath: '/recruiter',
  title: 'Recruiter',
  icon: UserCheck,
  defaultSection: 'dashboard',
  groups: [
    {
      label: 'Hiring',
      sections: [
        { id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard },
        { id: 'jobs', label: 'Job Postings', icon: Briefcase },
        { id: 'pipeline', label: 'Pipeline', icon: BarChart2 },
        { id: 'applications', label: 'Applications', icon: Users },
        { id: 'calendar', label: 'Interview calendar', icon: CalendarDays },
        { id: 'talent-pool', label: 'Talent Pool', icon: Users },
        { id: 'reports', label: 'Reports', icon: BarChart2, permission: 'RECRUITER_REPORTS' },
      ],
    },
    {
      label: 'Settings',
      sections: [
        { id: 'settings', label: 'Approvals & privacy', icon: ShieldCheck },
        { id: 'audit', label: 'Audit trail', icon: ShieldCheck, permission: 'RECRUITER_AUDIT' },
      ],
    },
  ],
}

export const CREATIVE_SECTIONS: ModuleSections = {
  moduleKey: 'creative',
  basePath: '/creative',
  title: 'Creative',
  icon: Palette,
  defaultSection: 'jobs',
  groups: [{ label: 'Overview', sections: [{ id: 'overview', label: 'Overview', icon: Palette, permission: 'CREATIVE_FINANCE' }, { id: 'enquiries', label: 'Enquiries', icon: Palette }, { id: 'jobs', label: 'Jobs', icon: Palette }, { id: 'workload', label: 'Workload', icon: Palette }, { id: 'assets', label: 'Assets', icon: Palette }, { id: 'retainers', label: 'Retainers', icon: Palette, permission: 'CREATIVE_FINANCE' }, { id: 'reports', label: 'Reports', icon: Palette, permission: 'CREATIVE_FINANCE' }] }],
}

export const CATALOGUE_SECTIONS: ModuleSections = {
  moduleKey: 'catalogue',
  basePath: '/catalogue',
  title: 'Catalogue',
  icon: Package,
  defaultSection: 'dashboard',
  groups: [{ label: 'Overview', sections: [
    { id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard },
    { id: 'items', label: 'Products & services', icon: Package },
    { id: 'categories', label: 'Categories', icon: Tags },
    { id: 'approvals', label: 'Item approvals', icon: CheckCircle2, anyPermission: ['CATALOGUE_APPROVE', 'CATALOGUE_WRITE', 'SETTINGS_MANAGE'] },
  ] }, { label: 'Pricing', sections: [
    { id: 'pricelists', label: 'Price lists', icon: Coins, anyPermission: ['CATALOGUE_PRICE_READ', 'CATALOGUE_PRICE_WRITE', 'CATALOGUE_PRICE_APPROVE', 'CATALOGUE_ADMIN'] },
    { id: 'priceapprovals', label: 'Price approvals', icon: CheckCircle2, anyPermission: ['CATALOGUE_PRICE_READ', 'CATALOGUE_PRICE_WRITE', 'CATALOGUE_PRICE_APPROVE'] },
  ] }, { label: 'Sales', sections: [
    { id: 'channels', label: 'Channels', icon: Store, anyPermission: ['CATALOGUE_PUBLISH', 'CATALOGUE_ADMIN', 'SETTINGS_MANAGE'] },
  ] }, { label: 'Data', sections: [
    { id: 'quality', label: 'Data quality', icon: AlertTriangle, anyPermission: ['CATALOGUE_WRITE', 'CATALOGUE_APPROVE', 'CATALOGUE_ADMIN', 'SETTINGS_MANAGE'] },
    { id: 'suggestions', label: 'Suggestions', icon: Sparkles, anyPermission: ['CATALOGUE_WRITE', 'SETTINGS_MANAGE'] },
    { id: 'reports', label: 'Reports', icon: BarChart2, anyPermission: ['CATALOGUE_WRITE', 'CATALOGUE_EXPORT', 'CATALOGUE_PRICE_READ', 'CATALOGUE_ADMIN', 'SETTINGS_MANAGE'] },
    { id: 'import', label: 'Import & export', icon: Upload, anyPermission: ['SETTINGS_MANAGE', 'CATALOGUE_IMPORT', 'CATALOGUE_EXPORT'] },
  ] }, { label: 'Setup', sections: [
    { id: 'units', label: 'Units of measure', icon: Ruler, anyPermission: ['CATALOGUE_ADMIN'] },
    { id: 'attributes', label: 'Attributes', icon: SlidersHorizontal, anyPermission: ['CATALOGUE_ADMIN'] },
  ] }],
}

export const COMPLIANCE_SERVICES_SECTIONS: ModuleSections = {
  moduleKey: 'complianceservices',
  basePath: '/complianceservices',
  title: 'Compliance Services',
  icon: Building2,
  defaultSection: 'dashboard',
  groups: [
    { label: 'Overview', sections: [{ id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard }, { id: 'queue', label: 'Work queue', icon: ListChecks }, { id: 'portfolio', label: 'Early warning', icon: AlertTriangle }, { id: 'clients', label: 'Clients', icon: Users }, { id: 'quality', label: 'Quality review', icon: ClipboardCheck }, { id: 'requests', label: 'Client queries', icon: MessageSquare }, { id: 'time', label: 'My time', icon: Clock }, { id: 'providers', label: 'Providers', icon: Briefcase }, { id: 'import', label: 'Import', icon: Upload, anyPermission: ['COMPLIANCE_SERVICES_MANAGE', 'COMPLIANCE_SERVICES_IMPORT_MANAGE', 'COMPLIANCE_SERVICES_ADMIN'] }, { id: 'reminders', label: 'Daily digest', icon: Bell, anyPermission: ['COMPLIANCE_SERVICES_ADMIN'] }, { id: 'usage', label: 'Usage', icon: BarChart3, anyPermission: ['COMPLIANCE_SERVICES_ADMIN'] }] },
    { label: 'Regulatory', sections: [{ id: 'catalogue', label: 'Obligation catalogue', icon: BookOpen }, { id: 'regulatory', label: 'Regulatory changes', icon: Gavel }] },
    { label: 'Commercial', sections: [{ id: 'services', label: 'Service catalogue', icon: Briefcase }, { id: 'pricebook', label: 'Price book', icon: Receipt }, { id: 'quotes', label: 'Quotes', icon: FileText }, { id: 'agreements', label: 'Agreements', icon: FileSignature }, { id: 'billing', label: 'Billing', icon: CalendarClock }, { id: 'profitability', label: 'Profitability', icon: TrendingUp, anyPermission: ['COMPLIANCE_SERVICES_ADMIN'] }, { id: 'approvalrules', label: 'Approval rules', icon: Scale, anyPermission: ['COMPLIANCE_SERVICES_READ', 'COMPLIANCE_SERVICES_MANAGE', 'COMPLIANCE_SERVICES_ADMIN'] }] },
  ],
}

export const DESK_SECTIONS: ModuleSections = {
  moduleKey: 'desk',
  basePath: '/desk',
  title: 'Desk Support',
  icon: Headphones,
  defaultSection: 'tickets',
  groups: [
    { label: 'Overview', sections: [{ id: 'tickets', label: 'Tickets', icon: Headphones }] },
    {
      label: 'Service',
      sections: [
        { id: 'catalogue', label: 'Service catalogue', icon: ListChecks },
        { id: 'knowledge', label: 'Knowledge base', icon: BookOpen },
        { id: 'approvals', label: 'Approvals', icon: ShieldCheck, permission: 'DESK_MANAGE' },
        { id: 'records', label: 'Problems & changes', icon: AlertTriangle, permission: 'DESK_READ' },
        { id: 'reports', label: 'Reports', icon: BarChart2, permission: 'DESK_MANAGE' },
      ],
    },
    {
      label: 'Setup',
      sections: [
        { id: 'teams', label: 'Teams', icon: Users, permission: 'DESK_ADMIN' },
        { id: 'categories', label: 'Categories', icon: Tags, permission: 'DESK_ADMIN' },
        { id: 'automation', label: 'Automation', icon: Repeat, permission: 'DESK_ADMIN' },
        { id: 'settings', label: 'Settings', icon: Settings, permission: 'DESK_ADMIN' },
      ],
    },
  ],
}

export const EXPENSES_SECTIONS: ModuleSections = {
  moduleKey: 'expenses',
  basePath: '/expenses',
  title: 'Expenses',
  icon: Wallet,
  defaultSection: 'claims',
  groups: [
    { label: 'Overview', sections: [{ id: 'claims', label: 'Claims', icon: Receipt }] },
    {
      label: 'Control',
      sections: [
        // Finance patch F18: limits and receipt rules; paying claims out in batches.
        { id: 'policies', label: 'Policies', icon: ListChecks, permission: 'USER_CREATE' },
        { id: 'batches', label: 'Payouts', icon: Wallet, permission: 'EXPENSES_READ' },
      ],
    },
  ],
}

export const POS_SECTIONS: ModuleSections = {
  moduleKey: 'pos',
  basePath: '/pos',
  title: 'POS & Stock',
  icon: ShoppingCart,
  defaultSection: 'sell',
  groups: [
    {
      label: 'Point of sale',
      sections: [
        { id: 'sell', label: 'POS Terminal', icon: ShoppingCart },
        { id: 'transactions', label: 'Transactions', icon: Receipt },
        { id: 'reports', label: 'Sales reports', icon: BarChart3, permission: 'POS_READ' },
        { id: 'laybys', label: 'Laybys', icon: ClipboardCheck, permission: 'POS_SELL' },
        { id: 'promotions', label: 'Promotions', icon: BarChart2, permission: 'POS_MANAGE' },
        { id: 'cash-ups', label: 'Cash-ups', icon: Calculator, permission: 'POS_READ' },
        { id: 'margin', label: 'Margin', icon: BarChart2, permission: 'POS_MANAGE' },
        { id: 'ledger-check', label: 'Ledger check', icon: FileCheck, permission: 'POS_MANAGE' },
        { id: 'untyped-items', label: 'Items with no type', icon: ClipboardCheck, permission: 'POS_MANAGE' },
        { id: 'tax-classes', label: 'Takings by tax class', icon: BarChart2, permission: 'POS_MANAGE' },
        { id: 'account-invoices', label: 'Account sales to invoice', icon: FileCheck, permission: 'POS_MANAGE' },
        { id: 'gift-cards', label: 'Gift cards', icon: CreditCard, anyPermission: ['POS_CARD_ISSUE', 'POS_CARD_ADJUST', 'POS_MANAGE', 'POS_ADMIN'] },
        { id: 'loyalty', label: 'Loyalty', icon: Users, anyPermission: ['POS_LOYALTY_ADMIN', 'POS_SELL', 'POS_MANAGE', 'POS_ADMIN'] },
      ],
    },
    {
      label: 'Inventory',
      sections: [
        { id: 'stock', label: 'Stock', icon: Package },
        { id: 'orders', label: 'Purchase Orders', icon: Truck },
      ],
    },
  ],
}

export const PROJECTS_SECTIONS: ModuleSections = {
  moduleKey: 'projects',
  basePath: '/projects',
  title: 'Projects',
  icon: HardHat,
  defaultSection: 'dashboard',
  groups: [
    {
      label: 'Overview',
      sections: [
        { id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard },
        { id: 'projects', label: 'Projects', icon: FolderOpen },
        { id: 'my-work', label: 'My work', icon: ListChecks, permission: 'PM_READ' },
        { id: 'capacity', label: 'Capacity', icon: Users, permission: 'PM_READ' },
        { id: 'reports', label: 'Reports', icon: FileBarChart, permission: 'PM_READ' },
        { id: 'notifications', label: 'My notifications', icon: Bell, permission: 'PM_READ' },
      ],
    },
    {
      label: 'External access',
      sections: [
        { id: 'collaborators', label: 'Collaborators', icon: UserCheck, permission: 'PM_READ' },
        { id: 'client-access', label: 'Client logins', icon: KeyRound, permission: 'PM_WRITE' },
      ],
    },
    {
      label: 'Setup',
      sections: [
        { id: 'settings', label: 'Settings', icon: Settings, permission: 'PM_READ' },
      ],
    },
  ],
}

export const RECRUITMENT_AGENCY_SECTIONS: ModuleSections = {
  moduleKey: 'recruitmentagency',
  basePath: '/recruitment-agency',
  title: 'Recruitment Agency',
  icon: UserSearch,
  defaultSection: 'dashboard',
  groups: [
    {
      label: 'Overview',
      sections: [
        { id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard },
        { id: 'pipeline', label: 'Pipeline', icon: Columns3 },
      ],
    },
    {
      label: 'Work',
      sections: [
        { id: 'roles', label: 'Roles', icon: Briefcase },
        { id: 'candidates', label: 'Candidates', icon: Users },
        { id: 'clients', label: 'Clients', icon: Building2 },
        { id: 'temps', label: 'Temps', icon: Clock },
      ],
    },
    {
      label: 'Money and reports',
      sections: [
        { id: 'billing', label: 'Billing', icon: Receipt },
        { id: 'reports', label: 'Reports', icon: FileBarChart },
      ],
    },
    {
      label: 'Settings',
      sections: [
        { id: 'settings', label: 'Agency settings', icon: Settings },
      ],
    },
  ],
}

export const TASKS_SECTIONS: ModuleSections = {
  moduleKey: 'tasks',
  basePath: '/tasks',
  title: 'Tasks',
  icon: CheckSquare,
  defaultSection: 'boards',
  groups: [
    {
      label: 'Overview',
      sections: [
        { id: 'boards', label: 'Boards', icon: LayoutGrid },
        { id: 'my-tasks', label: 'My tasks', icon: ListChecks },
      ],
    },
  ],
}

export const BOOKKEEPING_SECTIONS: ModuleSections = {
  moduleKey: 'bookkeeping',
  basePath: '/bookkeeping',
  title: 'Bookkeeping',
  icon: BookIcon,
  defaultSection: 'queue',
  groups: [
    { label: 'Overview', sections: [{ id: 'queue', label: 'Work queue', icon: ListChecks, anyPermission: ['BOOKKEEPING_READ', 'BOOKKEEPING_MANAGE', 'BOOKKEEPING_ADMIN'] }, { id: 'compliance', label: 'Deadlines', icon: CalendarCheck, anyPermission: ['BOOKKEEPING_READ', 'BOOKKEEPING_MANAGE', 'BOOKKEEPING_ADMIN'] }] },
    { label: 'Clients', sections: [{ id: 'clients', label: 'Clients', icon: Users, anyPermission: ['BOOKKEEPING_READ', 'BOOKKEEPING_MANAGE', 'BOOKKEEPING_ADMIN'] }] },
    {
      label: 'Client books',
      sections: [
        { id: 'bank', label: 'Bank lines', icon: Landmark, anyPermission: ['BOOKKEEPING_READ', 'BOOKKEEPING_MANAGE', 'BOOKKEEPING_ADMIN'] },
        { id: 'rules', label: 'Bank rules', icon: GitBranch, anyPermission: ['BOOKKEEPING_READ', 'BOOKKEEPING_MANAGE', 'BOOKKEEPING_ADMIN'] },
        { id: 'queries', label: 'Client queries', icon: MessageSquare, anyPermission: ['BOOKKEEPING_READ', 'BOOKKEEPING_MANAGE', 'BOOKKEEPING_ADMIN'] },
        { id: 'handover', label: 'Handover', icon: Send, anyPermission: ['BOOKKEEPING_READ', 'BOOKKEEPING_MANAGE', 'BOOKKEEPING_ADMIN'] },
        { id: 'periods', label: 'Months', icon: Calendar, anyPermission: ['BOOKKEEPING_READ', 'BOOKKEEPING_MANAGE', 'BOOKKEEPING_ADMIN'] },
        { id: 'accounts', label: 'Chart of accounts', icon: BookIcon, anyPermission: ['BOOKKEEPING_READ', 'BOOKKEEPING_MANAGE', 'BOOKKEEPING_ADMIN'] },
        { id: 'journals', label: 'Journals', icon: FileText, anyPermission: ['BOOKKEEPING_READ', 'BOOKKEEPING_MANAGE', 'BOOKKEEPING_ADMIN'] },
        { id: 'opening', label: 'Opening balances', icon: FileText, anyPermission: ['BOOKKEEPING_MANAGE', 'BOOKKEEPING_ADMIN'] },
        { id: 'yearend', label: 'Year end', icon: Calendar, anyPermission: ['BOOKKEEPING_READ', 'BOOKKEEPING_MANAGE', 'BOOKKEEPING_ADMIN'] },
        { id: 'reports', label: 'Reports', icon: FileText, anyPermission: ['BOOKKEEPING_READ', 'BOOKKEEPING_MANAGE', 'BOOKKEEPING_ADMIN'] },
      ],
    },
    {
      label: 'Billing the client',
      sections: [
        { id: 'time', label: 'Time', icon: Clock, anyPermission: ['BOOKKEEPING_READ', 'BOOKKEEPING_MANAGE', 'BOOKKEEPING_ADMIN'] },
        { id: 'agreements', label: 'Agreements', icon: Handshake, anyPermission: ['BOOKKEEPING_READ', 'BOOKKEEPING_MANAGE', 'BOOKKEEPING_ADMIN'] },
        { id: 'invoices', label: 'Invoices', icon: Receipt, anyPermission: ['BOOKKEEPING_READ', 'BOOKKEEPING_MANAGE', 'BOOKKEEPING_ADMIN'] },
        { id: 'debtors', label: 'Aged debtors', icon: Receipt, anyPermission: ['BOOKKEEPING_READ', 'BOOKKEEPING_MANAGE', 'BOOKKEEPING_ADMIN'] },
        { id: 'profitability', label: 'Profitability', icon: Receipt, anyPermission: ['BOOKKEEPING_BILLING', 'BOOKKEEPING_ADMIN'] },
        { id: 'portal', label: 'Client portal', icon: Users, anyPermission: ['BOOKKEEPING_READ', 'BOOKKEEPING_MANAGE', 'BOOKKEEPING_ADMIN'] },
      ],
    },
    { label: 'Practice', sections: [{ id: 'profile', label: 'Practice details', icon: Settings, anyPermission: ['BOOKKEEPING_READ', 'BOOKKEEPING_MANAGE', 'BOOKKEEPING_ADMIN'] }] },
  ],
}

export const CRM_SECTIONS: ModuleSections = {
  moduleKey: 'crm',
  basePath: '/customers',
  title: 'Customers',
  icon: Users,
  defaultSection: 'dashboard',
  groups: [
    { label: 'Overview', sections: [
      { id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard },
      { id: 'tasks', label: 'Tasks', icon: CheckSquare },
    ] },
    { label: 'Customers', sections: [
      { id: 'leads', label: 'Leads', icon: UserPlus },
      { id: 'customers', label: 'Customers', icon: Users },
      { id: 'groups', label: 'Company groups', icon: Building2 },
      { id: 'segments', label: 'Segments', icon: Tags },
      { id: 'duplicates', label: 'Duplicates', icon: Copy },
    ] },
    { label: 'Sales', sections: [
      { id: 'pipeline', label: 'Pipeline', icon: Columns3 },
      { id: 'opportunities', label: 'Opportunities', icon: Handshake },
      { id: 'campaigns', label: 'Campaigns', icon: Megaphone },
    ] },
    { label: 'Insight', sections: [
      { id: 'funnel', label: 'Funnel report', icon: Filter },
      { id: 'forecast', label: 'Forecast', icon: TrendingUp },
      { id: 'team', label: 'Team', icon: UserCog },
      { id: 'reports', label: 'Scheduled reports', icon: FileBarChart },
    ] },
    { label: 'Automation', sections: [
      { id: 'rules', label: 'Scoring & routing', icon: Target },
      { id: 'automation', label: 'Automation', icon: Zap },
    ] },
    { label: 'Setup', sections: [
      { id: 'fields', label: 'Custom fields', icon: SlidersHorizontal },
      { id: 'integrations', label: 'Integrations', icon: Plug, permission: 'CRM_INTEGRATIONS' },
      { id: 'audit', label: 'Audit log', icon: History, permission: 'CRM_AUDIT_READ' },
    ] },
  ],
}

/**
 * Facilities Management (the FM provider module, /api/v1/facilitiesmanagement). Work orders, then the clients, sites and assets
 * they are done for, planned maintenance (on each asset), technicians, vendors, and secure sharing of a completed job's files.
 * Quotes, service agreements, the SLA calendar and invoicing sit alongside. Reports, the activity log and per-user client access follow; clients can sign in to their own portal.
 */
const FM_VIEW = ['FACILITIESMANAGEMENT_READ', 'FACILITIESMANAGEMENT_MANAGE', 'FACILITIESMANAGEMENT_ADMIN']
export const FM_SECTIONS: ModuleSections = {
  moduleKey: 'facilitiesmanagement',
  basePath: '/facilitiesmanagement',
  title: 'Facilities Management',
  icon: Wrench,
  defaultSection: 'dashboard',
  groups: [
    {
      label: 'Overview',
      sections: [
        { id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard, anyPermission: [...FM_VIEW, 'FACILITIESMANAGEMENT_TECHNICIAN', 'FACILITIESMANAGEMENT_WORKORDER_CREATE', 'FACILITIESMANAGEMENT_WORKORDER_ASSIGN'] },
      ],
    },
    {
      label: 'Work',
      sections: [
        { id: 'work-orders', label: 'Work orders', icon: ClipboardList,
          anyPermission: [...FM_VIEW, 'FACILITIESMANAGEMENT_TECHNICIAN', 'FACILITIESMANAGEMENT_WORKORDER_CREATE', 'FACILITIESMANAGEMENT_WORKORDER_ASSIGN'] },
        { id: 'quotes', label: 'Quotes', icon: FileText, anyPermission: FM_VIEW },
      ],
    },
    {
      label: 'Contracts and billing',
      sections: [
        { id: 'agreements', label: 'Service agreements', icon: FileText, anyPermission: [...FM_VIEW, 'FACILITIESMANAGEMENT_CONTRACT_MANAGE'] },
        { id: 'sla-calendar', label: 'Working hours', icon: Clock, anyPermission: FM_VIEW },
        { id: 'invoices', label: 'Invoices', icon: Receipt, anyPermission: [...FM_VIEW, 'FACILITIESMANAGEMENT_BILLING_MANAGE', 'FACILITIESMANAGEMENT_BILLING_APPROVE'] },
      ],
    },
    {
      label: 'Team',
      sections: [
        { id: 'technicians', label: 'Technicians', icon: Wrench, anyPermission: FM_VIEW },
        { id: 'vendors', label: 'Vendors', icon: Building2, anyPermission: FM_VIEW },
      ],
    },
    {
      label: 'Clients',
      sections: [
        { id: 'clients', label: 'Clients', icon: Users, anyPermission: FM_VIEW },
        { id: 'sites', label: 'Sites', icon: MapPin, anyPermission: FM_VIEW },
        { id: 'assets', label: 'Assets', icon: Package, anyPermission: FM_VIEW },
        { id: 'shared-documents', label: 'Shared documents', icon: FileText, anyPermission: FM_VIEW },
      ],
    },
    {
      label: 'Insight and admin',
      sections: [
        { id: 'reports', label: 'Reports', icon: FileBarChart, anyPermission: [...FM_VIEW, 'FACILITIESMANAGEMENT_TECHNICIAN', 'FACILITIESMANAGEMENT_BILLING_MANAGE', 'FACILITIESMANAGEMENT_BILLING_APPROVE', 'FACILITIESMANAGEMENT_SLA_MANAGE', 'FACILITIESMANAGEMENT_CONTRACT_MANAGE'] },
        { id: 'audit', label: 'Activity log', icon: ClipboardCheck, anyPermission: ['FACILITIESMANAGEMENT_ADMIN', 'FACILITIESMANAGEMENT_AUDIT_READ'] },
        { id: 'client-access', label: 'Client access', icon: UserCheck, permission: 'FACILITIESMANAGEMENT_ADMIN' },
        { id: 'settings', label: 'Company & billing', icon: Settings, anyPermission: ['FACILITIESMANAGEMENT_ADMIN', 'FACILITIESMANAGEMENT_MANAGE'] },
      ],
    },
  ],
}

/** Anyone who can see policies. The first three are the original permissions, which keep working. */
const INS_POLICY_ANY = ['INSURANCE_READ', 'INSURANCE_MANAGE', 'INSURANCE_ADMIN', 'INSURANCE_POLICY_READ', 'INSURANCE_POLICY_MANAGE', 'INSURANCE_AUDIT_READ']

export const INSURANCE_SECTIONS: ModuleSections = {
  moduleKey: 'insurance',
  basePath: '/insurance',
  title: 'Insurance',
  icon: ShieldCheck,
  defaultSection: 'overview',
  groups: [
    { label: 'Cover', sections: [
      { id: 'overview', label: 'Overview', icon: LayoutDashboard, anyPermission: INS_POLICY_ANY },
      { id: 'policies', label: 'Policies', icon: FileText, anyPermission: INS_POLICY_ANY },
      { id: 'gaps', label: 'Cover gaps', icon: ShieldAlert, anyPermission: INS_POLICY_ANY },
      { id: 'approvals', label: 'Approvals', icon: ClipboardCheck, anyPermission: INS_POLICY_ANY },
      { id: 'certificates', label: 'Contractor certificates', icon: FileCheck, anyPermission: INS_POLICY_ANY },
    ] },
    { label: 'Claims', sections: [
      { id: 'claims', label: 'Claims', icon: ClipboardList, anyPermission: ['INSURANCE_CLAIM_READ', 'INSURANCE_CLAIM_MANAGE', 'INSURANCE_CLAIM_SETTLE_APPROVE', 'INSURANCE_AUDIT_READ', 'INSURANCE_MANAGE', 'INSURANCE_ADMIN'] },
    ] },
    { label: 'Money', sections: [
      { id: 'premiums', label: 'Premium calendar', icon: CalendarDays, anyPermission: ['INSURANCE_PREMIUM_READ', 'INSURANCE_PREMIUM_MANAGE', 'INSURANCE_AUDIT_READ', 'INSURANCE_MANAGE', 'INSURANCE_ADMIN'] },
      { id: 'reviews', label: 'Sum insured review', icon: Scale, anyPermission: INS_POLICY_ANY },
    ] },
    { label: 'Setup', sections: [
      { id: 'settings', label: 'Settings and access', icon: Settings, permission: 'INSURANCE_ADMIN' },
    ] },
  ],
}

export const INSURANCE_BROKERAGE_SECTIONS: ModuleSections = {
  moduleKey: 'insurancebrokerage',
  basePath: '/insurance-brokerage',
  title: 'Insurance Brokerage',
  icon: Handshake,
  defaultSection: 'policies',
  groups: [
    { label: 'Business', sections: [
      { id: 'leads', label: 'Leads', icon: Target, anyPermission: ['INSURANCEBROKERAGE_READ', 'INSURANCEBROKERAGE_MANAGE', 'INSURANCEBROKERAGE_ADMIN'] },
      { id: 'clients', label: 'Clients', icon: Users, anyPermission: ['INSURANCEBROKERAGE_READ', 'INSURANCEBROKERAGE_MANAGE', 'INSURANCEBROKERAGE_ADMIN'] },
      { id: 'policies', label: 'Policies', icon: FileText, anyPermission: ['INSURANCEBROKERAGE_READ', 'INSURANCEBROKERAGE_MANAGE', 'INSURANCEBROKERAGE_ADMIN'] },
      { id: 'insurers', label: 'Insurers', icon: Landmark, anyPermission: ['INSURANCEBROKERAGE_READ', 'INSURANCEBROKERAGE_MANAGE', 'INSURANCEBROKERAGE_ADMIN'] },
      { id: 'renewals', label: 'Renewals', icon: RefreshCw, anyPermission: ['INSURANCEBROKERAGE_READ', 'INSURANCEBROKERAGE_MANAGE', 'INSURANCEBROKERAGE_ADMIN'] },
      { id: 'endorsements', label: 'Endorsements', icon: FileText, anyPermission: ['INSURANCEBROKERAGE_READ', 'INSURANCEBROKERAGE_MANAGE', 'INSURANCEBROKERAGE_ADMIN'] },
      { id: 'claims', label: 'Claims', icon: ShieldCheck, anyPermission: ['INSURANCEBROKERAGE_READ', 'INSURANCEBROKERAGE_MANAGE', 'INSURANCEBROKERAGE_ADMIN'] },
      { id: 'complaints', label: 'Complaints', icon: MessageSquare, anyPermission: ['INSURANCEBROKERAGE_READ', 'INSURANCEBROKERAGE_MANAGE', 'INSURANCEBROKERAGE_ADMIN'] },
      { id: 'representatives', label: 'Representatives', icon: Users, anyPermission: ['INSURANCEBROKERAGE_READ', 'INSURANCEBROKERAGE_MANAGE', 'INSURANCEBROKERAGE_ADMIN'] },
      { id: 'quotes', label: 'Quotes', icon: Scale, anyPermission: ['INSURANCEBROKERAGE_READ', 'INSURANCEBROKERAGE_MANAGE', 'INSURANCEBROKERAGE_ADMIN'] },
      { id: 'client360', label: 'Find a client', icon: Search, anyPermission: ['INSURANCEBROKERAGE_READ', 'INSURANCEBROKERAGE_MANAGE', 'INSURANCEBROKERAGE_ADMIN'] },
    ] },
    { label: 'Money', sections: [
      { id: 'commission', label: 'Commission', icon: Receipt, anyPermission: ['INSURANCEBROKERAGE_READ', 'INSURANCEBROKERAGE_MANAGE', 'INSURANCEBROKERAGE_ADMIN'] },
      { id: 'fees', label: 'Client fees', icon: Receipt, anyPermission: ['INSURANCEBROKERAGE_READ', 'INSURANCEBROKERAGE_MANAGE', 'INSURANCEBROKERAGE_ADMIN'] },
      { id: 'income', label: 'Income', icon: Coins, anyPermission: ['INSURANCEBROKERAGE_ADMIN', 'INSURANCEBROKERAGE_VIEW_ALL'] },
      { id: 'adviserstatement', label: 'Adviser statement', icon: Receipt, anyPermission: ['INSURANCEBROKERAGE_READ', 'INSURANCEBROKERAGE_MANAGE', 'INSURANCEBROKERAGE_ADMIN', 'INSURANCEBROKERAGE_VIEW_ALL'] },
    ] },
  ],
}

export const LEGAL_PRACTICE_SECTIONS: ModuleSections = {
  moduleKey: 'legalpractice',
  // /legal-practice/portal/* is the client portal, routed separately.
  basePath: '/legal-practice',
  title: 'Legal Practice',
  icon: Scale,
  defaultSection: 'dashboard',
  groups: [
    { label: 'Overview', sections: [
      { id: 'dashboard', label: 'Dashboard', icon: LayoutGrid, anyPermission: ['LEGALPRACTICE_READ', 'LEGALPRACTICE_MANAGE', 'LEGALPRACTICE_ADMIN'] },
      { id: 'calendar', label: 'Calendar', icon: CalendarClock, anyPermission: ['LEGALPRACTICE_READ', 'LEGALPRACTICE_MANAGE', 'LEGALPRACTICE_ADMIN'] },
    ] },
    { label: 'Work', sections: [
      { id: 'matters', label: 'Matters', icon: Gavel, anyPermission: ['LEGALPRACTICE_READ', 'LEGALPRACTICE_MANAGE', 'LEGALPRACTICE_ADMIN'] },
      { id: 'tasks', label: 'Tasks', icon: ListChecks, anyPermission: ['LEGALPRACTICE_READ', 'LEGALPRACTICE_MANAGE', 'LEGALPRACTICE_TASK_WRITE', 'LEGALPRACTICE_WORKFLOW_MANAGE', 'LEGALPRACTICE_ADMIN'] },
      { id: 'litigation', label: 'Litigation', icon: Gavel, anyPermission: ['LEGALPRACTICE_READ', 'LEGALPRACTICE_MANAGE', 'LEGALPRACTICE_LITIGATION_MANAGE', 'LEGALPRACTICE_LITIGATION_CONCLUDE', 'LEGALPRACTICE_ADMIN'] },
      { id: 'documents', label: 'Documents', icon: FileText, anyPermission: ['LEGALPRACTICE_READ', 'LEGALPRACTICE_MANAGE', 'LEGALPRACTICE_DOCUMENT_WRITE', 'LEGALPRACTICE_DOCUMENT_HOLD', 'LEGALPRACTICE_DOCUMENT_OVERRIDE', 'LEGALPRACTICE_ADMIN'] },
      { id: 'clients', label: 'Clients', icon: Users, anyPermission: ['LEGALPRACTICE_READ', 'LEGALPRACTICE_MANAGE', 'LEGALPRACTICE_ADMIN'] },
      { id: 'kyc', label: 'Client due diligence', icon: UserCheck, anyPermission: ['LEGALPRACTICE_KYC_PREPARE', 'LEGALPRACTICE_KYC_APPROVE', 'LEGALPRACTICE_KYC_APPROVE_SENIOR', 'LEGALPRACTICE_KYC_SETTINGS', 'LEGALPRACTICE_ADMIN'] },
    ] },
    { label: 'Billing', sections: [
      { id: 'invoices', label: 'Invoices', icon: Receipt, anyPermission: ['LEGALPRACTICE_READ', 'LEGALPRACTICE_MANAGE', 'LEGALPRACTICE_ADMIN'] },
      { id: 'retainers', label: 'Retainers', icon: Repeat, anyPermission: ['LEGALPRACTICE_READ', 'LEGALPRACTICE_MANAGE', 'LEGALPRACTICE_ADMIN'] },
      { id: 'approvals', label: 'Trust approvals', icon: ShieldCheck, anyPermission: ['LEGALPRACTICE_TRUST_PAYMENT_REQUEST', 'LEGALPRACTICE_TRUST_PAYMENT_APPROVE', 'LEGALPRACTICE_ADMIN'] },
      { id: 'conflicts', label: 'Conflict checks', icon: ShieldCheck, anyPermission: ['LEGALPRACTICE_CONFLICT_RUN', 'LEGALPRACTICE_CONFLICT_REVIEW', 'LEGALPRACTICE_MANAGE', 'LEGALPRACTICE_ADMIN'] },
      { id: 'deadlines', label: 'Deadlines', icon: CalendarClock, anyPermission: ['LEGALPRACTICE_READ', 'LEGALPRACTICE_DEADLINE_COMPUTE', 'LEGALPRACTICE_DEADLINE_RULES', 'LEGALPRACTICE_MANAGE', 'LEGALPRACTICE_ADMIN'] },
      { id: 'reconciliation', label: 'Trust reconciliation', icon: Scale, anyPermission: ['LEGALPRACTICE_TRUST_RECONCILE', 'LEGALPRACTICE_TRUST_RECONCILE_APPROVE', 'LEGALPRACTICE_ADMIN'] },
      { id: 'walls', label: 'Ethical walls', icon: ShieldOff, anyPermission: ['LEGALPRACTICE_WALL_MANAGE', 'LEGALPRACTICE_WALL_AUDIT', 'LEGALPRACTICE_ADMIN'] },

    ] },
    { label: 'Firm', sections: [
      { id: 'reports', label: 'Reports', icon: BarChart3, anyPermission: ['LEGALPRACTICE_REPORT_VIEW', 'LEGALPRACTICE_ADMIN'] },
      { id: 'attorneys', label: 'Attorneys', icon: UserCheck, anyPermission: ['LEGALPRACTICE_READ', 'LEGALPRACTICE_MANAGE', 'LEGALPRACTICE_ADMIN'] },
      { id: 'profile', label: 'Firm details', icon: Settings, anyPermission: ['LEGALPRACTICE_READ', 'LEGALPRACTICE_MANAGE', 'LEGALPRACTICE_ADMIN'] },
      { id: 'access', label: 'Access', icon: ShieldCheck, anyPermission: ['LEGALPRACTICE_ADMIN'] },
    ] },
  ],
}

const REGISTRY: ModuleSections[] = [
  BOOKKEEPING_SECTIONS,
  SECURITY_SECTIONS, AGRICULTURE_SECTIONS, FUEL_SECTIONS, FACILITIES_SECTIONS, FLEET_SECTIONS, ACCOUNTING_SECTIONS, ACCOUNTANT_SECTIONS,
  HR_SECTIONS, BOOKINGS_SECTIONS, TRAINING_PROVIDER_SECTIONS, LEGAL_COMPLIANCE_SECTIONS, EARTHMOVING_SECTIONS,
  SUPPLY_CHAIN_SECTIONS, COMPLIANCE_TENDER_SECTIONS,
  EVENTS_SECTIONS, CONTRACTING_SECTIONS, AP_SECTIONS, PROPERTY_SECTIONS, CLINIC_SECTIONS,
  DEBT_COLLECTION_SECTIONS, MARKETING_SECTIONS, TRAINING_SECTIONS, WAREHOUSING_SECTIONS, COLLECTIONS_AGENCY_SECTIONS,
  INTERNAL_AUDIT_SECTIONS, EXTERNAL_AUDIT_SECTIONS, AUDITOR_PRACTICE_SECTIONS,
  RECRUITER_SECTIONS, CREATIVE_SECTIONS, CATALOGUE_SECTIONS, COMPLIANCE_SERVICES_SECTIONS, DESK_SECTIONS,
  EXPENSES_SECTIONS, POS_SECTIONS, PROJECTS_SECTIONS, TASKS_SECTIONS, CRM_SECTIONS, FM_SECTIONS, RECRUITMENT_AGENCY_SECTIONS,
  INSURANCE_SECTIONS, INSURANCE_BROKERAGE_SECTIONS, LEGAL_PRACTICE_SECTIONS,
]

/** Groups with sections the user may not see removed (and empty groups dropped). */
/**
 * `activeDivisions`: null/undefined means "not known" (not loaded yet, or a module without divisions), so nothing is
 * hidden for division reasons. An array hides division-tagged sections none of whose divisions are in it.
 */
export function visibleGroups(config: ModuleSections, permissions: readonly string[], activeDivisions?: readonly string[] | null, offFeatures?: readonly string[]): ModuleSectionGroup[] {
  return config.groups
    .map(g => ({ ...g, sections: g.sections.filter(s => (!s.permission || permissions.includes(s.permission)) && (!s.anyPermission || s.anyPermission.some(p => permissions.includes(p)))
      && (!s.divisions || !activeDivisions || s.divisions.some(d => activeDivisions.includes(d)))
      && !(s.feature && offFeatures && offFeatures.includes(s.feature))) }))
    .filter(g => g.sections.length > 0)
}

/** Section config for the module whose base path contains `pathname`. */
export function sectionsForPath(pathname: string): ModuleSections | undefined {
  return REGISTRY.find(m => pathname === m.basePath || pathname.startsWith(m.basePath + '/'))
}

/**
 * Section by id. When `permissions` is given, sections the user may not see
 * are treated as not found, so pages redirect away from them.
 */
export function findSection(config: ModuleSections, id: string | undefined, permissions?: readonly string[], activeDivisions?: readonly string[] | null, offFeatures?: readonly string[]):
  { section: ModuleSection; group: ModuleSectionGroup } | undefined {
  if (!id) return undefined
  const groups = permissions ? visibleGroups(config, permissions, activeDivisions, offFeatures) : config.groups
  for (const group of groups) {
    const section = group.sections.find(s => s.id === id)
    if (section) return { section, group }
  }
  return undefined
}

/**
 * Old in-page tab ids that were renamed when sections became routes, so old
 * bookmarks and hard-coded navigate() calls still land in the right place.
 */
export const SECURITY_SECTION_ALIASES: Record<string, string> = {
  'cp-overview': 'close-protection',
  'admin-overview': 'dashboard',
}
