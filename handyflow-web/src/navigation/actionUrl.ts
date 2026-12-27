// src/navigation/actionUrl.ts
//
// Where a notification's actionUrl may send the user.
//
// FIX: "clicking a notification redirects to dashboard" — confirmed root
// cause via App.tsx: <Route path="*" element={<Navigate to="/dashboard" />} />
// is a catch-all, and several modules (Clinic, Projects' list view, etc.)
// are single-page shells with internal tab state, not real sub-routes —
// there's no /clinic/claims or /clinic/appointments route at all, only
// /clinic itself. Any notification whose actionUrl pointed one level
// deeper than a module's real route was silently hitting that catch-all
// and bouncing to dashboard, on every single click, regardless of which
// notification — matching exactly what was reported.
//
// This list is the exact set of top-level module routes from App.tsx's
// <ModuleLayout> route group (plus /dashboard) — not guessed, copied
// directly from that file. Deliberately checking only the FIRST path
// segment rather than trying to replicate React Router's full matching
// (including dynamic segments like /quotes/:id, /projects/:id): if the
// actionUrl's base segment is a real route, land on that module's page —
// even if the deeper path wasn't real, landing on the right module is a
// far better outcome than bouncing to dashboard. If the base segment
// itself isn't recognized, that's a genuine dead link, and dashboard is
// the correct fallback for that case.
//
// Update: the allow-list used to be a hand-kept copy of the routes, which drifted (the booking, payroll
// and recruitment agencies, Compliance Services and Control Exceptions were missing, so their
// notifications bounced to the dashboard). It is now derived from the navigation registry. The base is
// read from the PATH only: "/tasks?board=1&task=2" has the base "tasks", not "tasks?board=1&task=2".
import { MODULE_ROUTES, WORKSPACE_NAV } from './modules'

const baseOf = (route: string) => route.split('/').filter(Boolean)[0]

const KNOWN_ROUTES = new Set<string>([
  'dashboard', 'invite', 'profile',   // real routes that are not modules
  ...Object.values(MODULE_ROUTES).flatMap(m => [m.route, ...(m.aliases ?? [])]).map(baseOf),
  ...WORKSPACE_NAV.map(w => baseOf(w.route)),
])

// Routes whose deeper path or query string is real and must survive:
//   quotes, projects : /quotes/:id, /projects/<id> (the Projects page redirects an id to its detail)
//   tasks            : /tasks?board=&task= opens that task
//   reports          : /reports?report= shows which one is ready
const PRESERVES_DEEP_PATH = new Set(['quotes', 'projects', 'tasks', 'reports'])

// Agriculture opens a farm, and from it an animal, group or tab, from the query: /agriculture/farms?farm=<id>[&animal=|&group=|&tab=],
// and the crop cycles of a farm: /agriculture/crop-cycles?farm=<id>. Only those two pages and those four names survive.
const AGRICULTURE_LINK = /^\/agriculture\/(farms|crop-cycles)\?(?:(?:farm|animal|group|tab)=[A-Za-z0-9-]+&?)+$/

// Security has real detail pages: /security/guards/:id, /security/complaints/:id, /security/incidents/:id and
// /security/sites/:id. Anything deeper or unknown on that module still lands on /security.
const SECURITY_DETAIL = /^\/security\/(guards|complaints|incidents|sites)\/[^/]+\/?$/

// CRM has one route, /customers/:section, and opens a customer's record from ?open=<id>: /customers/customers?open=<uuid>.
const CRM_LINK = /^\/customers(?:\/[a-z]+)?(?:\?open=[A-Za-z0-9-]+)?$/

/** Returns a safe URL to navigate to, or null if actionUrl doesn't target any known route at all. */
export function resolveSafeActionUrl(actionUrl: string): string | null {
  const path = actionUrl.split(/[?#]/)[0]
  const segments = path.split('/').filter(Boolean)
  if (segments.length === 0) return null
  const base = segments[0]
  if (!KNOWN_ROUTES.has(base)) return null
  if (PRESERVES_DEEP_PATH.has(base)) return actionUrl
  if (base === 'customers' && CRM_LINK.test(actionUrl)) return actionUrl
  if (base === 'agriculture' && AGRICULTURE_LINK.test(actionUrl)) return actionUrl
  if (base === 'security' && SECURITY_DETAIL.test(path)) return actionUrl
  return '/' + base
}
