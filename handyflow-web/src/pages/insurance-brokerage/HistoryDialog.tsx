// Who changed what on one record. Managers only: it shows what each colleague did.
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { Btn, Dialog, Empty, muted, td, when } from "../projects/tabs/pmKit"
import { BASE } from "./lookups"
import { actionLabel, actorLabel } from "./history.logic"

interface Row { id: string; action: string; summary: string; createdAt: string; actorName: string | null }

export default function HistoryDialog({ entityType, entityId, onClose }: { entityType: string; entityId: string; onClose: () => void }) {
  const { data, isError, isLoading } = useQuery({
    queryKey: ["ib-history", entityType, entityId],
    queryFn: async () => (await apiClient.get(`${BASE}/history`, { params: { entityType, entityId } })).data as Row[],
  })
  const rows = data ?? []
  return (
    <Dialog title="History" onClose={onClose} width={620} footer={<Btn onClick={onClose}>Close</Btn>}>
      {isError ? <Empty>Could not load the history.</Empty> : isLoading ? <Empty>Loading…</Empty> : rows.length === 0 ? <Empty>Nothing has been recorded yet. Changes made before this was switched on are not shown.</Empty> : (
        <table style={{ width: "100%", borderCollapse: "collapse" }}>
          <tbody>{rows.map(r => (
            <tr key={r.id}>
              <td style={td}><b>{actionLabel(r.action)}</b><div style={muted}>{r.summary}</div></td>
              <td style={{ ...td, whiteSpace: "nowrap" }}>{actorLabel(r.actorName)}<div style={muted}>{when(r.createdAt)}</div></td>
            </tr>))}</tbody>
        </table>)}
    </Dialog>
  )
}
