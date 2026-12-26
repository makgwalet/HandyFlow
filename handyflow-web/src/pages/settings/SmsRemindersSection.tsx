// src/pages/settings/SmsRemindersSection.tsx
//
// Whether overdue reminders are also sent by SMS, and a short list of the latest ones.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { FactTable } from "../../components/ui/FactTable"
import { ErrorState } from "../../components/ui/ErrorState"
import { Skeleton } from "../../components/ui/Skeleton"
import { STATUS_LABEL, readItems, readView, statusNote, type SmsItem, type SmsView } from "../invoicing/smsReminders.logic"

const URL = "/api/v1/invoicing/sms-reminders"
const apiMsg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? fallback

export default function SmsRemindersSection() {
  const qc = useQueryClient()
  const [err, setErr] = useState("")
  const { data: view, isLoading, error, refetch, isFetching } = useQuery<SmsView | null>({ queryKey: ["sms-reminders"], retry: false, queryFn: async () => { const r = await apiClient.get(URL); return readView(r?.data?.data ?? r?.data) } })
  const { data: items = [] } = useQuery<SmsItem[]>({ queryKey: ["sms-reminders-recent"], retry: false, enabled: !!view?.enabled, queryFn: async () => { const r = await apiClient.get(`${URL}/recent`); return readItems(r?.data?.data ?? r?.data) } })
  const toggle = useMutation({
    mutationFn: async (enabled: boolean) => { const r = await apiClient.put(URL, { enabled }); return readView(r?.data?.data ?? r?.data) },
    onSuccess: () => { setErr(""); qc.invalidateQueries({ queryKey: ["sms-reminders"] }); qc.invalidateQueries({ queryKey: ["sms-reminders-recent"] }) },
    onError: (e: unknown) => setErr(apiMsg(e, "That could not be saved. Please try again.")),
  })
  if (isLoading) return <Skeleton shape="rows" count={2} />
  if (!view) return <ErrorState title="The text reminders could not be loaded" error={error} retrying={isFetching} onRetry={() => void refetch()} />
  return (
    <div style={{ display: "flex", flexDirection: "column", gap: 10 }}>
      <label style={{ display: "inline-flex", gap: 8, alignItems: "center", fontSize: 14 }}>
        <input type="checkbox" aria-label="Send SMS reminders" checked={view.enabled} disabled={toggle.isPending} onChange={e => toggle.mutate(e.target.checked)} />
        Also text overdue reminders
      </label>
      <p style={{ margin: 0, fontSize: 13, color: view.providerLive ? "var(--hf-text-muted)" : "var(--hf-warn-text, var(--hf-text-muted))" }}>{statusNote(view)}</p>
      <p style={{ margin: 0, fontSize: 12, color: "var(--hf-text-muted)" }}>Each text costs you money with your SMS provider. Only South African and international mobile numbers are texted; landlines are skipped. Customers who asked not to be chased are not texted.</p>
      {err && <div role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{err}</div>}
      {view.enabled && items.length > 0 && (
        <FactTable caption="Latest texts" columns={[{ title: "To" }, { title: "Message" }, { title: "Status" }]}
          rows={items.map(i => ({ key: i.id, cells: [i.to, i.body, `${STATUS_LABEL[i.status] ?? i.status}${i.lastError ? ` (${i.lastError})` : ""}`] }))} />
      )}
    </div>
  )
}
