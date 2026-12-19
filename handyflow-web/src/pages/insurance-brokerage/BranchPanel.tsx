// Branches: who is in which branch, which clients are in which branch, and the company switch. Admins only; the server enforces it.
// Branch names are added with the other names under "Stages and segments" (kind "Branch"). Nothing is filled in for you.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, ErrorLine, muted } from "../projects/tabs/pmKit"
import { Pick } from "../insurance/parts"
import { BASE, useLookups } from "./lookups"
import { type Person } from "./adviser.logic"
import { branchMap, branchRequest, branchScopeNote } from "./branches.logic"

interface Label { id: string; kind: string; name: string }

export function BranchPanel({ people, loadFailed, onClose }: { people: Person[]; loadFailed: boolean; onClose: () => void }) {
  const qc = useQueryClient()
  const { clients } = useLookups()
  const [err, setErr] = useState("")
  const labels = useQuery({ queryKey: ["ib-labels"], queryFn: async () => (await apiClient.get(`${BASE}/client-labels`)).data as Label[] })
  const settings = useQuery({ queryKey: ["ib-branch-settings"], queryFn: async () => (await apiClient.get(`${BASE}/branch-settings`)).data as { branchScopeOn: boolean; clientsWithoutBranch: number } })
  const clientRows = useQuery({ queryKey: ["ib-client-branches"], queryFn: async () => (await apiClient.get(`${BASE}/client-branches`)).data as { clientId: string; branchLabelId: string | null }[] })
  const userRows = useQuery({ queryKey: ["ib-user-branches"], queryFn: async () => (await apiClient.get(`${BASE}/user-branches`)).data as { userId: string; branchLabelId: string | null }[] })
  const branches = (labels.data ?? []).filter(l => l.kind === "BRANCH")
  const byClient = branchMap(clientRows.data ?? []), byUser = branchMap(userRows.data ?? [])
  const refresh = () => { for (const k of ["ib-branch-settings", "ib-client-branches", "ib-user-branches"]) qc.invalidateQueries({ queryKey: [k] }) }
  const fail = async (e: unknown) => setErr(await errorText(e, "Could not save"))
  const flip = useMutation({ mutationFn: (on: boolean) => apiClient.put(`${BASE}/branch-settings`, { branchScopeOn: on }), onSuccess: refresh, onError: fail })
  const setClient = useMutation({ mutationFn: (v: { id: string; choice: string }) => apiClient.put(`${BASE}/clients/${v.id}/branch`, branchRequest(v.choice)), onSuccess: () => { setErr(""); toast.success("Saved"); refresh() }, onError: fail })
  const setUser = useMutation({ mutationFn: (v: { id: string; choice: string }) => apiClient.put(`${BASE}/user-branches/${v.id}`, branchRequest(v.choice)), onSuccess: () => { setErr(""); toast.success("Saved"); refresh() }, onError: fail })
  const options = branches.map(b => [b.id, b.name] as const)
  const on = settings.data?.branchScopeOn ?? false
  return (
    <Dialog title="Branches" onClose={onClose} width={640} footer={<Btn onClick={onClose}>Close</Btn>}>
      <div style={{ ...muted, marginBottom: 10 }}>Add branch names under "Stages and segments" first. Nothing is filled in for you. Each client and each person can be in one branch.</div>
      {settings.isError ? <ErrorLine text="Could not load the branch settings." /> : (
        <div style={{ marginBottom: 12 }}>
          <label style={{ fontWeight: 700, fontSize: 13 }}><input type="checkbox" checked={on} disabled={flip.isPending || !settings.data} onChange={e => flip.mutate(e.target.checked)} /> Limit people to their own branch's clients</label>
          <div style={muted}>{branchScopeNote(on, settings.data?.clientsWithoutBranch ?? 0)}</div>
        </div>)}
      {branches.length === 0 && <div style={muted}>No branches are set up yet.</div>}
      <div style={{ fontSize: 13, fontWeight: 700, margin: "10px 0 4px" }}>People</div>
      {loadFailed ? <div style={muted}>Could not load the people in your company.</div> : people.map(p => (
        <div key={p.id} style={{ display: "flex", justifyContent: "space-between", gap: 8, alignItems: "center", padding: "2px 0", fontSize: 13 }}>
          <span>{p.name}</span>
          <Pick label="" value={byUser[p.id] ?? ""} onChange={v => setUser.mutate({ id: p.id, choice: v })} blank="No branch" options={options} />
        </div>))}
      <div style={{ fontSize: 13, fontWeight: 700, margin: "10px 0 4px" }}>Clients</div>
      {clients.map(c => (
        <div key={c.id} style={{ display: "flex", justifyContent: "space-between", gap: 8, alignItems: "center", padding: "2px 0", fontSize: 13 }}>
          <span>{c.clientName}</span>
          <Pick label="" value={byClient[c.id] ?? ""} onChange={v => setClient.mutate({ id: c.id, choice: v })} blank="No branch" options={options} />
        </div>))}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}
