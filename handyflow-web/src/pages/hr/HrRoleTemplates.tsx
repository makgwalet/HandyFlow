// "Starting roles": HR and payroll roles a company can add with one click. Off until chosen; nobody is given the role.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { addedMessage, canAddRoleTemplate, permissionList, type RoleAdded, type RoleTemplates } from "./roleTemplates.logic"

const unwrap = <T,>(r: any): T => r.data?.data ?? r.data

export default function HrRoleTemplates({ permissions }: { permissions: string[] }) {
  const qc = useQueryClient()
  const [outcome, setOutcome] = useState("")
  const [error, setError] = useState("")
  const canAdd = canAddRoleTemplate(permissions)
  const q = useQuery<RoleTemplates>({
    queryKey: ["hr-role-templates"],
    queryFn: async () => unwrap<RoleTemplates>(await apiClient.get("/api/v1/hr/role-templates")),
  })
  const add = useMutation({
    mutationFn: async (key: string) => unwrap<RoleAdded>(await apiClient.post(`/api/v1/hr/role-templates/${encodeURIComponent(key)}/add`)),
    onSuccess: r => { setOutcome(addedMessage(r)); setError(""); qc.invalidateQueries({ queryKey: ["hr-role-templates"] }); qc.invalidateQueries({ queryKey: ["hr-user-rights-review"] }) },
    onError: (e: any) => { setOutcome(""); setError(e?.response?.data?.message ?? "The role could not be added.") },
  })
  const templates = q.data?.templates ?? []
  if (templates.length === 0) return null
  return (
    <details style={{ marginBottom: 14, border: "1px solid var(--hf-border)", borderRadius: 8, padding: "8px 12px" }}>
      <summary style={{ cursor: "pointer", fontSize: 13, fontWeight: 600 }}>Starting roles for HR and payroll</summary>
      <p style={{ margin: "8px 0", fontSize: 12, color: "var(--hf-text-muted)" }}>
        Add one to this company as an ordinary role you can rename or change. Nothing is added until you choose it, and nobody is given the role.
      </p>
      {outcome && <div role="status" style={{ margin: "0 0 8px", fontSize: 13 }}>{outcome}</div>}
      {error && <div role="alert" style={{ margin: "0 0 8px", fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</div>}
      <ul style={{ listStyle: "none", margin: 0, padding: 0, display: "flex", flexDirection: "column", gap: 8 }}>
        {templates.map(t => (
          <li key={t.key} style={{ display: "flex", gap: 12, alignItems: "flex-start", justifyContent: "space-between" }}>
            <div style={{ minWidth: 0 }}>
              <div style={{ fontSize: 13, fontWeight: 600 }}>{t.name}</div>
              <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{t.description}</div>
              <div style={{ fontSize: 11, color: "var(--hf-text-muted)" }}>{permissionList(t.permissions)}</div>
            </div>
            {t.alreadyAdded
              ? <span style={{ fontSize: 12, whiteSpace: "nowrap" }}>Already added</span>
              : <button type="button" disabled={!canAdd || add.isPending} onClick={() => add.mutate(t.key)}
                  title={canAdd ? undefined : "Only someone who manages roles can add a role"}
                  aria-label={`Add ${t.name}`}>Add role</button>}
          </li>
        ))}
      </ul>
    </details>
  )
}
