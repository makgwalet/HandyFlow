// src/pages/warehousing/WhseWavesTab.tsx
//
// Pick waves: pending orders of one client started together and walked as one combined pick list. Releasing a wave starts picking for every order with
// the same rules as starting each by hand (all or nothing). The combined list is a guide; picks are still recorded on each order.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { WHSE_WAVE_WORK } from "./whsePermissions"
import { btnDanger, btnGhost, btnPrimary, card, Chip, ErrorLine, fmtQty, inputStyle, labelStyle, Modal } from "./whseUi"
import { WaveCluster } from "./WaveCluster"
import { addProblem, progressText, waveProblem, WAVE_STATUS, type WaveStatus } from "./waves.logic"

export interface WaveSummary { id: string; number: string; clientId: string; clientName: string; status: WaveStatus; allowPartial: boolean; notes: string | null; orders: number
  tasksOpen: number; tasksDone: number; tasksShort: number; createdAt: string; releasedAt: string | null }
interface WaveOrder { orderId: string; orderReference: string | null; status: string; shipToName: string | null; lines: number; unitsOrdered: number }
interface Demand { itemId: string; sku: string; description: string | null; qtyOrdered: number }
interface Share { taskId: string; orderId: string; orderReference: string | null; qty: number; qtyDone: number; status: string }
interface PickLine { itemId: string; sku: string; description: string | null; lotId: string | null; lotNumber: string | null; locationId: string; locationCode: string; qty: number; qtyDone: number; orders: Share[] }
export interface WaveDetail { summary: WaveSummary; orders: WaveOrder[]; demand: Demand[]; pickList: PickLine[] }
interface Client { id: string; tradingName: string }
interface OrderRow { id: string; orderReference: string | null; shipToName: string | null; status: string; requestedShipDate: string | null }

const BASE = "/api/v1/warehousing"
const day = (s: string | null) => (s ? s.slice(0, 10) : "–")

function NewWave({ onDone, onClose }: { onDone: () => void; onClose: () => void }) {
  const [clientId, setClientId] = useState("")
  const [picked, setPicked] = useState<string[]>([])
  const [partial, setPartial] = useState(false)
  const [notes, setNotes] = useState("")
  const { data: clients = [] } = useQuery<Client[]>({ queryKey: ["whse-clients"], queryFn: async () => (await apiClient.get(`${BASE}/clients`)).data })
  const { data: page } = useQuery<{ content: OrderRow[] } | OrderRow[]>({ queryKey: ["whse-outbound-orders", clientId], enabled: !!clientId,
    queryFn: async () => (await apiClient.get(`${BASE}/clients/${clientId}/outbound-orders?size=50`)).data })
  const all = Array.isArray(page) ? page : page?.content ?? []
  const pending = all.filter(o => o.status === "PENDING")
  const problem = waveProblem(clientId, picked.length)
  const save = useMutation({
    mutationFn: async () => apiClient.post(`${BASE}/pick-waves`, { clientId, orderIds: picked, notes: notes.trim() || null, allowPartial: partial }),
    onSuccess: () => { onDone(); onClose() },
  })
  const toggle = (id: string) => setPicked(picked.includes(id) ? picked.filter(x => x !== id) : [...picked, id])
  return (
    <Modal title="New pick wave" onClose={onClose} width={640}>
      <label style={labelStyle} htmlFor="wv-client">Client</label>
      <select id="wv-client" style={{ ...inputStyle, marginBottom: 10 }} value={clientId} onChange={e => { setClientId(e.target.value); setPicked([]) }}>
        <option value="">Choose…</option>{clients.map(c => <option key={c.id} value={c.id}>{c.tradingName}</option>)}</select>
      {clientId && (pending.length === 0
        ? <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>This client has no pending orders in the newest 50. Only pending orders can join a wave.</p>
        : (
          <div style={{ ...card, maxHeight: 260, overflow: "auto", marginBottom: 10 }}>
            {pending.map(o => (
              <label key={o.id} style={{ display: "flex", gap: 8, alignItems: "center", padding: "6px 12px", fontSize: 12.5, borderTop: "1px solid var(--hf-border-subtle)" }}>
                <input type="checkbox" checked={picked.includes(o.id)} onChange={() => toggle(o.id)} />
                <strong>{o.orderReference ?? `Order ${o.id.slice(0, 8)}`}</strong>
                <span style={{ color: "var(--hf-text-muted)" }}>{o.shipToName ?? ""}{o.requestedShipDate ? ` · ship by ${day(o.requestedShipDate)}` : ""}</span>
              </label>))}
          </div>))}
      <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 12.5, marginBottom: 10 }}>
        <input type="checkbox" checked={partial} onChange={e => setPartial(e.target.checked)} />
        Allow short stock: a line the stock cannot cover is picked in part and the rest is back-ordered
      </label>
      <label style={labelStyle} htmlFor="wv-notes">Notes (optional)</label>
      <textarea id="wv-notes" style={{ ...inputStyle, width: "100%", minHeight: 50 }} maxLength={1000} value={notes} onChange={e => setNotes(e.target.value)} />
      <p style={{ fontSize: 11.5, color: "var(--hf-text-faint)", margin: "8px 0" }}>Saving makes a draft. No stock is set aside until you release it.</p>
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8 }}>
        <button style={btnGhost} onClick={onClose}>Close</button>
        <button style={btnPrimary} disabled={problem != null || save.isPending} title={problem ?? undefined} onClick={() => save.mutate()}>{save.isPending ? "Saving…" : "Save draft"}</button>
      </div>
      <ErrorLine error={save.error} fallback="Could not make the wave" />
    </Modal>
  )
}

