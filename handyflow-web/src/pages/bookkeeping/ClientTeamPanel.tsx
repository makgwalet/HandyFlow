// Who works on one client: shown under the client's row on the Clients tab.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { unwrap } from "./bookkeeping.logic"
import { ROLE_LABEL, failureText, nameOf, peopleToOffer, rolesLeftFor, type Assignment } from "./team.logic"
import { btn, danger, field, muted, primary } from "./ui"

export default function ClientTeamPanel({ clientId }: { clientId: string }) {
  const qc = useQueryClient()
  const canAssign = usePermission("BOOKKEEPING_ASSIGN")
  const base = `/api/v1/bookkeeping/clients/${clientId}/assignments`
  const [error, setError] = useState<string | null>(null)
  const [userId, setUserId] = useState("")
  const [role, setRole] = useState("BOOKKEEPER")

  const { data: team = [], isLoading } = useQuery<Assignment[]>({
    queryKey: ["bk-client-team", clientId],
    queryFn: async () => unwrap(await apiClient.get(base)) ?? [],
  })
  const { data: users = [] } = useQuery<any[]>({
    queryKey: ["bk-staff-options"],
    enabled: canAssign,
    queryFn: async () => { const d = (await apiClient.get("/api/v1/identity/users?size=200")).data; return d?.content ?? d?.data?.content ?? d?.data ?? d ?? [] },
  })
  const refresh = () => { setError(null); qc.invalidateQueries({ queryKey: ["bk-client-team", clientId] }) }
  const assign = useMutation({ mutationFn: () => apiClient.post(base, { userId, role }), onSuccess: () => { setUserId(""); refresh() }, onError: e => setError(failureText(e)) })
  const remove = useMutation({ mutationFn: (id: string) => apiClient.delete(`${base}/${id}`), onSuccess: refresh, onError: e => setError(failureText(e)) })

  const roleChoices = userId ? rolesLeftFor(userId, team) : Object.keys(ROLE_LABEL)
  const pickRole = roleChoices.includes(role) ? role : roleChoices[0] ?? ""
  return (
    <div style={{ padding: "8px 4px" }}>
      {error && <div role="alert" style={{ ...danger, marginBottom: 6 }}>{error}</div>}
      {isLoading && <p style={muted}>Loading…</p>}
      {!isLoading && team.length === 0 && <p style={muted}>Nobody is assigned to this client yet.</p>}
      {team.length > 0 && (
        <ul style={{ margin: "0 0 8px", paddingLeft: 18, fontSize: 12 }}>
          {team.map(a => (
            <li key={a.id}>{nameOf(a)} — {ROLE_LABEL[a.role] ?? a.role}
              {canAssign && <> <button style={{ ...btn, padding: "2px 8px" }} aria-label={`Remove ${nameOf(a)} as ${ROLE_LABEL[a.role] ?? a.role}`} onClick={() => remove.mutate(a.id)}>Remove</button></>}
            </li>))}
        </ul>
      )}
      {canAssign && (
        <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center" }}>
          <select aria-label="Person" value={userId} onChange={e => setUserId(e.target.value)} style={field}>
            <option value="">Choose a person…</option>
            {peopleToOffer(users, team.map(t => ({ userId: t.userId, role: t.role }))).map((u: any) => <option key={u.id} value={u.id}>{u.firstName} {u.lastName}</option>)}
          </select>
          <select aria-label="Role" value={pickRole} onChange={e => setRole(e.target.value)} style={field}>
            {roleChoices.map(r => <option key={r} value={r}>{ROLE_LABEL[r]}</option>)}
          </select>
          <button style={primary} disabled={!userId || !pickRole || assign.isPending} onClick={() => { setRole(pickRole); assign.mutate() }}>Assign</button>
        </div>
      )}
    </div>
  )
}
