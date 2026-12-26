// src/pages/dashboard/DashboardPage.tsx — home: what still has to be set up, four figures with the records behind them, and the applications.
import { createElement } from 'react'
import { Link } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { Clock, FileText, TrendingUp, Users } from 'lucide-react'
import { apiClient } from '../../api/client'
import { subscriptionKey } from '../../api/queryKeys'
import { SetupChecklist } from '../../components/account/SetupChecklist'
import { EmptyState } from '../../components/ui/EmptyState'
import StatTile from '../../components/ui/StatTile'
import { useSubscribedModules } from '../../navigation/modules'
import { useAuthStore } from '../../store/auth.store'
import type { Subscription } from '../../types/billing.types'
import './dashboard.css'

const DAY_NAMES = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday']

// By the time of day, and another one each day, but the same all day: the choice comes from the day of the year and not from chance.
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

interface PageOf<T> { content: T[]; totalElements?: number }
/** The newest hundred. Without the right, or when it fails, the figure says "no data" and not zero. */
const useNewest = <T,>(key: string, path: string) => useQuery<PageOf<T> | null>({ queryKey: [key], retry: false, queryFn: async () => { const d = (await apiClient.get(`${path}?size=100`)).data; return Array.isArray(d?.content) ? d : null } })

const day = (iso: string, long = false) => new Date(iso).toLocaleDateString('en-ZA', { day: 'numeric', month: long ? 'long' : 'short', ...(long && { year: 'numeric' }) })
const rand = (n: number) => `R ${Math.round(n).toLocaleString('en-ZA')}`

export function DashboardPage() {
  const user = useAuthStore(s => s.user)
  const { modules: apps } = useSubscribedModules()
  const { data: subscription } = useQuery<Subscription>({ queryKey: subscriptionKey, queryFn: async () => (await apiClient.get('/api/v1/billing/subscription')).data })
  const billing = useQuery<{ next: { from: string; total: { incVat: string } } | null }>({ queryKey: ['billing-overview'], queryFn: async () => (await apiClient.get('/api/v1/billing/overview')).data })
  const customers = useNewest<{ id: string; createdAt: string }>('dashboard-customers', '/api/v1/crm/customers')
  const quotes = useNewest<{ id: string; status: string; total: number }>('dashboard-quotes', '/api/v1/invoicing/quotes')
  const invoices = useNewest<{ id: string; status: string; total: number; createdAt: string }>('dashboard-invoices', '/api/v1/invoicing/invoices')

  const now = new Date(), month = new Date(now.getFullYear(), now.getMonth(), 1)
  const thisMonth = customers.data?.content.filter(c => new Date(c.createdAt) >= month).length ?? 0
  const open = quotes.data?.content.filter(q => q.status === 'DRAFT' || q.status === 'SENT')
  const paid = invoices.data?.content.filter(i => i.status === 'PAID' && new Date(i.createdAt) >= month).reduce((sum, i) => sum + (i.total || 0), 0)
  const trial = subscription?.status === 'PILOT', next = billing.data?.next

  return (
    <div className="hf-home">
      <header>
        <div>
          <h1>{getGreeting(user?.firstName)}</h1>
          <p>{now.toLocaleDateString('en-ZA', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' })}{subscription?.planDisplayName && ` · ${subscription.planDisplayName} plan`}</p>
        </div>
        {trial && (
          <div className="trial">
            <Clock size={18} aria-hidden="true" />
            <p><strong>You are on a free trial</strong>Ends {subscription.pilotEndsAt ? day(subscription.pilotEndsAt, true) : 'when your trial is over'}</p>
            <Link to="/billing/plan" className="hf-btn primary">See plans</Link>
          </div>
        )}
      </header>

      <SetupChecklist />

      <section aria-label="Key figures" className="tiles">
        <StatTile label="Customers" value={customers.data && (customers.data.totalElements ?? customers.data.content.length)} hint={customers.data ? (thisMonth > 0 ? `${thisMonth} new this month` : 'None new this month') : undefined} icon={<Users size={19} />} to="/customers" loading={customers.isLoading} />
        <StatTile label="Open quotes" value={open?.length} hint={open && open.length > 0 ? `${rand(open.reduce((s, q) => s + (q.total || 0), 0))} quoted` : undefined} icon={<FileText size={19} />} to="/quotes" loading={quotes.isLoading} />
        <StatTile label="Invoiced and paid this month" value={paid === undefined ? undefined : rand(paid)} icon={<TrendingUp size={19} />} to="/invoices" loading={invoices.isLoading} />
        {trial
          ? <StatTile label="Trial ends" value={subscription.pilotEndsAt ? day(subscription.pilotEndsAt) : undefined} hint="Nothing is charged before then" icon={<Clock size={19} />} to="/billing" />
          : <StatTile label="Next invoice" value={next ? day(next.from) : undefined} hint={next ? `R ${Number(next.total.incVat).toLocaleString('en-ZA', { minimumFractionDigits: 2 })} incl. VAT` : billing.isSuccess ? 'Nothing planned' : undefined} icon={<Clock size={19} />} to="/billing" loading={billing.isLoading} />}
      </section>

      <section aria-labelledby="home-apps">
        <div className="head"><h2 id="home-apps">Your applications</h2><Link to="/billing/marketplace" className="hf-btn secondary">Add an application</Link></div>
        {apps.length === 0
          ? <EmptyState title="No applications yet" text="Choose what your business needs. Most can be tried for free." action={<Link to="/billing/marketplace" className="hf-btn primary">See the marketplace</Link>} />
          : <ul className="apps">{apps.map(app => (
            <li key={app.key}><Link to={app.route}>
              <span className="picture" aria-hidden="true" style={{ background: app.tone?.bg, color: app.tone?.color }}>{createElement(app.icon, { size: 24 })}</span>
              <strong>{app.label}</strong>{app.summary && <span className="what">{app.summary}</span>}
            </Link></li>
          ))}</ul>}
      </section>
    </div>
  )
}
