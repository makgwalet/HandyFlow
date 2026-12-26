// src/pages/billing/InvoicesPage.tsx — invoices, credit notes, payments and refunds in one list.
import { useMutation } from '@tanstack/react-query'
import { Download } from 'lucide-react'
import { apiClient } from '../../api/client'
import Chip, { type ChipTone } from '../../components/ui/Chip'
import { DataGrid, type Column } from '../../components/ui/DataGrid'
import { EmptyState } from '../../components/ui/EmptyState'
import { useGrid } from '../../components/ui/grid'
import { useDocuments, type BillingDocument } from './billing.api'
import { dateText, rand } from './billing.format'
import { ButtonLink, Failure } from './parts'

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

const owing = (d: BillingDocument) => d.kind === 'INVOICE' && d.status === 'SENT' && Number(d.balance) > 0
const title = (d: BillingDocument) => `${KIND[d.kind]}${d.kind !== 'PAYMENT' && d.number ? ` ${d.number}` : ''}`
const about = (d: BillingDocument) => [d.about && `For ${d.about}`, d.method && `${d.about ? 'by' : 'By'} ${METHOD[d.method] ?? 'other means'}`, d.kind === 'PAYMENT' && d.number && `reference ${d.number}`].filter(Boolean).join(', ')
const amount = (d: BillingDocument) => d.kind === 'PAYMENT' || d.kind === 'CREDIT_NOTE' ? -Number(d.total) : Number(d.total)

const COLUMNS: Column<BillingDocument>[] = [
  { key: 'document', title: 'Document', cell: d => <>{title(d)}{about(d) && <span className="sub">{about(d)}</span>}</> },
  { key: 'date', title: 'Date', cell: d => dateText(d.at) },
  { key: 'status', title: 'Status', cell: d => { const [text, tone] = status(d); return <><Chip tone={tone}>{text}</Chip>{owing(d) && <span className="sub">{rand(d.balance!)} by {dateText(d.dueDate!)}</span>}</> } },
  { key: 'amount', title: 'Amount incl. VAT', number: true, cell: d => <>{rand(amount(d))}{d.vat && <span className="sub">of which {rand(d.vat)} VAT</span>}</> },
]

export function InvoicesPage() {
  const grid = useGrid(), documents = useDocuments(grid.page, grid.size), download = useDownload()
  const columns: Column<BillingDocument>[] = [...COLUMNS, { key: 'do', title: 'Pay or download', quiet: true, cell: d => <>
    {owing(d) && <ButtonLink to="/billing/payment-method" label={`Pay ${d.number}`}>Pay</ButtonLink>}
    {d.pdf && <button type="button" className="hf-btn secondary" disabled={download.isPending} onClick={() => download.mutate(d)} aria-label={`Download ${d.number} as PDF`}><Download size={15} aria-hidden="true" /> PDF</button>}
  </> }]
  return (
    <section className="hf-bill-panel">
      <Failure error={download.isError ? new Error('The document could not be downloaded. Please try again.') : null} />
      <DataGrid caption="Invoices, credit notes, payments and refunds" showCaption grid={grid} columns={columns} rowKey={d => d.kind + d.id}
        query={{ ...documents, data: documents.data && { rows: documents.data.items, total: documents.data.total } }}
        empty={<EmptyState title="No invoices yet" text="Your first invoice appears here when it is sent. Nothing is charged during a trial." action={<ButtonLink to="/billing">Back to the overview</ButtonLink>} />} />
    </section>
  )
}
