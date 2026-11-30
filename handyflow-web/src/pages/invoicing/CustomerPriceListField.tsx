// src/pages/invoicing/CustomerPriceListField.tsx
//
// The catalogue price list a customer buys on. Their future quotes and invoices start from that list's prices; with none chosen
// the normal prices apply. Prices already on documents are not changed.
import { useEffect, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { readAssignment, readLists } from "./customerPrices.logic"
import { apiMessage } from "./queries"
import { Btn, panel, sectionTitle } from "./ui"

export default function CustomerPriceListField({ customerId, canChange }: { customerId: string; canChange: boolean }) {
  const qc = useQueryClient()
  const key = ["customer-price-list", customerId]
  const url = `/api/v1/invoicing/customers/${customerId}/price-list`
  const [choice, setChoice] = useState("")
  const [msg, setMsg] = useState("")
  const { data: lists } = useQuery({ queryKey: ["price-lists"], queryFn: async () => { const b = (await apiClient.get("/api/v1/invoicing/price-lists")).data; return readLists(b?.data ?? b) } })
  const { data } = useQuery({ queryKey: key, queryFn: async () => { const b = (await apiClient.get(url)).data; return readAssignment(b?.data ?? b) } })
  useEffect(() => { if (data !== undefined) setChoice(data?.priceListId ?? "") }, [data])
  const save = useMutation({
    mutationFn: (priceListId: string) => apiClient.put(url, { priceListId: priceListId || null }),
    onSuccess: () => { setMsg(""); qc.invalidateQueries({ queryKey: key }); qc.invalidateQueries({ queryKey: ["customer-item-prices", customerId] }) },
    onError: (e: unknown) => setMsg(apiMessage(e, "Could not save the price list.")),
  })
  const others = (lists ?? []).filter(l => !l.defaultList)
  if (data === undefined || others.length === 0) return null   // nothing to choose from
  const changed = choice !== (data?.priceListId ?? "")
  return (
    <section style={{ ...panel, padding: 18 }} aria-label="Customer price list">
      <p style={sectionTitle}>Price list for this customer</p>
      <div style={{ fontSize: 13, color: "var(--hf-text-muted)", marginBottom: 10 }}>
        {data ? `Quotes and invoices start from the ${data.name} prices. Where that list has no price for an item, the normal price is used.` : "Not set: the normal prices apply."}
      </div>
      {canChange ? (
        <div style={{ display: "flex", gap: 8, alignItems: "center" }}>
          <select aria-label="Price list" value={choice} onChange={e => setChoice(e.target.value)}
            style={{ flex: 1, minWidth: 0, padding: "6px 10px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13 }}>
            <option value="">Normal prices</option>
            {others.map(l => <option key={l.id} value={l.id}>{l.name}</option>)}
          </select>
          <Btn small disabled={!changed || save.isPending} onClick={() => save.mutate(choice)}>Save</Btn>
        </div>
      ) : data && <div style={{ fontSize: 13, fontWeight: 600 }}>{data.name}</div>}
      {msg && <div role="alert" style={{ fontSize: 12.5, color: "var(--hf-danger-text)", marginTop: 8 }}>{msg}</div>}
    </section>
  )
}
