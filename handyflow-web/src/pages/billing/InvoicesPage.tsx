// src/pages/billing/InvoicesPage.tsx — invoices, credit notes, payments and refunds in one list.
import { useState } from 'react'
import { useMutation } from '@tanstack/react-query'
import { Download } from 'lucide-react'
import { apiClient } from '../../api/client'
import Chip, { type ChipTone } from '../../components/ui/Chip'
import { EmptyState } from '../../components/ui/EmptyState'
import { useDocuments, type BillingDocument } from './billing.api'
import { dateText, rand } from './billing.format'
import { ButtonLink, Failure, Loaded } from './parts'

const KIND: Record<BillingDocument['kind'], string> = { INVOICE: 'Tax invoice', CREDIT_NOTE: 'Credit note', PAYMENT: 'Payment', REFUND: 'Refund' }
const METHOD: Record<string, string> = { EFT: 'EFT', CARD: 'card', DEBIT_ORDER: 'debit order' }

function status(d: BillingDocument): [string, ChipTone] {
  if (d.kind === 'INVOICE') return d.status === 'PAID' ? ['Paid', 'ok'] : d.status === 'CREDITED' ? ['Credited', 'neutral'] : ['To pay', 'warn']
  if (d.kind === 'REFUND') return d.status === 'DONE' ? ['Paid back', 'ok'] : ['On its way', 'info']
  return d.kind === 'PAYMENT' ? ['Received', 'ok'] : ['Approved', 'ok']
}

function useDownload() {
  return useMutation({
    mutationFn: async (d: BillingDocument) => {
      const blob = (await apiClient.get(d.pdf!, { responseType: 'blob' })).data as Blob
      const url = URL.createObjectURL(blob), a = document.createElement('a')
      a.href = url
      a.download = `${d.number}.pdf`
      a.click()
      setTimeout(() => URL.revokeObjectURL(url), 10_000)
    },
  })
}

export function InvoicesPage() {
  const [size, setSize] = useState(25)
  const documents = useDocuments(size), download = useDownload()
  return (
    <Loaded query={documents} what="your invoices">{page => page.items.length === 0 ? (
      <EmptyState title="No invoices yet" text="Your first invoice appears here when it is sent. Nothing is charged during a trial." action={<ButtonLink to="/billing">Back to the overview</ButtonLink>} />
    ) : (
      <section className="hf-bill-panel">
        <Failure error={download.isError ? new Error('The document could not be downloaded. Please try again.') : null} />
        <table className="hf-bill-table stack">
          <caption>Invoices, credit notes, payments and refunds</caption>
          <thead><tr><th scope="col">Document</th><th scope="col">Date</th><th scope="col">Status</th><th scope="col" className="num">Amount incl. VAT</th><th scope="col"><span className="hf-sr-only">Download</span></th></tr></thead>
          <tbody>
            {page.items.map(d => {
              const [text, tone] = status(d), owing = d.kind === 'INVOICE' && d.status === 'SENT' && Number(d.balance) > 0
              return (
                <tr key={d.kind + d.id}>
                  <th scope="row">{KIND[d.kind]}{d.kind !== 'PAYMENT' && d.number ? ` ${d.number}` : ''}
                    {(d.about || d.method) && <span className="hf-bill-muted" style={{ display: 'block' }}>{d.about ? `For ${d.about}` : ''}{d.method ? `${d.about ? ', by ' : 'By '}${METHOD[d.method] ?? 'other means'}` : ''}{d.kind === 'PAYMENT' && d.number ? `, reference ${d.number}` : ''}</span>}
                  </th>
                  <td data-label="Date">{dateText(d.at)}</td>
                  <td data-label="Status"><span><Chip tone={tone}>{text}</Chip>{owing && <span className="hf-bill-muted" style={{ display: 'block', marginTop: 4 }}>{rand(d.balance!)} by {dateText(d.dueDate!)}</span>}</span></td>
                  <td data-label="Amount incl. VAT" className="num"><span>{rand(d.kind === 'PAYMENT' || d.kind === 'CREDIT_NOTE' ? -Number(d.total) : d.total)}{d.vat && <span className="hf-bill-muted" style={{ display: 'block' }}>of which {rand(d.vat)} VAT</span>}</span></td>
                  <td><span className="hf-bill-actions">
                    {owing && <ButtonLink to="/billing/payment-method" label={`Pay ${d.number}`}>Pay</ButtonLink>}
                    {d.pdf && <button type="button" className="hf-btn secondary" disabled={download.isPending} onClick={() => download.mutate(d)} aria-label={`Download ${d.number} as PDF`}><Download size={15} aria-hidden="true" /> PDF</button>}
                  </span></td>
                </tr>
              )
            })}
          </tbody>
        </table>
        {page.total > page.items.length && size < 100 && <div className="hf-bill-actions" style={{ marginTop: 14 }}><button type="button" className="hf-btn secondary" disabled={documents.isFetching} onClick={() => setSize(100)}>Show older</button></div>}
        <p className="hf-bill-muted" style={{ marginTop: 10 }}>Showing {page.items.length} of {page.total}</p>
      </section>
    )}</Loaded>
  )
}
