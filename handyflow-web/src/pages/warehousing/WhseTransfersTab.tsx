// src/pages/warehousing/WhseTransfersTab.tsx
//
// Transfer orders: stock moving between two warehouses of the company, in transit in between. Draft, dispatch, receive in part or in full,
// send the missing remainder back. Nothing is written off here.
import { useMemo, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { WHSE_TRANSFER_ARRIVE, WHSE_TRANSFER_SEND } from "./whsePermissions"
import { btnGhost, btnPrimary, card, Chip, ErrorLine, fmtQty, inputStyle, labelStyle, Modal } from "./whseUi"
import { arriveProblem, buildLines, headerProblem, onTheWay, TRANSFER_STATUS, type SendPosition, type TransferStatus } from "./transfers.logic"

export interface TransferSummary { id: string; number: string; status: TransferStatus; clientId: string; clientName: string; fromWarehouseId: string; fromWarehouse: string
  toWarehouseId: string; toWarehouse: string; lines: number; createdAt: string; dispatchedAt: string | null; completedAt: string | null }
export interface TransferLine { id: string; itemId: string; sku: string; itemDescription: string; lotId: string | null; lotNumber: string | null; fromLocationId: string; fromLocationCode: string
  qtyPlanned: number; qtySent: number; qtyReceived: number; qtyReturned: number; qtyOnTheWay: number }
export interface TransferDetail { summary: TransferSummary; notes: string | null; lines: TransferLine[] }
interface OnTheWayRow { number: string; transferId: string; sku: string; itemDescription: string; lotNumber: string | null; fromWarehouse: string; toWarehouse: string; qty: number; dispatchedAt: string | null }
interface Warehouse { id: string; code: string; name: string; active: boolean }
interface Client { id: string; tradingName: string }
interface Location { id: string; code: string; active: boolean }

const BASE = "/api/v1/warehousing"
const day = (s: string | null) => (s ? s.slice(0, 10) : "–")

function NewTransfer({ onDone, onClose }: { onDone: () => void; onClose: () => void }) {
  const [clientId, setClientId] = useState("")
  const [fromId, setFromId] = useState("")
  const [toId, setToId] = useState("")
  const [notes, setNotes] = useState("")
  const [typed, setTyped] = useState<Record<string, string>>({})
  const { data: warehouses = [] } = useQuery<Warehouse[]>({ queryKey: ["whse-warehouses"], queryFn: async () => (await apiClient.get(`${BASE}/warehouses`)).data })
  const { data: clients = [] } = useQuery<Client[]>({ queryKey: ["whse-clients"], queryFn: async () => (await apiClient.get(`${BASE}/clients`)).data })
  const ready = !!clientId && !!fromId
  const { data: locations = [] } = useQuery<Location[]>({ queryKey: ["whse-locations", fromId], enabled: !!fromId, queryFn: async () => (await apiClient.get(`${BASE}/locations?warehouseId=${fromId}`)).data })
  const { data: stock = [] } = useQuery<{ itemId: string; locationId: string; available: number; status: string; lotId: string | null }[]>({ queryKey: ["whse-client-inventory", clientId], enabled: ready,
    queryFn: async () => (await apiClient.get(`${BASE}/clients/${clientId}/inventory`)).data })
  const { data: items = [] } = useQuery<{ id: string; sku: string; description: string; serialTracked?: boolean }[]>({ queryKey: ["whse-items", clientId], enabled: ready,
    queryFn: async () => (await apiClient.get(`${BASE}/clients/${clientId}/items`)).data })
  const { data: lots = [] } = useQuery<{ id: string; lotNumber: string; blocked: boolean }[]>({ queryKey: ["whse-lots", clientId], enabled: ready,
    queryFn: async () => (await apiClient.get(`${BASE}/lots?clientId=${clientId}`)).data })

  const positions: SendPosition[] = useMemo(() => {
    const loc = new Map(locations.filter(l => l.active).map(l => [l.id, l.code]))
    const item = new Map(items.map(i => [i.id, i]))
    const lot = new Map(lots.map(l => [l.id, l]))
    return stock
      .filter(s => s.status === "AVAILABLE" && s.available > 0 && loc.has(s.locationId) && item.has(s.itemId) && !item.get(s.itemId)!.serialTracked && !(s.lotId && lot.get(s.lotId)?.blocked))
      .map(s => ({ key: `${s.itemId}|${s.lotId ?? ""}|${s.locationId}`, itemId: s.itemId, sku: item.get(s.itemId)!.sku, description: item.get(s.itemId)!.description, lotId: s.lotId,
        lotNumber: s.lotId ? lot.get(s.lotId)?.lotNumber ?? null : null, locationId: s.locationId, locationCode: loc.get(s.locationId)!, available: s.available }))
      .sort((a, b) => a.sku.localeCompare(b.sku) || a.locationCode.localeCompare(b.locationCode))
  }, [stock, locations, items, lots])

  const head = headerProblem(clientId, fromId, toId)
  const built = buildLines(positions, typed)
  const problem = head ?? built.problem
  const save = useMutation({
    mutationFn: async () => apiClient.post(`${BASE}/transfer-orders`, { clientId, fromWarehouseId: fromId, toWarehouseId: toId, notes: notes.trim() || null, lines: built.lines }),
    onSuccess: () => { onDone(); onClose() },
  })
  const active = warehouses.filter(w => w.active)

  return (
    <Modal title="New transfer between warehouses" onClose={onClose} width={760}>
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", marginBottom: 12 }}>
        <div><label style={labelStyle} htmlFor="tr-client">Client</label>
          <select id="tr-client" style={inputStyle} value={clientId} onChange={e => { setClientId(e.target.value); setTyped({}) }}>
            <option value="">Choose…</option>{clients.map(c => <option key={c.id} value={c.id}>{c.tradingName}</option>)}</select></div>
        <div><label style={labelStyle} htmlFor="tr-from">From warehouse</label>
          <select id="tr-from" style={inputStyle} value={fromId} onChange={e => { setFromId(e.target.value); setTyped({}) }}>
            <option value="">Choose…</option>{active.map(w => <option key={w.id} value={w.id}>{w.code} · {w.name}</option>)}</select></div>
        <div><label style={labelStyle} htmlFor="tr-to">To warehouse</label>
          <select id="tr-to" style={inputStyle} value={toId} onChange={e => setToId(e.target.value)}>
            <option value="">Choose…</option>{active.map(w => <option key={w.id} value={w.id}>{w.code} · {w.name}</option>)}</select></div>
      </div>
      {ready && (positions.length === 0
        ? <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>This client has no good, unallocated stock in the chosen warehouse to send. Serial-tracked items cannot be moved on a transfer yet.</p>
        : (
          <div style={{ ...card, maxHeight: 300, overflow: "auto", marginBottom: 12 }}>
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12.5 }}>
              <thead><tr style={{ textAlign: "left", color: "var(--hf-text-faint)" }}>{["Item", "Lot", "Location", "Available", "Send"].map(h => <th key={h} style={{ padding: "8px 12px", fontWeight: 600 }}>{h}</th>)}</tr></thead>
              <tbody>{positions.map(p => (
                <tr key={p.key} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
                  <td style={{ padding: "6px 12px" }}>{p.sku} <span style={{ color: "var(--hf-text-muted)" }}>{p.description}</span></td>
                  <td style={{ padding: "6px 12px" }}>{p.lotNumber ?? "–"}</td>
                  <td style={{ padding: "6px 12px" }}>{p.locationCode}</td>
                  <td style={{ padding: "6px 12px" }}>{fmtQty(p.available)}</td>
                  <td style={{ padding: "6px 12px" }}><input aria-label={`Send ${p.sku} from ${p.locationCode}`} inputMode="decimal" style={{ ...inputStyle, width: 90 }} value={typed[p.key] ?? ""} onChange={e => setTyped({ ...typed, [p.key]: e.target.value })} /></td>
                </tr>))}</tbody>
            </table>
          </div>))}
      <label style={labelStyle} htmlFor="tr-notes">Notes (optional)</label>
      <textarea id="tr-notes" style={{ ...inputStyle, width: "100%", minHeight: 50 }} maxLength={1000} value={notes} onChange={e => setNotes(e.target.value)} />
      <p style={{ fontSize: 11.5, color: "var(--hf-text-faint)", margin: "8px 0" }}>Saving makes a draft. Nothing leaves the warehouse until you dispatch it.</p>
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8 }}>
        <button style={btnGhost} onClick={onClose}>Close</button>
        <button style={btnPrimary} disabled={problem != null || save.isPending} title={problem ?? undefined} onClick={() => save.mutate()}>{save.isPending ? "Saving…" : "Save draft"}</button>
      </div>
      <ErrorLine error={save.error} fallback="Could not save the transfer" />
    </Modal>
  )
}