/** Pending orders of the wave's client that are not in it yet; ticked ones are added to the draft. */
function AddOrders({ waveId, clientId, inWave, onAdded }: { waveId: string; clientId: string; inWave: string[]; onAdded: () => void }) {
  const [picked, setPicked] = useState<string[]>([])
  const { data: page } = useQuery<{ content: OrderRow[] } | OrderRow[]>({ queryKey: ["whse-outbound-orders", clientId],
    queryFn: async () => (await apiClient.get(`${BASE}/clients/${clientId}/outbound-orders?size=50`)).data })
  const all = Array.isArray(page) ? page : page?.content ?? []
  const open = all.filter(o => o.status === "PENDING" && !inWave.includes(o.id))
  const problem = addProblem(inWave.length, picked.length)
  const add = useMutation({ mutationFn: async () => apiClient.post(`${BASE}/pick-waves/${waveId}/orders`, { orderIds: picked }), onSuccess: () => { setPicked([]); onAdded() } })
  if (open.length === 0) return null
  return (
    <div style={{ marginBottom: 10 }}>
      <p style={{ fontSize: 12.5, fontWeight: 700, margin: "10px 0 4px" }}>Add pending orders</p>
      <div style={{ ...card, maxHeight: 160, overflow: "auto", marginBottom: 6 }}>
        {open.map(o => (
          <label key={o.id} style={{ display: "flex", gap: 8, alignItems: "center", padding: "6px 12px", fontSize: 12.5, borderTop: "1px solid var(--hf-border-subtle)" }}>
            <input type="checkbox" checked={picked.includes(o.id)} onChange={() => setPicked(picked.includes(o.id) ? picked.filter(x => x !== o.id) : [...picked, o.id])} />
            <strong>{o.orderReference ?? `Order ${o.id.slice(0, 8)}`}</strong><span style={{ color: "var(--hf-text-muted)" }}>{o.shipToName ?? ""}</span>
          </label>))}
      </div>
      <button style={btnGhost} disabled={problem != null || add.isPending} title={problem ?? undefined} onClick={() => add.mutate()}>{add.isPending ? "Adding…" : "Add chosen orders"}</button>
      <ErrorLine error={add.error} fallback="Could not add the orders" />
    </div>
  )
}

