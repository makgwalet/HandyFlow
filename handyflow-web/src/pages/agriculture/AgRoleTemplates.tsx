// Starting points for Agriculture roles, read-only. Nothing here creates or changes a role: create the role on the Team screen
// (Settings, Roles) and give it these permissions as a first set. Owners only (the server asks for AGRICULTURE_ADMIN).
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { QueryError } from "./agUi"

export interface AgRoleTemplate { key: string; name: string; description: string; permissions: string[] }

export default function AgRoleTemplates() {
  const q = useQuery<AgRoleTemplate[]>({
    queryKey: ["ag-role-templates"],
    queryFn: async () => { const d = (await apiClient.get("/api/v1/agriculture/role-templates")).data; return d?.data ?? d ?? [] },
  })
  if (q.isError) return <QueryError onRetry={() => q.refetch()} what="the role starting points" />
  if (!q.data) return null
  return (
    <section aria-labelledby="ag-roles-h" style={{ maxWidth: 560, marginTop: 28 }}>
      <h3 id="ag-roles-h" style={{ fontSize: 14, fontWeight: 800, color: "var(--hf-text)", margin: "0 0 4px" }}>Role starting points</h3>
      <p style={{ fontSize: 12, color: "var(--hf-text-faint)", margin: "0 0 10px" }}>
        When you create a role on the Team screen, give it these permissions as a first set, then adjust. For a field worker role, start from "Field worker".
      </p>
      {q.data.map(t => (
        <div key={t.key} style={{ padding: "8px 0", borderTop: "1px solid var(--hf-border)" }}>
          <div style={{ fontSize: 13, fontWeight: 600, color: "var(--hf-text)" }}>{t.name}</div>
          <div style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>{t.description}</div>
          <div style={{ fontSize: 11, color: "var(--hf-text-faint)", fontFamily: "monospace", marginTop: 2 }}>{[...t.permissions].sort().join(", ")}</div>
        </div>
      ))}
    </section>
  )
}
