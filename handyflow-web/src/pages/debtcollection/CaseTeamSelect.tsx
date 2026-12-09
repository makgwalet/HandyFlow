// Put a case on a team (administrators). Shows the team to everyone.
import { useQuery, useMutation } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { teamName, type Team } from "./teams.logic"
import { inp, lbl } from "./ui"

const unwrap = (r: any) => r.data?.data ?? r.data

export default function CaseTeamSelect({ caseId, teamId, canAdmin, onChanged }: { caseId: string; teamId: string | null | undefined; canAdmin: boolean; onChanged: () => void }) {
  const teams = useQuery<Team[]>({ queryKey: ["dc-teams"], queryFn: async () => unwrap(await apiClient.get("/api/v1/debtcollection/teams")) ?? [] })
  const set = useMutation({ mutationFn: (id: string | null) => apiClient.put(`/api/v1/debtcollection/cases/${caseId}/team`, { teamId: id }), onSuccess: onChanged })
  const list = teams.data ?? []
  return (
    <div style={{ marginTop: 14 }}>
      <label style={lbl} htmlFor="dc-case-team">Team</label>
      {canAdmin ? (
        <select id="dc-case-team" value={teamId ?? ""} disabled={set.isPending} onChange={e => set.mutate(e.target.value || null)} style={inp}>
          <option value="">No team (everyone with access)</option>
          {list.filter(t => t.active || t.id === teamId).map(t => <option key={t.id} value={t.id}>{t.name}</option>)}
        </select>
      ) : <div style={{ fontSize: 13 }}>{teamName(list, teamId)}</div>}
      {set.isError && <p role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>Could not set the team. Please try again.</p>}
    </div>
  )
}