function ArriveRow({ transferId, line, warehouseId, mode, onDone }: { transferId: string; line: TransferLine; warehouseId: string; mode: "receive" | "send-back"; onDone: () => void }) {
  const left = onTheWay(line)
  const [qty, setQty] = useState(String(left))
  const [loc, setLoc] = useState("")
  const { data: locations = [] } = useQuery<Location[]>({ queryKey: ["whse-locations", warehouseId], queryFn: async () => (await apiClient.get(`${BASE}/locations?warehouseId=${warehouseId}`)).data })
  const problem = arriveProblem(qty, loc, left)
  const go = useMutation({ mutationFn: async () => apiClient.post(`${BASE}/transfer-orders/${transferId}/lines/${line.id}/${mode}`, { qty: Number(qty.replace(",", ".")), locationId: loc }), onSuccess: onDone })
  const word = mode === "receive" ? "Receive" : "Send back"
  return (
    <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap", margin: "6px 0" }}>
      <input aria-label={`${word} quantity for ${line.sku}`} inputMode="decimal" style={{ ...inputStyle, width: 80 }} value={qty} onChange={e => setQty(e.target.value)} />
      <select aria-label={`${word} location for ${line.sku}`} style={inputStyle} value={loc} onChange={e => setLoc(e.target.value)}>
        <option value="">Location…</option>{locations.filter(l => l.active).map(l => <option key={l.id} value={l.id}>{l.code}</option>)}</select>
      <button style={btnPrimary} disabled={problem != null || go.isPending} title={problem ?? undefined} onClick={() => go.mutate()}>{word}</button>
      <ErrorLine error={go.error} fallback={`Could not ${word.toLowerCase()}`} />
    </div>
  )
}

