// Which properties each staff member can open. Nothing ticked means all properties.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { detailApi, userLabel } from "../../api/propertyDetail.api"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { Btn, Banner, Empty, Field, inp } from "./ui"

export default function AccessTab() {
  const qc = useQueryClient()
  const admin = usePermission("PROPERTY_ADMIN")
  const [userId, setUserId] = useState("")
  const [picked, setPicked] = useState<string[] | null>(null)
  const users = useQuery({ queryKey: ["property-access-users"], queryFn: detailApi.users })
  const props = useQuery({ queryKey: ["property-access-props"], queryFn: detailApi.propertyList })
  const scope = useQuery({ queryKey: ["property-access-scope", userId], queryFn: () => detailApi.scope(userId), enabled: !!userId })
  const current = picked ?? scope.data ?? []
  const save = useMutation({
    mutationFn: () => detailApi.setScope(userId, current.length === 0 ? null : current),
    onSuccess: () => { toast.success("Saved."); setPicked(null); qc.invalidateQueries({ queryKey: ["property-access-scope", userId] }) },
    onError: e => toast.error(errorMessage(e, "Could not save.")),
  })
  const toggle = (id: string) => setPicked(current.includes(id) ? current.filter(x => x !== id) : [...current, id])
  return (
    <div>
      <Banner tone="info">Limit a staff member to certain properties. They can then only open those properties, their units and their leases. Lists still show everything, so use this with care. People with no limit see all properties.</Banner>
      <div style={{ maxWidth: 360, margin: "12px 0" }}>
        <Field label="Staff member"><select style={inp} value={userId} onChange={e => { setUserId(e.target.value); setPicked(null) }}><option value="">Choose…</option>{(users.data ?? []).map(u => <option key={u.id} value={u.id}>{userLabel(u)}</option>)}</select></Field>
      </div>
      {userId && ((props.data ?? []).length === 0 ? <Empty>No properties.</Empty> : <>
        <p style={{ fontSize: 13, margin: "0 0 6px" }}>{current.length === 0 ? "No limit: all properties." : `Limited to ${current.length} propert${current.length === 1 ? "y" : "ies"}.`}</p>
        {(props.data ?? []).map(p => <label key={p.id} style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13, marginBottom: 4 }}><input type="checkbox" disabled={!admin} checked={current.includes(p.id)} onChange={() => toggle(p.id)} /> {p.name}</label>)}
        {admin && <div style={{ marginTop: 12 }}><Btn disabled={save.isPending || picked === null} onClick={() => save.mutate()}>Save</Btn></div>}</>)}
    </div>
  )
}
