// Owner's panel: which farms a user may use. Pick a user, then "Every farm" or "Only these farms". The server enforces it (0792-0794);
// this only sets the list. A user with no list set can use every farm, as before.
import { useEffect, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { useActiveFarms } from "./agCrops.api"
import { btnPrimary, inp, lbl } from "./constants"
import { EmptyNote, QueryError } from "./agUi"
import { buildRequest, describeAccess, isChanged, toggleFarm, type FarmAccess } from "./agFarmAccess.logic"

interface UserRow { id: string; firstName?: string; lastName?: string; email?: string }
const BASE = "/api/v1/agriculture/farm-access"

const userLabel = (u: UserRow) => [u.firstName, u.lastName].filter(Boolean).join(" ") || u.email || u.id

export default function AgFarmAccessPanel() {
  const qc = useQueryClient()
  const [userId, setUserId] = useState("")
  const [restricted, setRestricted] = useState(false)
  const [ticked, setTicked] = useState<string[]>([])
  const [saved, setSaved] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const farms = useActiveFarms()
  const users = useQuery<UserRow[]>({
    queryKey: ["ag-access-users"],
    queryFn: async () => { const d = (await apiClient.get("/api/v1/identity/users?size=200")).data; return d?.content ?? d?.data?.content ?? d?.data ?? d ?? [] },
  })
  const access = useQuery<FarmAccess>({
    queryKey: ["ag-farm-access", userId], enabled: !!userId,
    queryFn: async () => (await apiClient.get(BASE, { params: { userId } })).data,
  })

  // when a user's saved list arrives (or changes after a save), show it
  useEffect(() => {
    if (access.data) { setRestricted(access.data.restricted); setTicked(access.data.farmIds) }
  }, [access.data])

  const save = useMutation({
    mutationFn: async () => (await apiClient.put(BASE, buildRequest(restricted, ticked, (farms.data ?? []).map(f => f.id)), { params: { userId } })).data as FarmAccess,
    onSuccess: data => { setError(null); setSaved(true); qc.setQueryData(["ag-farm-access", userId], data) },
    onError: () => { setSaved(false); setError("Could not save. Nothing was changed. Check your connection and try again.") },
  })

  const farmList = farms.data ?? []
  const names = Object.fromEntries(farmList.map(f => [f.id, f.name]))
  const changed = isChanged(access.data, restricted, ticked)

  if (farms.isError) return <QueryError onRetry={() => farms.refetch()} what="the farms" />
  return (
    <section aria-labelledby="ag-access-h" style={{ maxWidth: 560 }}>
      <h3 id="ag-access-h" style={{ fontSize: 14, fontWeight: 800, color: "var(--hf-text)", margin: "0 0 4px" }}>Who can use which farm</h3>
      <p style={{ fontSize: 12, color: "var(--hf-text-faint)", margin: "0 0 14px" }}>
        A person with no list can use every farm. Limit someone to certain farms and they see only those farms, their records and their figures.
      </p>

      <label style={lbl} htmlFor="ag-access-user">Person</label>
      <select id="ag-access-user" style={inp} value={userId} onChange={e => { setUserId(e.target.value); setSaved(false); setError(null) }}>
        <option value="">Choose a person…</option>
        {(users.data ?? []).map(u => <option key={u.id} value={u.id}>{userLabel(u)}</option>)}
      </select>
      {users.isError && <p role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text, #b42318)" }}>Could not load people.</p>}

      {userId && access.isError && <QueryError onRetry={() => access.refetch()} what="this person's access" />}
      {userId && access.isLoading && <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Loading…</p>}

      {userId && access.data && (
        <div style={{ marginTop: 14 }}>
          <p style={{ fontSize: 12, color: "var(--hf-text-secondary)", margin: "0 0 10px" }}>Now: <strong>{describeAccess(access.data, names)}</strong></p>
          <fieldset style={{ border: "none", padding: 0, margin: 0 }}>
            <legend style={lbl}>Farms this person can use</legend>
            <label style={{ display: "block", fontSize: 13, marginBottom: 6 }}>
              <input type="radio" name="ag-access-mode" checked={!restricted} onChange={() => { setRestricted(false); setSaved(false) }} /> Every farm
            </label>
            <label style={{ display: "block", fontSize: 13, marginBottom: 6 }}>
              <input type="radio" name="ag-access-mode" checked={restricted} onChange={() => { setRestricted(true); setSaved(false) }} /> Only these farms
            </label>
          </fieldset>

          {restricted && (
            <div style={{ margin: "8px 0 0 22px" }}>
              {farmList.length === 0 && <EmptyNote>There are no active farms yet.</EmptyNote>}
              {farmList.map(f => (
                <label key={f.id} style={{ display: "block", fontSize: 13, marginBottom: 4 }}>
                  <input type="checkbox" checked={ticked.includes(f.id)} onChange={() => { setTicked(toggleFarm(ticked, f.id)); setSaved(false) }} /> {f.name}
                </label>
              ))}
              {ticked.length === 0 && <p style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>No farm ticked: this person will see no farms.</p>}
            </div>
          )}

          <div style={{ marginTop: 14, display: "flex", alignItems: "center", gap: 10 }}>
            <button style={{ ...btnPrimary, opacity: changed && !save.isPending ? 1 : 0.5 }} disabled={!changed || save.isPending} onClick={() => { setSaved(false); save.mutate() }}>
              {save.isPending ? "Saving…" : "Save"}
            </button>
            {saved && <span role="status" style={{ fontSize: 12.5, color: "var(--hf-success-text-strong)" }}>Saved. It applies the next time they open a screen.</span>}
          </div>
          {error && <p role="alert" style={{ fontSize: 12.5, color: "var(--hf-danger-text, #b42318)" }}>{error}</p>}
        </div>
      )}
    </section>
  )
}