function Detail({ id, onClose, onChanged }: { id: string; onClose: () => void; onChanged: () => void }) {
  const qc = useQueryClient()
  const canSend = usePermissions(WHSE_TRANSFER_SEND)
  const canArrive = usePermissions(WHSE_TRANSFER_ARRIVE)
  const { data } = useQuery<TransferDetail>({ queryKey: ["whse-transfer", id], queryFn: async () => (await apiClient.get(`${BASE}/transfer-orders/${id}`)).data })
  const refresh = () => { qc.invalidateQueries({ queryKey: ["whse-transfer", id] }); onChanged() }
  const dispatch = useMutation({ mutationFn: async () => apiClient.post(`${BASE}/transfer-orders/${id}/dispatch`), onSuccess: refresh })
  const cancel = useMutation({ mutationFn: async () => apiClient.post(`${BASE}/transfer-orders/${id}/cancel`), onSuccess: refresh })
  if (!data) return <Modal title="Transfer" onClose={onClose} width={820}><p style={{ fontSize: 13 }}>Loading…</p></Modal>
  const s = data.summary
  const st = TRANSFER_STATUS[s.status]
  return (
    <Modal title={`Transfer ${s.number}`} onClose={onClose} width={820}>
      <p style={{ fontSize: 13, margin: "0 0 10px" }}><Chip bg={st.bg} fg={st.fg}>{st.label}</Chip> &nbsp;{s.clientName}: {s.fromWarehouse} → {s.toWarehouse}</p>
      {data.notes && <p style={{ fontSize: 12.5, color: "var(--hf-text-muted)", margin: "0 0 10px" }}>{data.notes}</p>}
      <div style={{ ...card, overflowX: "auto", marginBottom: 12 }}>
        <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12.5 }}>
          <thead><tr style={{ textAlign: "left", color: "var(--hf-text-faint)" }}>{["Item", "Lot", "From", "Planned", "Sent", "Received", "Sent back", "On its way"].map(h => <th key={h} style={{ padding: "8px 12px", fontWeight: 600 }}>{h}</th>)}</tr></thead>
          <tbody>{data.lines.map(l => (
            <tr key={l.id} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
              <td style={{ padding: "6px 12px" }}>{l.sku} <span style={{ color: "var(--hf-text-muted)" }}>{l.itemDescription}</span></td>
              <td style={{ padding: "6px 12px" }}>{l.lotNumber ?? "–"}</td>
              <td style={{ padding: "6px 12px" }}>{l.fromLocationCode}</td>
              <td style={{ padding: "6px 12px" }}>{fmtQty(l.qtyPlanned)}</td>
              <td style={{ padding: "6px 12px" }}>{fmtQty(l.qtySent)}</td>
              <td style={{ padding: "6px 12px" }}>{fmtQty(l.qtyReceived)}</td>
              <td style={{ padding: "6px 12px" }}>{fmtQty(l.qtyReturned)}</td>
              <td style={{ padding: "6px 12px", fontWeight: 600 }}>{fmtQty(onTheWay(l))}</td>
            </tr>))}</tbody>
        </table>
      </div>
      {s.status === "IN_TRANSIT" && canArrive && data.lines.filter(l => onTheWay(l) > 0).map(l => (
        <div key={l.id} style={{ ...card, padding: 10, marginBottom: 8 }}>
          <p style={{ fontSize: 12.5, fontWeight: 700, margin: 0 }}>{l.sku}{l.lotNumber ? ` · lot ${l.lotNumber}` : ""}: {fmtQty(onTheWay(l))} on its way</p>
          <p style={{ fontSize: 11.5, color: "var(--hf-text-faint)", margin: "6px 0 0" }}>Received at {s.toWarehouse}:</p>
          <ArriveRow transferId={id} line={l} warehouseId={s.toWarehouseId} mode="receive" onDone={refresh} />
          <p style={{ fontSize: 11.5, color: "var(--hf-text-faint)", margin: "6px 0 0" }}>Did not arrive: put it back at {s.fromWarehouse} (nothing is written off):</p>
          <ArriveRow transferId={id} line={l} warehouseId={s.fromWarehouseId} mode="send-back" onDone={refresh} />
        </div>))}
      {s.status === "DRAFT" && canSend && (
        <div style={{ display: "flex", gap: 8, justifyContent: "flex-end" }}>
          <button style={btnGhost} disabled={cancel.isPending} onClick={() => cancel.mutate()}>Cancel draft</button>
          <button style={btnPrimary} disabled={dispatch.isPending} onClick={() => dispatch.mutate()}>{dispatch.isPending ? "Dispatching…" : "Dispatch: stock leaves now"}</button>
        </div>)}
      <ErrorLine error={dispatch.error ?? cancel.error} fallback="That could not be done" />
    </Modal>
  )
}

