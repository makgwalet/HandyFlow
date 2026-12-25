// src/pages/warehousing/PlateContents.tsx
//
// What is recorded on a pallet licence plate: the stock lines and quantities. Recording changes no quantity; "Move plate" (patch 1012) moves the plate's stock.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { WHSE_PLATE_MOVE, WHSE_PLATE_STOCK } from "./whsePermissions"
import { btnDanger, btnGhost, btnPrimary, Chip, ErrorLine, fmtQty, inputStyle, labelStyle, Modal } from "./whseUi"
import { addProblem, MOVE_NOTE, moveChoices, moveProblem, parseQty, stockChoices, type StockItem, type StockLoc, type StockRow } from "./plateStock.logic"

export interface PlateLine { inventoryId: string; itemId: string; sku: string; description: string; locationId: string; locationCode: string; status: string
  qtyOnPlate: number; onHand: number; onAllPlates: number; shortOnHand: boolean }
export interface PlateContentsData { plateId: string; plateNumber: string; plateStatus: "ISSUED" | "VOIDED"; warehouseId: string; warehouseCode: string
  locationId: string | null; locationCode: string | null; lines: PlateLine[] }

const BASE = "/api/v1/warehousing"
const PS = `${BASE}/plate-stock`

function AddStock({ data, onSaved }: { data: PlateContentsData; onSaved: () => void }) {
  const [clientId, setClientId] = useState("")
  const [inv, setInv] = useState("")
  const [qty, setQty] = useState("")
  const { data: clients = [] } = useQuery<{ id: string; tradingName: string }[]>({ queryKey: ["whse-clients"], queryFn: async () => (await apiClient.get(`${BASE}/clients`)).data })
  const { data: locations = [] } = useQuery<StockLoc[]>({ queryKey: ["whse-locations", data.warehouseId], queryFn: async () => (await apiClient.get(`${BASE}/locations?warehouseId=${data.warehouseId}`)).data })
  const { data: stock = [] } = useQuery<StockRow[]>({ queryKey: ["whse-client-inventory", clientId], enabled: !!clientId, queryFn: async () => (await apiClient.get(`${BASE}/clients/${clientId}/inventory`)).data })
  const { data: items = [] } = useQuery<StockItem[]>({ queryKey: ["whse-items", clientId], enabled: !!clientId, queryFn: async () => (await apiClient.get(`${BASE}/clients/${clientId}/items`)).data })
  const choices = stockChoices(stock, items, locations, data.locationId)
  const problem = addProblem(inv, qty)
  const save = useMutation({
    mutationFn: async () => apiClient.put(`${PS}/${data.plateId}/lines`, { inventoryId: inv, qty: parseQty(qty) }),
    onSuccess: () => { setInv(""); setQty(""); onSaved() },
  })
  return (
    <div style={{ marginTop: 14 }}>
      <p style={{ fontSize: 13, fontWeight: 700, margin: "0 0 8px" }}>Record stock on this plate</p>
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
        <div><label style={labelStyle} htmlFor="pc-client">Client</label>
          <select id="pc-client" style={inputStyle} value={clientId} onChange={e => { setClientId(e.target.value); setInv("") }}>
            <option value="">Choose…</option>{clients.map(c => <option key={c.id} value={c.id}>{c.tradingName}</option>)}</select></div>
        <div><label style={labelStyle} htmlFor="pc-stock">Stock</label>
          <select id="pc-stock" style={inputStyle} value={inv} disabled={!clientId} onChange={e => setInv(e.target.value)}>
            <option value="">Choose…</option>{choices.map(c => <option key={c.id} value={c.id}>{c.label} ({fmtQty(c.onHand)} on hand)</option>)}</select></div>
        <div><label style={labelStyle} htmlFor="pc-qty">Quantity on the plate</label>
          <input id="pc-qty" inputMode="decimal" style={{ ...inputStyle, width: 120 }} value={qty} onChange={e => setQty(e.target.value)} /></div>
        <button style={btnPrimary} disabled={problem != null || save.isPending} title={problem ?? undefined} onClick={() => save.mutate()}>{save.isPending ? "Saving…" : "Save on plate"}</button>
      </div>
      <p style={{ fontSize: 11.5, color: "var(--hf-text-faint)", margin: "6px 0 0" }}>Choosing stock that is already on the plate changes its quantity. A plate holds stock from one location only.</p>
      <ErrorLine error={save.error} fallback="Could not save" />
    </div>
  )
}

