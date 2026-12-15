// src/pages/bookings/RoomsTab.tsx
// Rooms (chairs, bays, treatment rooms) and which of them each service needs. A room can only hold one booking at a time.
import { useState } from "react"
import { useMutation, useQueries, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { useBookingsAccess } from "./access"
import { needLine, roomNameError, sameSet, toggleId, type Room } from "./rooms.logic"

interface Service { id: string; name: string }

const card = { border: "1px solid var(--hf-border)", borderRadius: 12, padding: 16, background: "var(--hf-surface)" } as const
const input = { padding: "8px 10px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 14, background: "var(--hf-surface)", color: "var(--hf-text)" } as const
const button = { padding: "8px 12px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 14, background: "var(--hf-surface)", color: "var(--hf-text)", cursor: "pointer" } as const
const primary = { ...button, background: "var(--hf-primary)", color: "var(--hf-on-primary, #fff)", borderColor: "transparent", fontWeight: 600 } as const

const messageOf = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? fallback

export default function RoomsTab() {
  const { canSetup } = useBookingsAccess()
  const qc = useQueryClient()
  const [newName, setNewName] = useState("")
  const [editing, setEditing] = useState<{ id: string; name: string } | null>(null)
  const [error, setError] = useState("")
  const [draft, setDraft] = useState<Record<string, string[]>>({})

  const roomsQ = useQuery<Room[]>({
    queryKey: ["booking-rooms"],
    queryFn: async () => { const r = await apiClient.get("/api/v1/bookings/rooms"); const d = r.data?.data ?? r.data; return Array.isArray(d) ? d : [] },
  })
  const servicesQ = useQuery<Service[]>({
    queryKey: ["booking-services"],
    queryFn: async () => { const r = await apiClient.get("/api/v1/bookings/services"); const d = r.data?.data ?? r.data; return Array.isArray(d) ? d : [] },
  })
  const rooms = roomsQ.data ?? []
  const services = servicesQ.data ?? []

  const ticked = useQueries({
    queries: services.map(s => ({
      queryKey: ["booking-service-rooms", s.id],
      queryFn: async () => { const r = await apiClient.get(`/api/v1/bookings/services/${s.id}/rooms`); const d = r.data?.data ?? r.data; return (Array.isArray(d) ? d : []) as string[] },
    })),
  })
  const savedFor = (i: number) => ticked[i]?.data ?? []

  const refresh = () => qc.invalidateQueries({ queryKey: ["booking-rooms"] })
  const failed = (e: unknown) => setError(messageOf(e, "That did not work. Please try again."))

  const add = useMutation({
    mutationFn: (name: string) => apiClient.post("/api/v1/bookings/rooms", { name }),
    onSuccess: () => { setNewName(""); setError(""); refresh() }, onError: failed,
  })
  const save = useMutation({
    mutationFn: (v: { id: string; name: string; active: boolean }) => apiClient.put(`/api/v1/bookings/rooms/${v.id}`, { name: v.name, active: v.active }),
    onSuccess: () => { setEditing(null); setError(""); refresh() }, onError: failed,
  })
  const saveService = useMutation({
    mutationFn: (v: { serviceId: string; roomIds: string[] }) => apiClient.put(`/api/v1/bookings/services/${v.serviceId}/rooms`, v.roomIds),
    onSuccess: (_d, v) => {
      setError("")
      setDraft(d => { const next = { ...d }; delete next[v.serviceId]; return next })
      qc.invalidateQueries({ queryKey: ["booking-service-rooms", v.serviceId] })
    }, onError: failed,
  })

  const tryAdd = () => {
    const problem = roomNameError(newName, rooms)
    if (problem) { setError(problem); return }
    add.mutate(newName.trim())
  }
  const tryRename = () => {
    if (!editing) return
    const problem = roomNameError(editing.name, rooms, editing.id)
    if (problem) { setError(problem); return }
    const room = rooms.find(r => r.id === editing.id)
    save.mutate({ id: editing.id, name: editing.name.trim(), active: room?.active ?? true })
  }

  return (
    <div style={{ maxWidth: 820, display: "flex", flexDirection: "column", gap: 16 }}>
      <div>
        <h2 style={{ margin: 0, fontSize: 20 }}>Rooms</h2>
        <p style={{ margin: "4px 0 0", color: "var(--hf-text-muted)", fontSize: 14 }}>
          Chairs, bays or treatment rooms. A room can only hold one booking at a time, whoever is working. Services that need no room are not affected.
        </p>
      </div>

      {error && <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 14 }}>{error}</div>}

      <section style={card} aria-label="Your rooms">
        <h3 style={{ margin: "0 0 10px", fontSize: 16 }}>Your rooms</h3>
        {roomsQ.isLoading && <div style={{ opacity: 0.5 }}>Loading…</div>}
        {roomsQ.isError && <div role="alert" style={{ color: "var(--hf-danger-text)" }}>Could not load the rooms.</div>}
        {!roomsQ.isLoading && rooms.length === 0 && <div style={{ color: "var(--hf-text-muted)", fontSize: 14 }}>No rooms yet. Add one below if some of your services need a room.</div>}
        <ul style={{ listStyle: "none", margin: 0, padding: 0, display: "flex", flexDirection: "column", gap: 8 }}>
          {rooms.map(r => (
            <li key={r.id} style={{ display: "flex", gap: 8, alignItems: "center", opacity: r.active ? 1 : 0.6 }}>
              {editing?.id === r.id ? (
                <>
                  <input style={{ ...input, flex: 1 }} value={editing.name} aria-label={`New name for ${r.name}`} onChange={e => setEditing({ id: r.id, name: e.target.value })} />
                  <button style={primary} onClick={tryRename} disabled={save.isPending}>Save</button>
                  <button style={button} onClick={() => { setEditing(null); setError("") }}>Cancel</button>
                </>
              ) : (
                <>
                  <span style={{ flex: 1, fontSize: 15 }}>{r.name}{!r.active && <em style={{ marginLeft: 8, fontSize: 12, color: "var(--hf-text-muted)" }}>switched off</em>}</span>
                  {canSetup && <button style={button} onClick={() => { setEditing({ id: r.id, name: r.name }); setError("") }}>Rename</button>}
                  {canSetup && (
                    <button style={button} disabled={save.isPending} onClick={() => save.mutate({ id: r.id, name: r.name, active: !r.active })}>
                      {r.active ? "Switch off" : "Switch on"}
                    </button>
                  )}
                </>
              )}
            </li>
          ))}
        </ul>
        {canSetup && (
          <div style={{ display: "flex", gap: 8, marginTop: 12 }}>
            <input style={{ ...input, flex: 1 }} placeholder="Room name, for example Chair 1" aria-label="New room name" value={newName}
              onChange={e => setNewName(e.target.value)} onKeyDown={e => { if (e.key === "Enter") tryAdd() }} />
            <button style={primary} onClick={tryAdd} disabled={add.isPending}>Add room</button>
          </div>
        )}
        {rooms.some(r => !r.active) && <p style={{ margin: "10px 0 0", fontSize: 12, color: "var(--hf-text-muted)" }}>A room that is switched off is not offered for new bookings. Bookings already in it stay there.</p>}
      </section>

      <section style={card} aria-label="What each service needs">
        <h3 style={{ margin: "0 0 4px", fontSize: 16 }}>What each service needs</h3>
        <p style={{ margin: "0 0 10px", color: "var(--hf-text-muted)", fontSize: 13 }}>
          Tick the rooms a service can use. Leave all unticked if it needs no room. Bookings made before you ticked a room are not in any room.
        </p>
        {services.length === 0 && <div style={{ color: "var(--hf-text-muted)", fontSize: 14 }}>Add a service first.</div>}
        <div style={{ display: "flex", flexDirection: "column", gap: 12 }}>
          {services.map((s, i) => {
            const saved = savedFor(i)
            const ids = draft[s.id] ?? saved
            const changed = !sameSet(ids, saved)
            return (
              <div key={s.id} style={{ borderTop: "1px solid var(--hf-border)", paddingTop: 10 }}>
                <div style={{ fontWeight: 600, marginBottom: 6 }}>{s.name}</div>
                <div style={{ display: "flex", gap: 14, flexWrap: "wrap" }}>
                  {rooms.map(r => (
                    <label key={r.id} style={{ fontSize: 14, display: "flex", gap: 6, alignItems: "center", opacity: r.active ? 1 : 0.6 }}>
                      <input type="checkbox" checked={ids.includes(r.id)} disabled={!canSetup}
                        aria-label={`${s.name} uses ${r.name}`}
                        onChange={() => setDraft(d => ({ ...d, [s.id]: toggleId(ids, r.id) }))} />
                      {r.name}
                    </label>
                  ))}
                  {rooms.length === 0 && <span style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>Add a room above first.</span>}
                </div>
                <div style={{ fontSize: 13, color: "var(--hf-text-muted)", marginTop: 6 }}>{needLine(ids, rooms)}</div>
                {canSetup && changed && (
                  <div style={{ marginTop: 8, display: "flex", gap: 8 }}>
                    <button style={primary} disabled={saveService.isPending} onClick={() => saveService.mutate({ serviceId: s.id, roomIds: ids })}>Save for {s.name}</button>
                    <button style={button} onClick={() => setDraft(d => { const next = { ...d }; delete next[s.id]; return next })}>Undo</button>
                  </div>
                )}
              </div>
            )
          })}
        </div>
      </section>
    </div>
  )
}
