// src/pages/dashboard/DashboardPage.tsx — home: what still has to be set up, the applications and workspace pages (there is no menu beside this page), at most six figures with the records behind them, and my tasks.
// Which figures, and in which order, comes from the server: my own choice, else the page of my role, else the usual ones for what I may see.
import { createElement, useState } from 'react'
import { Link } from 'react-router-dom'
import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { Clock } from 'lucide-react'
import { apiClient } from '../../api/client'
import { subscriptionKey } from '../../api/queryKeys'
import { SetupChecklist } from '../../components/account/SetupChecklist'
import { EmptyState } from '../../components/ui/EmptyState'
import { ErrorState } from '../../components/ui/ErrorState'
import { Skeleton } from '../../components/ui/Skeleton'
import { usePermission } from '../../hooks/usePermission'
import { useSubscribedModules, workspaceFor } from '../../navigation/modules'
import { useAuthStore } from '../../store/auth.store'
import type { Subscription } from '../../types/billing.types'
import { ArrangeHome } from '../measures/ArrangeHome'
import { FigureTile } from '../measures/FigureTile'
import { Pickers } from '../measures/Pickers'
import { HOME, measuresApi } from '../measures/measures.api'
import '../measures/measures.css'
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

const day = (iso: string, long = false) => new Date(iso).toLocaleDateString('en-ZA', { day: 'numeric', month: long ? 'long' : 'short', ...(long && { year: 'numeric' }) })

export function DashboardPage() {
  const user = useAuthStore(s => s.user)
  const { modules: apps } = useSubscribedModules()
  const { data: subscription } = useQuery<Subscription>({ queryKey: subscriptionKey, queryFn: async () => (await apiClient.get('/api/v1/billing/subscription')).data })
  const billing = useQuery<{ next: { from: string; total: { incVat: string } } | null }>({ queryKey: ['billing-overview'], queryFn: async () => (await apiClient.get('/api/v1/billing/overview')).data })
  const now = new Date()
  const trial = subscription?.status === 'PILOT', next = billing.data?.next

  return (
    <div className="hf-home">
      <header>
        <div>
          <h1>{getGreeting(user?.firstName)}</h1>
          <p>{now.toLocaleDateString('en-ZA', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' })}{subscription?.planDisplayName && ` · ${subscription.planDisplayName} plan`}</p>
        </div>
        {!trial && next && <p className="next">Next HandyFlow invoice: <Link to="/billing">{day(next.from)}, R {Number(next.total.incVat).toLocaleString('en-ZA', { minimumFractionDigits: 2 })} incl. VAT</Link></p>}
        {trial && (
          <div className="trial">
            <Clock size={18} aria-hidden="true" />
            <p><strong>You are on a free trial</strong>Ends {subscription.pilotEndsAt ? day(subscription.pilotEndsAt, true) : 'when your trial is over'}</p>
            <Link to="/billing/plan" className="hf-btn primary">See plans</Link>
          </div>
        )}
      </header>

      <SetupChecklist />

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

      <nav aria-label="Workspace" className="workspace">
        {workspaceFor(user?.permissions).map(w => <Link key={w.route} to={w.route}>{createElement(w.icon, { size: 17, 'aria-hidden': true })}{w.label}</Link>)}
      </nav>

      <KeyFigures />
      <MyTasks />
    </div>
  )
}

/** At most six. Each opens the records that were counted. */
function KeyFigures() {
  const [period, setPeriod] = useState('THIS_MONTH'), [unit, setUnit] = useState(''), [arranging, setArranging] = useState(false)
  const q = useQuery({ queryKey: [HOME, period, unit], queryFn: () => measuresApi.home({ period, unit: unit || undefined }), placeholderData: keepPreviousData })
  const home = q.data
  if (!home) return q.isError && !q.isFetching ? <section aria-label="Key figures"><ErrorState title="We could not load your figures" error={q.error} onRetry={() => void q.refetch()} /></section> : <section aria-label="Key figures"><Skeleton shape="tiles" label="Loading your figures" /></section>
  // Somebody whose roles give no figures at all sees their applications, and no empty box.
  if (home.available.length === 0) return null
  return (
    <section aria-labelledby="home-figures">
      <div className="head">
        <div><h2 id="home-figures">Key figures</h2>{home.from === 'ROLE' && <p className="from">As set for {home.roles.join(' and ')}</p>}</div>
        <div className="tools"><Pickers periods={home.periods} period={period} onPeriod={setPeriod} units={home.units} unit={unit} onUnit={setUnit} /><button type="button" className="hf-btn secondary" onClick={() => setArranging(true)}>Arrange</button></div>
      </div>
      {home.tiles.length === 0 ? <p className="from">There are no figures on this page. Choose Arrange to add some.</p> : (
        <div className="tiles" aria-busy={q.isPlaceholderData}>{home.tiles.map(f => { const about = home.available.find(d => d.key === f.key); return about && <FigureTile key={f.key} about={about} figure={f} pick={{ period, unit: unit || undefined }} /> })}</div>
      )}
      {arranging && <ArrangeHome home={home} onClose={() => setArranging(false)} />}
    </section>
  )
}

interface MyTask { id: string; boardId: string; title: string; status: string; dueDate: string | null; overdue: boolean }

/** What was given to me and is not done, the oldest due date first. */
function MyTasks() {
  const may = usePermission('TASKS_READ')
  const { data } = useQuery<MyTask[]>({ queryKey: ['my-tasks-home'], enabled: may, retry: false, queryFn: async () => (await apiClient.get('/api/v1/tasks/my')).data })
  const open = Array.isArray(data) ? data.filter(t => t.status !== 'DONE').sort((a, b) => (a.dueDate ?? '9').localeCompare(b.dueDate ?? '9')) : []
  if (open.length === 0) return null
  return (
    <section aria-labelledby="home-tasks">
      <div className="head"><h2 id="home-tasks">My tasks</h2><Link to="/tasks" className="hf-btn secondary">{open.length > 5 ? `All ${open.length} tasks` : 'Open Tasks'}</Link></div>
      <ul className="mine">{open.slice(0, 5).map(t => <li key={t.id}><Link to={`/tasks?board=${t.boardId}&task=${t.id}`}>{t.title}</Link>{t.dueDate && <span className={t.overdue ? 'late' : undefined}>{t.overdue ? 'Late, was due ' : 'Due '}{day(t.dueDate)}</span>}</li>)}</ul>
    </section>
  )
}
