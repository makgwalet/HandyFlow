// src/pages/settings/SmsLogSection.tsx — whether texts reach anybody, and the latest ones. The switch itself is a setting (invoicing.reminders.sms).
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { ErrorState } from "../../components/ui/ErrorState"
import { FactTable } from "../../components/ui/FactTable"
import { Skeleton } from "../../components/ui/Skeleton"
import { STATUS_LABEL, readItems, readView, statusNote, type SmsItem, type SmsView } from "../invoicing/smsReminders.logic"

const URL = "/api/v1/invoicing/sms-reminders"

export default function SmsLogSection() {
  const { data: view, isLoading, error, refetch, isFetching } = useQuery<SmsView | null>({ queryKey: ["sms-reminders"], retry: false, queryFn: async () => { const r = await apiClient.get(URL); return readView(r?.data?.data ?? r?.data) } })
  const { data: items = [] } = useQuery<SmsItem[]>({ queryKey: ["sms-reminders-recent"], retry: false, enabled: !!view, queryFn: async () => { const r = await apiClient.get(`${URL}/recent`); return readItems(r?.data?.data ?? r?.data) } })
  if (isLoading) return <Skeleton shape="rows" count={2} />
  if (!view) return <ErrorState title="The texts could not be loaded" error={error} retrying={isFetching} onRetry={() => void refetch()} />
  return (
    <>
      <p className="help">{statusNote(view)}</p>
      {items.length > 0 && <FactTable caption="Latest texts" columns={[{ title: "To" }, { title: "Message" }, { title: "Status" }]}
        rows={items.map(i => ({ key: i.id, cells: [i.to, i.body, `${STATUS_LABEL[i.status] ?? i.status}${i.lastError ? ` (${i.lastError})` : ""}`] }))} />}
    </>
  )
}
