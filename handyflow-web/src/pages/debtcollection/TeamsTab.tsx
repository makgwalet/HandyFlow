// Teams that limit which cases people see. Does nothing until a role loses "see every case" (DEBTCOLLECTION_ALL_TEAMS).
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { rowsOf, type Collector } from "./collections.logic"
import { teamNameProblem, toggleMember, teamLabel, type Team } from "./teams.logic"
import { inp } from "./ui"

const BASE = "/api/v1/debtcollection/teams"
const unwrap = (r: any) => r.data?.data ?? r.data
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }

export default function TeamsTab() {
  const qc = useQueryClient()
  const canAdmin = usePermission("DEBTCOLLECTION_ADMIN")
  const [name, setName] = useState("")
  const [error, setError] = useState<string | null>(null)
  const teams = useQuery<Team[]>({ queryKey: ["dc-teams"], queryFn: async () => unwrap(await apiClient.get(BASE)) ?? [] })
  const collectors = useQuery<Collector[]>({ queryKey: ["dc-collectors"], queryFn: async () => rowsOf<Collector>(await apiClient.get("/api/v1/debtcollection/allocation/collectors")) })
  const done = () => { setError(null); qc.invalidateQueries({ queryKey: ["dc-teams"] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const create = useMutation({ mutationFn: () => apiClient.post(BASE, { name: name.trim() }), onSuccess: () => { setName(""); done() }, onError: fail })
  const setMembers = useMutation({ mutationFn: (v: { id: string; userIds: string[] }) => apiClient.put(`${BASE}/${v.id}/members`, { userIds: v.userIds }), onSuccess: done, onError: fail })
  const setActive = useMutation({ mutationFn: (t: Team) => apiClient.put(`${BASE}/${t.id}`, { name: t.name, active: !t.active }), onSuccess: done, onError: fail })

  const list = teams.data ?? []
  const people = (collectors.data ?? []).filter(c => c.active)
  const problem = teamNameProblem(name)

  return (
    <div style={{ maxWidth: 820 }}>
      <h2 style={{ fontSize: 16, fontWeight: 700, margin: "0 0 4px" }}>Teams</h2>
      <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 14px" }}>
        Put cases on a team to limit who sees them. A person sees cases with no team, cases of their teams and cases assigned to them. Nothing changes for anyone until a role has "See every collection case" taken off it.
      </p>
      {teams.isLoading && <p style={{ fontSize: 13 }}>Loading...</p>}
      {teams.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the teams. Please try again.</p>}
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {teams.data && list.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No teams yet.</p>}
      {list.map(t => (
        <div key={t.id} style={{ padding: "10px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <div style={{ display: "flex", justifyContent: "space-between", gap: 12 }}>
            <span><strong>{teamLabel(t)}</strong> · {t.caseCount} {t.caseCount === 1 ? "case" : "cases"}</span>
            {canAdmin && <button style={btn} disabled={setActive.isPending} onClick={() => setActive.mutate(t)}>{t.active ? "Switch off" : "Switch on"}</button>}
          </div>
          <div style={{ marginTop: 6, display: "flex", gap: 12, flexWrap: "wrap" }}>
            {people.map(c => (
              <label key={c.userId} style={{ fontSize: 12, display: "flex", gap: 4, alignItems: "center" }}>
                <input type="checkbox" disabled={!canAdmin || setMembers.isPending} checked={t.memberIds.includes(c.userId)}
                  onChange={() => setMembers.mutate({ id: t.id, userIds: toggleMember(t.memberIds, c.userId) })} />
                {c.userName}
              </label>
            ))}
            {people.length === 0 && <span style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>No collectors are registered yet. Add them under allocation setup.</span>}
          </div>
        </div>
      ))}
      {canAdmin && (
        <div style={{ marginTop: 14, display: "flex", gap: 6 }}>
          <input aria-label="New team name" value={name} onChange={e => setName(e.target.value)} placeholder="Team name" style={{ ...inp, flex: 1, fontSize: 13 }} />
          <button style={btn} disabled={!!problem || create.isPending} onClick={() => create.mutate()}>Add team</button>
        </div>
      )}
    </div>
  )
}