function Detail({ id, onClose, onChanged }: { id: string; onClose: () => void; onChanged: () => void }) {
  const qc = useQueryClient()
  const canWork = usePermissions(WHSE_WAVE_WORK)
  const [view, setView] = useState<"location" | "tote">("location")
  const { data } = useQuery<WaveDetail>({ queryKey: ["whse-wave", id], queryFn: async () => (await apiClient.get(`${BASE}/pick-waves/${id}`)).data })
  const refresh = () => { qc.invalidateQueries({ queryKey: ["whse-wave", id] }); onChanged() }
  const release = useMutation({ mutationFn: async () => apiClient.post(`${BASE}/pick-waves/${id}/release`), onSuccess: () => { refresh(); qc.invalidateQueries({ queryKey: ["whse-outbound-orders"] }); qc.invalidateQueries({ queryKey: ["whse-client-inventory"] }) } })
  const cancel = useMutation({ mutationFn: async () => apiClient.post(`${BASE}/pick-waves/${id}/cancel`), onSuccess: refresh })
  const remove = useMutation({ mutationFn: async (orderId: string) => apiClient.delete(`${BASE}/pick-waves/${id}/orders/${orderId}`), onSuccess: refresh })
  if (!data) return <Modal title="Pick wave" onClose={onClose}><p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Loading…</p></Modal>
  const s = data.summary
  const st = WAVE_STATUS[s.status]
  const draft = s.status === "DRAFT"
  return (
    <Modal title={`${s.number} · ${s.clientName}`} onClose={onClose} width={820}>
      <p style={{ fontSize: 12.5, margin: "0 0 8px" }}><Chip bg={st.bg} fg={st.fg}>{st.label}</Chip>
        <span style={{ marginLeft: 8, color: "var(--hf-text-muted)" }}>{s.orders} order{s.orders === 1 ? "" : "s"}{s.allowPartial ? " · short stock allowed" : ""}{s.status === "RELEASED" ? ` · ${progressText(s.tasksOpen, s.tasksDone, s.tasksShort)}` : ""}</span></p>
      {s.notes && <p style={{ fontSize: 12.5, margin: "0 0 8px" }}>{s.notes}</p>}
      <p style={{ fontSize: 12.5, fontWeight: 700, margin: "10px 0 4px" }}>Orders</p>
      <div style={{ ...card, marginBottom: 10 }}>
        {data.orders.map(o => (
          <div key={o.orderId} style={{ display: "flex", justifyContent: "space-between", alignItems: "center", padding: "6px 12px", fontSize: 12.5, borderTop: "1px solid var(--hf-border-subtle)" }}>
            <span><strong>{o.orderReference ?? `Order ${o.orderId.slice(0, 8)}`}</strong> <span style={{ color: "var(--hf-text-muted)" }}>{o.shipToName ?? ""} · {o.lines} line{o.lines === 1 ? "" : "s"} · {fmtQty(o.unitsOrdered)} units · {o.status.toLowerCase()}</span></span>
            {draft && canWork && data.orders.length > 1 && <button aria-label={`Take ${o.orderReference ?? o.orderId} out`} style={{ ...btnGhost, padding: "3px 10px" }} disabled={remove.isPending} onClick={() => remove.mutate(o.orderId)}>Take out</button>}
          </div>))}
      </div>
      {draft && canWork && <AddOrders waveId={id} clientId={s.clientId} inWave={data.orders.map(o => o.orderId)} onAdded={refresh} />}
      {draft && (
        <>
          <p style={{ fontSize: 12.5, fontWeight: 700, margin: "10px 0 4px" }}>Units wanted</p>
          <div style={{ ...card, marginBottom: 10 }}>
            {data.demand.map(d => <p key={d.itemId} style={{ fontSize: 12.5, margin: 0, padding: "5px 12px", borderTop: "1px solid var(--hf-border-subtle)" }}>{fmtQty(d.qtyOrdered)} × {d.sku} <span style={{ color: "var(--hf-text-muted)" }}>{d.description ?? ""}</span></p>)}
          </div>
        </>)}
      {s.status === "RELEASED" && (
        <>
          <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", margin: "10px 0 4px" }}>
            <p style={{ fontSize: 12.5, fontWeight: 700, margin: 0 }}>{view === "tote" ? "Pick by tote, in walking order" : "Combined pick list, in walking order"}</p>
            <div role="tablist" aria-label="Pick list view" style={{ display: "flex", gap: 6 }}>
              {([["location", "By location"], ["tote", "By tote"]] as const).map(([k, label]) => (
                <button key={k} role="tab" aria-selected={view === k} style={{ ...btnGhost, padding: "3px 10px", fontWeight: view === k ? 700 : 500 }} onClick={() => setView(k)}>{label}</button>))}
            </div>
          </div>
          {view === "tote" ? <WaveCluster waveId={id} /> : data.pickList.length === 0
            ? <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>There is nothing to pick.</p>
            : (
              <div style={{ ...card, overflowX: "auto", marginBottom: 6 }}>
                <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12.5 }}>
                  <thead><tr style={{ textAlign: "left", color: "var(--hf-text-faint)" }}>{["Location", "Item", "Lot", "Picked", "For orders"].map(h => <th key={h} style={{ padding: "8px 12px", fontWeight: 600 }}>{h}</th>)}</tr></thead>
                  <tbody>{data.pickList.map((l, i) => (
                    <tr key={i} style={{ borderTop: "1px solid var(--hf-border-subtle)", verticalAlign: "top" }}>
                      <td style={{ padding: "6px 12px", fontWeight: 600 }}>{l.locationCode}</td>
                      <td style={{ padding: "6px 12px" }}>{l.sku} <span style={{ color: "var(--hf-text-muted)" }}>{l.description ?? ""}</span></td>
                      <td style={{ padding: "6px 12px" }}>{l.lotNumber ?? "–"}</td>
                      <td style={{ padding: "6px 12px" }}>{fmtQty(l.qtyDone)} of {fmtQty(l.qty)}</td>
                      <td style={{ padding: "6px 12px" }}>{l.orders.map(o => <div key={o.taskId}>{o.orderReference ?? "Order"}: {fmtQty(o.qty)}{o.status === "SHORT" ? " (short)" : o.status === "DONE" ? " ✓" : ""}</div>)}</td>
                    </tr>))}</tbody>
                </table>
              </div>)}
          {view === "location" && <p style={{ fontSize: 11.5, color: "var(--hf-text-faint)", margin: "0 0 6px" }}>This list is a guide. Record each pick on its own order.</p>}
        </>)}
      {draft && canWork && (
        <div style={{ display: "flex", gap: 8, justifyContent: "flex-end" }}>
          <button style={btnDanger} disabled={cancel.isPending} onClick={() => cancel.mutate()}>Cancel wave</button>
          <button style={btnPrimary} disabled={release.isPending} onClick={() => release.mutate()}>{release.isPending ? "Releasing…" : "Release: start picking every order"}</button>
        </div>)}
      <ErrorLine error={release.error ?? cancel.error ?? remove.error} fallback="That could not be done" />
    </Modal>
  )
}

