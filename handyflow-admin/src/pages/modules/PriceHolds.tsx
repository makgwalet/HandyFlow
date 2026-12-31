// src/pages/modules/PriceHolds.tsx — companies that keep an old module price, and ending that with a written notice.
import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { adminApi } from '../../api/client'
import { Btn, Facts, Row, Text, Wrong } from '../../components/kit'
import { box, card, muted, unwrap, useDo } from '../../components/kit.shared'
import { authStore } from '../../store/auth'

interface Company { tenantId: string; name: string; email: string | null; price: number; until: string | null; announced: number | null; noticeSentAt: string | null }
interface Held { moduleKey: string; name: string; newPrice: number; companies: Company[] }
interface Notice { subject: string; text: string; companies: number; firstDate: string; noticeDays: number }
interface Outcome { told: number; notTold: string[] }

const rand = (n: number) => `R${Number(n).toFixed(2)}`
const day = (d: string) => new Date(`${d.slice(0, 10)}T12:00:00`).toLocaleDateString('en-ZA', { day: 'numeric', month: 'long', year: 'numeric' })
const BASE = '/billing/price-holds'

export function PriceHolds() {
  const q = useQuery({ queryKey: ['price-holds'], enabled: authStore.can('ADMIN_BILLING_READ'), queryFn: async () => unwrap<Held[]>(await adminApi.get(BASE)) })
  const [ending, setEnding] = useState<string | null>(null)
  const [said, setSaid] = useState<Outcome | null>(null)
  const withdraw = useDo('price-holds', async (key: string) => unwrap<Outcome>(await adminApi.post(`${BASE}/${key}/withdraw`)), setSaid)
  const may = authStore.can('ADMIN_PRICING_APPROVE')
  if (q.isError) return <Wrong error={q.error} />
  if (!q.data?.length && !said) return null
  return (
    <section aria-label="Companies that keep an old price" style={card}>
      <strong>Companies that keep an old price</strong>
      <div style={muted}>They pay it until you end it with a written notice.</div>
      {said && <p role="status" style={{ margin: '10px 0 0', color: said.notTold.length ? '#F6AD55' : '#68D391' }}>{said.told} told.{said.notTold.length > 0 && ` Not sent to ${said.notTold.join(', ')}: nothing changed there. Check the address and try again.`}</p>}
      {q.data?.map(m => {
        const open = m.companies.filter(c => !c.until), announced = m.companies.length > open.length
        return (
          <div key={m.moduleKey} style={{ marginTop: 14 }}>
            <strong>{m.name}</strong>, now {rand(m.newPrice)} for new customers
            <Facts head={['Company', 'Pays', 'Ends', 'Notice to']} rows={m.companies.map(c => [c.name, rand(c.price), c.until && c.announced != null ? `${day(c.until)}, then ${rand(c.announced)}` : 'Not planned', c.until ? c.email : ''])} />
            {may && ending !== m.moduleKey && (
              <Row>
                {open.length > 0 && <Btn onClick={() => { setSaid(null); setEnding(m.moduleKey) }}>End the old price</Btn>}
                {announced && <Btn tone="quiet" disabled={withdraw.isPending} onClick={() => withdraw.mutate(m.moduleKey)}>Take the change back and tell them</Btn>}
              </Row>
            )}
            {ending === m.moduleKey && <End held={m} close={() => setEnding(null)} done={o => { setSaid(o); setEnding(null) }} />}
          </div>
        )
      })}
      <Wrong error={withdraw.error} />
    </section>
  )
}

/** The day and the letter first; nothing is sent before the last button. */
function End({ held, close, done }: { held: Held; close: () => void; done: (o: Outcome) => void }) {
  const [from, setFrom] = useState('')
  const notice = useQuery({ queryKey: ['price-notice', held.moduleKey, from], retry: false, placeholderData: p => p, queryFn: async () => unwrap<Notice>(await adminApi.get(`${BASE}/${held.moduleKey}/notice`, { params: from ? { from } : {} })) })
  const send = useDo('price-holds', async (at: string) => unwrap<Outcome>(await adminApi.post(`${BASE}/${held.moduleKey}/end`, { from: at, newPrice: held.newPrice })), done)
  const n = notice.data, at = from || n?.firstDate
  const wrong = notice.isError || notice.isPlaceholderData
  return (
    <div style={{ marginTop: 12, borderTop: '1px solid #2D3748', paddingTop: 12 }}>
      <Text label="First day at the new price" type="date" value={at ?? ''} min={n?.firstDate} onChange={setFrom} hint={n && `The 1st of a month, at least ${n.noticeDays} days from today: ${day(n.firstDate)} or later.`} />
      <Wrong error={notice.error} />
      {n && !wrong && <><div>This goes to {n.companies === 1 ? '1 company' : `${n.companies} companies`}, each with its own name and price:</div><div style={{ ...box, whiteSpace: 'pre-wrap', marginTop: 8 }}><strong>{n.subject}</strong>{'\n\n'}{n.text}</div></>}
      <Row>
        <Btn disabled={!n || wrong || !at || send.isPending} onClick={() => send.mutate(at!)}>{send.isPending ? 'Sending' : 'Send the notice and end the old price'}</Btn>
        <Btn tone="quiet" onClick={close}>Cancel</Btn>
      </Row>
      <Wrong error={send.error} />
    </div>
  )
}