export default function WhseTransfersTab() {
  const qc = useQueryClient()
  const canSend = usePermissions(WHSE_TRANSFER_SEND)
  const [status, setStatus] = useState("")
  const [creating, setCreating] = useState(false)
  const [openId, setOpenId] = useState<string | null>(null)
  const { data: rows = [], isLoading } = useQuery<TransferSummary[]>({ queryKey: ["whse-transfers", status], queryFn: async () => (await apiClient.get(`${BASE}/transfer-orders${status ? `?status=${status}` : ""}`)).data })
  const { data: onWay = [] } = useQuery<OnTheWayRow[]>({ queryKey: ["whse-transfers-in-transit"], queryFn: async () => (await apiClient.get(`${BASE}/transfer-orders/in-transit`)).data })
  const refresh = () => { qc.invalidateQueries({ queryKey: ["whse-transfers"] }); qc.invalidateQueries({ queryKey: ["whse-transfers-in-transit"] }); qc.invalidateQueries({ queryKey: ["whse-client-inventory"] }) }
  return (
    <div>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 8, flexWrap: "wrap", marginBottom: 12 }}>
        <label style={{ fontSize: 12.5, display: "inline-flex", gap: 8, alignItems: "center" }}>Show
          <select aria-label="Status" style={inputStyle} value={status} onChange={e => setStatus(e.target.value)}>
            <option value="">All</option>{(Object.keys(TRANSFER_STATUS) as TransferStatus[]).map(k => <option key={k} value={k}>{TRANSFER_STATUS[k].label}</option>)}</select></label>
        {canSend && <button style={btnPrimary} onClick={() => setCreating(true)}>New transfer</button>}
      </div>
      {onWay.length > 0 && (
        <div style={{ ...card, padding: 12, marginBottom: 14 }}>
          <p style={{ fontSize: 13, fontWeight: 700, margin: "0 0 6px" }}>On its way now ({onWay.length} line{onWay.length === 1 ? "" : "s"})</p>
          {onWay.map((r, i) => (
            <p key={i} style={{ fontSize: 12.5, margin: "2px 0" }}>{fmtQty(r.qty)} × {r.sku}{r.lotNumber ? ` (lot ${r.lotNumber})` : ""}: {r.fromWarehouse} → {r.toWarehouse} <span style={{ color: "var(--hf-text-faint)" }}>· {r.number} · sent {day(r.dispatchedAt)}</span></p>))}
        </div>)}
      {isLoading ? <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Loading…</p> : rows.length === 0
        ? <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>No transfers yet. A transfer moves a client's stock from one warehouse to another, with the stock in transit in between.</p>
        : (
          <div style={{ ...card, overflowX: "auto" }}>
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12.5 }}>
              <thead><tr style={{ textAlign: "left", color: "var(--hf-text-faint)" }}>{["Number", "Client", "From", "To", "Lines", "Status", "Created", ""].map(h => <th key={h} style={{ padding: "8px 12px", fontWeight: 600 }}>{h}</th>)}</tr></thead>
              <tbody>{rows.map(r => { const st = TRANSFER_STATUS[r.status]; return (
                <tr key={r.id} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
                  <td style={{ padding: "8px 12px", fontWeight: 600 }}>{r.number}</td>
                  <td style={{ padding: "8px 12px" }}>{r.clientName}</td>
                  <td style={{ padding: "8px 12px" }}>{r.fromWarehouse}</td>
                  <td style={{ padding: "8px 12px" }}>{r.toWarehouse}</td>
                  <td style={{ padding: "8px 12px" }}>{r.lines}</td>
                  <td style={{ padding: "8px 12px" }}><Chip bg={st.bg} fg={st.fg}>{st.label}</Chip></td>
                  <td style={{ padding: "8px 12px" }}>{day(r.createdAt)}</td>
                  <td style={{ padding: "8px 12px" }}><button style={{ ...btnGhost, padding: "4px 10px" }} onClick={() => setOpenId(r.id)}>Open</button></td>
                </tr>) })}</tbody>
            </table>
          </div>)}
      {creating && <NewTransfer onDone={refresh} onClose={() => setCreating(false)} />}
      {openId && <Detail id={openId} onClose={() => setOpenId(null)} onChanged={refresh} />}
    </div>
  )
}