function MovePlate({ data, onMoved }: { data: PlateContentsData; onMoved: () => void }) {
  const [to, setTo] = useState("")
  const { data: locations = [] } = useQuery<StockLoc[]>({ queryKey: ["whse-locations", data.warehouseId], queryFn: async () => (await apiClient.get(`${BASE}/locations?warehouseId=${data.warehouseId}`)).data })
  const choices = moveChoices(locations, data.locationId)
  const problem = moveProblem(to, data.lines.length)
  const move = useMutation({
    mutationFn: async () => apiClient.post(`${PS}/${data.plateId}/move`, { toLocationId: to }),
    onSuccess: () => { setTo(""); onMoved() },
  })
  return (
    <div style={{ marginTop: 14 }}>
      <p style={{ fontSize: 13, fontWeight: 700, margin: "0 0 8px" }}>Move plate</p>
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
        <div><label style={labelStyle} htmlFor="pc-move-to">New location</label>
          <select id="pc-move-to" style={inputStyle} value={to} onChange={e => setTo(e.target.value)}>
            <option value="">Choose…</option>{choices.map(l => <option key={l.id} value={l.id}>{l.code}</option>)}</select></div>
        <button style={btnPrimary} disabled={problem != null || move.isPending} title={problem ?? undefined} onClick={() => move.mutate()}>{move.isPending ? "Moving…" : "Move plate and its stock"}</button>
      </div>
      <p style={{ fontSize: 11.5, color: "var(--hf-text-faint)", margin: "6px 0 0" }}>{MOVE_NOTE}</p>
      <ErrorLine error={move.error} fallback="Could not move the plate" />
    </div>
  )
}

export function PlateContents({ plateId, onClose }: { plateId: string; onClose: () => void }) {
  const qc = useQueryClient()
  const canChange = usePermissions(WHSE_PLATE_STOCK)
  const canMove = usePermissions(WHSE_PLATE_MOVE)
  const { data, error } = useQuery<PlateContentsData>({ queryKey: ["whse-plate-stock", plateId], queryFn: async () => (await apiClient.get(`${PS}/${plateId}`)).data })
  const refresh = () => qc.invalidateQueries({ queryKey: ["whse-plate-stock", plateId] })
  // A move changes stock, so every stock screen is refreshed too.
  const moved = () => qc.invalidateQueries({ predicate: q => String(q.queryKey[0]).startsWith("whse-") })
  const remove = useMutation({ mutationFn: async (inventoryId: string) => apiClient.delete(`${PS}/${plateId}/lines/${inventoryId}`), onSuccess: refresh })
  const open = data?.plateStatus === "ISSUED"
  return (
    <Modal title={data ? `Stock on ${data.plateNumber}` : "Stock on plate"} onClose={onClose} width={760}>
      <ErrorLine error={error} fallback="Could not load the plate" />
      {data && (
        <div>
          <p style={{ fontSize: 12.5, color: "var(--hf-text-muted)", margin: "0 0 10px" }}>
            Warehouse {data.warehouseCode}{data.locationCode ? ` · location ${data.locationCode}` : ""}. Recording stock on a plate changes no quantity; use Move plate to move the plate with its stock.
          </p>
          {data.lines.length === 0
            ? <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Nothing is recorded on this plate.</p>
            : (
              <div style={{ overflowX: "auto" }}>
                <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12.5 }}>
                  <thead><tr style={{ textAlign: "left", color: "var(--hf-text-faint)" }}>{["SKU", "Description", "On plate", "On hand", "On all plates", ""].map((h, i) => <th key={i} style={{ padding: "6px 10px", fontWeight: 600 }}>{h}</th>)}</tr></thead>
                  <tbody>{data.lines.map(l => (
                    <tr key={l.inventoryId} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
                      <td style={{ padding: "6px 10px", fontWeight: 600 }}>{l.sku}{l.status !== "AVAILABLE" && <span style={{ color: "var(--hf-text-faint)", marginLeft: 6 }}>{l.status.toLowerCase()}</span>}</td>
                      <td style={{ padding: "6px 10px" }}>{l.description}</td>
                      <td style={{ padding: "6px 10px", textAlign: "right" }}>{fmtQty(l.qtyOnPlate)}</td>
                      <td style={{ padding: "6px 10px", textAlign: "right" }}>{fmtQty(l.onHand)}</td>
                      <td style={{ padding: "6px 10px", textAlign: "right" }}>{fmtQty(l.onAllPlates)}{l.shortOnHand && <> <Chip bg="var(--hf-danger-soft)" fg="var(--hf-danger-text)">More than on hand</Chip></>}</td>
                      <td style={{ padding: "6px 10px" }}>{canChange && open && <button style={{ ...btnDanger, padding: "4px 10px" }} aria-label={`Take ${l.sku} off the plate`} disabled={remove.isPending} onClick={() => remove.mutate(l.inventoryId)}>Take off</button>}</td>
                    </tr>))}</tbody>
                </table>
              </div>)}
          <ErrorLine error={remove.error} fallback="Could not take the stock off" />
          {canChange && open && <AddStock data={data} onSaved={refresh} />}
          {canMove && open && data.lines.length > 0 && <MovePlate data={data} onMoved={moved} />}
          <div style={{ marginTop: 14 }}><button style={btnGhost} onClick={onClose}>Close</button></div>
        </div>)}
    </Modal>
  )
}
