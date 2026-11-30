// src/pages/invoicing/CustomerTermsField.tsx
//
// The payment terms agreed with one customer ("14 days", "30 days from end of month", "COD"). Used for their future invoices;
// left empty, the company's terms apply.
import { useEffect, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { apiMessage } from "./queries"
import { Btn, panel, sectionTitle } from "./ui"

export default function CustomerTermsField({ customerId, canChange }: { customerId: string; canChange: boolean }) {
  const qc = useQueryClient()
  const key = ["customer-terms", customerId]
  const url = `/api/v1/invoicing/customers/${customerId}/payment-terms`
  const [text, setText] = useState("")
  const [msg, setMsg] = useState("")
  const { data } = useQuery<string | null | undefined>({
    queryKey: key,
    queryFn: async () => { const b = (await apiClient.get(url)).data; const v = (b?.data ?? b)?.terms; return typeof v === "string" ? v : null },
  })
  useEffect(() => { if (data !== undefined) setText(data ?? "") }, [data])
  const save = useMutation({
    mutationFn: (terms: string) => apiClient.put(url, { terms }),
    onSuccess: (_r, terms) => { setMsg(""); qc.setQueryData(key, terms.trim() === "" ? null : terms.trim()) },
    onError: (e: unknown) => setMsg(apiMessage(e, "Could not save the payment terms.")),
  })
  if (data === undefined) return null
  const changed = text.trim() !== (data ?? "")
  return (
    <section style={{ ...panel, padding: 18 }} aria-label="Customer payment terms">
      <p style={sectionTitle}>Payment terms for this customer</p>
      <div style={{ fontSize: 13, color: "var(--hf-text-muted)", marginBottom: 10 }}>
        {data ? "Used for this customer's future invoices instead of the company's terms." : "Not set: the company's terms apply."}
      </div>
      {canChange && (
        <div style={{ display: "flex", gap: 8, alignItems: "center" }}>
          <input value={text} maxLength={100} onChange={e => setText(e.target.value)} placeholder="e.g. 14 days, or 30 days from end of month"
            aria-label="Payment terms" style={{ flex: 1, minWidth: 0, padding: "6px 10px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13 }} />
          <Btn small disabled={!changed || save.isPending} onClick={() => save.mutate(text)}>Save</Btn>
        </div>)}
      {!canChange && data && <div style={{ fontSize: 13, fontWeight: 600 }}>{data}</div>}
      {msg && <div role="alert" style={{ fontSize: 12.5, color: "var(--hf-danger-text)", marginTop: 8 }}>{msg}</div>}
    </section>
  )
}
