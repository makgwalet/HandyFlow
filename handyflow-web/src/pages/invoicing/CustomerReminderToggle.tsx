// src/pages/invoicing/CustomerReminderToggle.tsx
//
// Leave one customer out of overdue reminder emails (a dispute, a payment arrangement), or put them back. Staff are still alerted.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { BellOff, Bell } from "lucide-react"
import { apiClient } from "../../api/client"
import { apiMessage } from "./queries"
import { Btn, panel, sectionTitle } from "./ui"

export default function CustomerReminderToggle({ customerId, canChange }: { customerId: string; canChange: boolean }) {
  const qc = useQueryClient()
  const key = ["customer-reminders", customerId]
  const url = `/api/v1/invoicing/customers/${customerId}/reminders`
  const [msg, setMsg] = useState("")
  const { data } = useQuery<boolean | null>({
    queryKey: key,
    queryFn: async () => { const b = (await apiClient.get(url)).data; const v = (b?.data ?? b)?.optedOut; return typeof v === "boolean" ? v : null },
  })
  const change = useMutation({
    mutationFn: (optedOut: boolean) => apiClient.put(url, { optedOut }),
    onSuccess: (_r, optedOut) => { setMsg(""); qc.setQueryData(key, optedOut) },
    onError: (e: unknown) => setMsg(apiMessage(e, "Could not change the reminder setting.")),
  })
  if (data === null || data === undefined) return null
  return (
    <section style={{ ...panel, padding: 18 }} aria-label="Reminders">
      <p style={sectionTitle}>Overdue reminders</p>
      <div style={{ fontSize: 13, color: "var(--hf-text-muted)", marginBottom: 10 }}>
        {data ? "This customer is not sent overdue reminder emails. Your staff are still alerted." : "This customer is sent overdue reminder emails, as set under Settings."}
      </div>
      {canChange && <Btn small icon={data ? Bell : BellOff} disabled={change.isPending} onClick={() => change.mutate(!data)}>{data ? "Resume reminders" : "Stop reminders"}</Btn>}
      {msg && <div role="alert" style={{ fontSize: 12.5, color: "var(--hf-danger-text)", marginTop: 8 }}>{msg}</div>}
    </section>
  )
}
