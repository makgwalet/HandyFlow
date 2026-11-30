// A line on a quote or invoice detail page saying it is written in a foreign currency, with its foreign totals. Nothing for a rand document.
import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { moneyIn, randOf, readView, type CurrencyView } from './currency.logic'

export function ForeignCurrencyNote({ kind, id }: { kind: 'invoices' | 'quotes'; id: string }) {
  const { data } = useQuery<CurrencyView | null>({
    queryKey: ['document-currency', kind, id], retry: false,
    queryFn: async () => {
      try { const r = await apiClient.get(`/api/v1/invoicing/${kind}/${id}/currency`); return readView(r?.data?.data ?? r?.data) }
      catch { return null }
    },
  })
  if (!data) return null
  return (
    <div role="note" aria-label="Foreign currency" style={{ border: '1px solid var(--hf-primary-border)', background: 'var(--hf-surface)', borderRadius: 12, padding: '10px 14px', fontSize: 13, color: 'var(--hf-text)' }}>
      <strong>{data.currency}</strong> document at R {data.rate} per {data.currency}. Total {moneyIn(data.currency, data.foreignTotal)}
      {' '}(VAT {moneyIn(data.currency, data.foreignVat)}), booked as {moneyIn('R', randOf(data.foreignTotal, data.rate))} approximately.
      <span style={{ color: 'var(--hf-text-muted)' }}> Payments and reports are in rand.</span>
    </div>
  )
}
