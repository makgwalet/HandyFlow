// src/components/shell/SupportBanner.tsx — over every page while HandyFlow staff look at a customer's company: whose it is, how long still, and the way out.
import { useEffect, useState } from 'react'
import { Eye } from 'lucide-react'
import { apiClient } from '../../api/client'
import { endSupportView, type SupportView } from '../../store/supportView'
import { hiddenWords, left } from '../../pages/support-view/supportView.logic'

export function SupportBanner({ view }: { view: SupportView }) {
  const [now, setNow] = useState(() => Date.now())
  useEffect(() => { const t = setInterval(() => setNow(Date.now()), 1000); return () => clearInterval(t) }, [])
  const rest = left(view.until, now)
  useEffect(() => { if (rest === null) endSupportView('The time of this session is over.') }, [rest])
  const end = () => {
    // The page closes also without a connection; the server then ends it when the time is over.
    void apiClient.post('/api/v1/auth/support-view/end', { token: view.token }).catch(() => { /* see above */ })
    endSupportView('You closed the session.')
  }
  return (
    <div className="hf-support-banner support" role="region" aria-label="Support session">
      <Eye size={16} aria-hidden="true" />
      <span><strong>You are in the company of {view.company}</strong> as HandyFlow support ({view.staff}). You can look and not change anything. The customer sees each page you open.{view.hidden.length > 0 && ` Hidden: ${hiddenWords(view.hidden)}.`}</span>
      <span className="clock" aria-hidden="true">{rest ?? '0:00'}</span>
      <button type="button" className="hf-btn secondary" onClick={end}>End session</button>
    </div>
  )
}