export default function WhseWavesTab() {
  const qc = useQueryClient()
  const canWork = usePermissions(WHSE_WAVE_WORK)
  const [status, setStatus] = useState("")
  const [creating, setCreating] = useState(false)
  const [openId, setOpenId] = useState<string | null>(null)
  const { data: rows = [], isLoading } = useQuery<WaveSummary[]>({ queryKey: ["whse-waves", status], queryFn: async () => (await apiClient.get(`${BASE}/pick-waves${status ? `?status=${status}` : ""}`)).data })
  const refresh = () => qc.invalidateQueries({ queryKey: ["whse-waves"] })
  return (
    <div>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 8, flexWrap: "wrap", marginBottom: 12 }}>
        <label style={{ fontSize: 12.5, display: "inline-flex", gap: 8, alignItems: "center" }}>Show
          <select aria-label="Status" style={inputStyle} value={status} onChange={e => setStatus(e.target.value)}>
            <option value="">All</option>{(Object.keys(WAVE_STATUS) as WaveStatus[]).map(k => <option key={k} value={k}>{WAVE_STATUS[k].label}</option>)}</select></label>
        {canWork && <button style={btnPrimary} onClick={() => setCreating(true)}>New wave</button>}
      </div>
      {isLoading ? <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Loading…</p> : rows.length === 0
        ? <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>No waves yet. A wave groups several pending orders of one client so they are started together and picked on one combined list.</p>
        : (
          <div style={{ ...card, overflowX: "auto" }}>
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12.5 }}>
              <thead><tr style={{ textAlign: "left", color: "var(--hf-text-faint)" }}>{["Wave", "Client", "Orders", "Status", "Progress", "Created", ""].map(h => <th key={h} style={{ padding: "8px 12px", fontWeight: 600 }}>{h}</th>)}</tr></thead>
              <tbody>{rows.map(r => { const st = WAVE_STATUS[r.status]; return (
                <tr key={r.id} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
                  <td style={{ padding: "8px 12px", fontWeight: 600 }}>{r.number}</td>
                  <td style={{ padding: "8px 12px" }}>{r.clientName}</td>
                  <td style={{ padding: "8px 12px" }}>{r.orders}</td>
                  <td style={{ padding: "8px 12px" }}><Chip bg={st.bg} fg={st.fg}>{st.label}</Chip></td>
                  <td style={{ padding: "8px 12px" }}>{r.status === "RELEASED" ? progressText(r.tasksOpen, r.tasksDone, r.tasksShort) : "–"}</td>
                  <td style={{ padding: "8px 12px" }}>{day(r.createdAt)}</td>
                  <td style={{ padding: "8px 12px" }}><button style={{ ...btnGhost, padding: "4px 10px" }} onClick={() => setOpenId(r.id)}>Open</button></td>
                </tr>) })}</tbody>
            </table>
          </div>)}
      {creating && <NewWave onDone={refresh} onClose={() => setCreating(false)} />}
      {openId && <Detail id={openId} onClose={() => setOpenId(null)} onChanged={refresh} />}
    </div>
  )
}
