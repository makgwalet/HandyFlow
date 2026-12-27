// src/pages/support-view/SupportViewPage.tsx — the door for HandyFlow staff: swaps the one-time code of the admin console for a view of one company, and says when it is over.
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { apiClient } from '../../api/client'
import { MODULE_ROUTES } from '../../navigation/modules'
import { errorMessage } from '../../store/toast.store'
import { beginSupportView, useSupportView, type SupportView } from '../../store/supportView'
import { codeIn, hiddenWords } from './supportView.logic'
import '../privacy/privacy.css'

// The code works once, and React may start a page twice.
let asked: { code: string; answer: Promise<SupportView> } | null = null
const exchange = (code: string) => (asked?.code === code ? asked : (asked = { code, answer: apiClient.post('/api/v1/auth/support-view', { code }).then(r => r.data as SupportView) })).answer

const name = (key: string) => key === 'core' ? 'Company, people and settings' : key.replace(/[-_]/g, ' ').replace(/^./, c => c.toUpperCase())

export function SupportViewPage() {
  const { view, over } = useSupportView()
  const [code] = useState(() => codeIn(window.location.hash))
  const [problem, setProblem] = useState<string | null>(null)
  useEffect(() => {
    if (!code) return
    window.history.replaceState(null, '', window.location.pathname)   // not in the history of the browser
    let here = true
    exchange(code).then(v => { if (here) beginSupportView(v) }, e => { if (here) setProblem(e?.response?.data?.message ?? errorMessage(e, 'The session could not be opened.')) })
    return () => { here = false }
  }, [code])

  if (view) return (
    <main className="hf-support-door">
      <h1>{view.company}</h1>
      <p>You can look at these parts until {new Date(view.until).toLocaleTimeString('en-ZA', { hour: '2-digit', minute: '2-digit' })}. You cannot change anything or open files. The customer sees each page you open.</p>
      {view.hidden.length > 0 && <p>Hidden, because the customer has not allowed it: {hiddenWords(view.hidden)}.</p>}
      <ul>{view.modules.map(m => { const to = m === 'core' ? '/settings' : MODULE_ROUTES[m]?.route; return <li key={m}>{to ? <Link className="hf-btn secondary" to={to}>{name(m)}</Link> : name(m)}</li> })}</ul>
    </main>
  )
  return (
    <main className="hf-support-door">
      <h1>{over || !code || problem ? 'This support session is closed' : 'Opening the session'}</h1>
      <p role={problem ? 'alert' : 'status'}>{problem ?? over ?? (code ? 'One moment…' : 'A session closes when the page is loaded again.')}</p>
      {(over || !code || problem) && <p>Open it again from the admin console. You can close this tab.</p>}
    </main>
  )
}
