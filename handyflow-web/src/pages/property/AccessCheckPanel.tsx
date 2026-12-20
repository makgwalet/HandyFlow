// Who holds permissions that should not sit with one person (PR-26). A report only: nobody is blocked.
import { useQuery } from "@tanstack/react-query"
import { ownerBankApi } from "../../api/propertyOwnerBank.api"
import { usePermission } from "../../hooks/usePermission"
import { Banner, Table, th, td } from "./ui"

export default function AccessCheckPanel() {
  const can = usePermission("PROPERTY_ADMIN") || usePermission("PROPERTY_APPROVE")
  const q = useQuery({ queryKey: ["property-access-check"], queryFn: ownerBankApi.access, enabled: can })
  if (!can || !q.data) return null
  return (
    <div style={{ marginTop: 24 }}>
      <h4 style={{ margin: "0 0 8px" }}>Access check</h4>
      {q.data.length === 0
        ? <Banner tone="ok">No one holds a pair of permissions that should be kept apart.</Banner>
        : <>
          <Banner tone="warn">These people can do two things that are safer in different hands. In a one-person business this is expected. Nothing is blocked.</Banner>
          <Table>
            <thead><tr><th style={th}>Person</th><th style={th}>What they can do</th></tr></thead>
            <tbody>{q.data.map(f => <tr key={f.userId + f.pair}><td style={td}>{f.user}</td><td style={td}>{f.why}</td></tr>)}</tbody>
          </Table>
        </>}
    </div>
  )
}
