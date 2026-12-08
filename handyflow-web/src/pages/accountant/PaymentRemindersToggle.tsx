// src/pages/accountant/PaymentRemindersToggle.tsx
// Switch for the reminders sent to clients when a fee note is overdue (7, 30 and 60 days after the due date).
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
const unwrap = (r: any) => r.data?.data ?? r.data

export default function PaymentRemindersToggle() {
  const qc = useQueryClient()
  const canSet = usePermission("ACCOUNTANT_BILLING_CONFIG")
  const [error, setError] = useState("")
  const { data } = useQuery<any>({ queryKey: ["acc-payment-reminders"], queryFn: async () => unwrap(await apiClient.get("/api/v1/accountant/billing/payment-reminders")) })
  const set = useMutation({
    mutationFn: (on: boolean) => apiClient.put("/api/v1/accountant/billing/payment-reminders", { on }),
    onSuccess: () => { setError(""); qc.invalidateQueries({ queryKey: ["acc-payment-reminders"] }) },
    onError: (e: any) => setError(e?.response?.data?.message ?? "That did not work. Try again."),
  })
  if (!data) return null
  return (
    <div style={{ fontSize: 12, color: "var(--hf-text-secondary)", marginBottom: 10 }}>
      <label style={{ display: "inline-flex", gap: 6, alignItems: "center" }}>
        <input type="checkbox" checked={!!data.on} disabled={!canSet || set.isPending} onChange={e => set.mutate(e.target.checked)} />
        Email clients a payment reminder when a fee note is 7, 30 and 60 days overdue
      </label>
      {!canSet && <span> (changing this needs the billing configuration permission)</span>}
      {error && <span style={{ color: "var(--hf-danger-text)", marginLeft: 8 }}>{error}</span>}
    </div>
  )
}
