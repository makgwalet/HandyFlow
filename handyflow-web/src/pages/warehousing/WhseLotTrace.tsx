// src/pages/warehousing/WhseLotTrace.tsx
//
// Recall trace for one lot. Read only: where the lot came in, where it sits now, every order and customer it went to, and every stock
// movement. It answers "which customers got this batch?" in one place. It shows what the ledger holds; stock that was received before the
// lot was recorded on movements, or orders shipped before lots were allocated, are not in it.
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { btnGhost, card, Chip, fmtQty, Modal } from "./whseUi"
import { downloadLotTraceCsv } from "./lotTraceCsv"

export interface Trace {
  lot: { id: string; clientName: string; sku: string; description: string | null; lotNumber: string; expiryDate: string | null; blocked: boolean; blockedReason: string | null }
  summary: { received: number; returnedIn: number; shipped: number; otherNet: number; onHandNow: number; allocatedNow: number; ledgerBalances: boolean }
  positions: { inventoryId: string; locationCode: string; status: string; qtyOnHand: number; qtyAllocated: number }[]
  movements: { at: string; type: string; qtyChange: number; status: string; referenceNumber: string | null; locationCode: string | null }[]
  orders: { orderId: string; orderReference: string | null; shipToName: string | null; orderStatus: string; shippedDate: string | null; carrier: string | null; trackingNumber: string | null; allocationStatus: string; qty: number; locationCode: string | null }[]
  truncated: boolean
}

const h: React.CSSProperties = { fontSize: 12, fontWeight: 700, color: "var(--hf-text-muted)", margin: "16px 0 6px", textTransform: "uppercase", letterSpacing: 0.4 }
const row: React.CSSProperties = { display: "flex", justifyContent: "space-between", gap: 10, padding: "8px 12px", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 12.5, color: "var(--hf-text)", flexWrap: "wrap" }

export default function WhseLotTrace({ lotId, lotNumber, onClose }: { lotId: string; lotNumber: string; onClose: () => void }) {
  const { data, isLoading, isError } = useQuery<Trace>({
    queryKey: ["whse-lot-trace", lotId],
    queryFn: async () => (await apiClient.get(`/api/v1/warehousing/lots/${lotId}/trace`)).data,
  })
  return (
    <Modal title={`Trace of lot ${lotNumber}`} onClose={onClose} width={720}>
      {isLoading && <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Loading…</p>}
      {isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>The trace could not be loaded.</p>}
      {data && (
        <div>
          <p style={{ fontSize: 13, margin: 0, color: "var(--hf-text)" }}>
            <strong>{data.lot.sku}</strong>{data.lot.description ? ` · ${data.lot.description}` : ""} · {data.lot.clientName}
            {data.lot.expiryDate ? ` · exp ${data.lot.expiryDate}` : ""} {data.lot.blocked && <Chip bg="var(--hf-danger-soft)" fg="var(--hf-danger-text)">BLOCKED</Chip>}
          </p>
          {data.lot.blocked && data.lot.blockedReason && <p style={{ fontSize: 12, color: "var(--hf-danger-text)", margin: "2px 0 0" }}>{data.lot.blockedReason}</p>}

          <div style={{ ...card, padding: 12, marginTop: 12, display: "flex", gap: 18, flexWrap: "wrap", fontSize: 12.5 }}>
            <span>Received <strong>{fmtQty(data.summary.received)}</strong></span>
            <span>Returned in <strong>{fmtQty(data.summary.returnedIn)}</strong></span>
            <span>Shipped <strong>{fmtQty(data.summary.shipped)}</strong></span>
            <span>Other changes <strong>{fmtQty(data.summary.otherNet)}</strong></span>
            <span>On hand now <strong>{fmtQty(data.summary.onHandNow)}</strong></span>
            <span>Allocated now <strong>{fmtQty(data.summary.allocatedNow)}</strong></span>
          </div>
          {!data.summary.ledgerBalances && (
            <p role="alert" style={{ fontSize: 12.5, color: "var(--hf-warning-text)", margin: "8px 0 0" }}>
              The movements do not add up to what is on hand. Do not rely on these figures until the difference is explained.
            </p>
          )}
          {data.truncated && (
            <p role="alert" style={{ fontSize: 12.5, color: "var(--hf-warning-text)", margin: "8px 0 0" }}>
              This lot has more history than can be shown here. The list is cut short, so the figures above cover only what is listed.
            </p>
          )}

          <div style={{ marginTop: 10 }}><button onClick={() => downloadLotTraceCsv(data)} style={btnGhost}>Download CSV</button></div>

          <p style={h}>Where it is now</p>
          <div style={{ ...card, overflow: "hidden" }}>
            {data.positions.length === 0 ? <p style={{ ...row, borderTop: "none", color: "var(--hf-text-faint)" }}>None in stock.</p>
              : data.positions.map(p => <div key={p.inventoryId} style={row}><span>{p.locationCode} · {p.status}</span><span>{fmtQty(p.qtyOnHand)} on hand{p.qtyAllocated > 0 ? `, ${fmtQty(p.qtyAllocated)} allocated` : ""}</span></div>)}
          </div>

          <p style={h}>Orders and customers</p>
          <div style={{ ...card, overflow: "hidden" }}>
            {data.orders.length === 0 ? <p style={{ ...row, borderTop: "none", color: "var(--hf-text-faint)" }}>No order has held stock of this lot.</p>
              : data.orders.map((o, i) => (
                <div key={o.orderId + i} style={{ ...row, borderTop: i === 0 ? "none" : row.borderTop }}>
                  <span><strong>{o.orderReference ?? o.orderId.slice(0, 8)}</strong> · {o.shipToName ?? "no customer name"}{o.carrier ? ` · ${o.carrier}` : ""}{o.trackingNumber ? ` ${o.trackingNumber}` : ""}</span>
                  <span>{fmtQty(o.qty)} · {o.allocationStatus.toLowerCase()}{o.shippedDate ? ` · shipped ${o.shippedDate}` : ` · order ${o.orderStatus.toLowerCase()}`}</span>
                </div>))}
          </div>

          <p style={h}>Every movement</p>
          <div style={{ ...card, overflow: "hidden", maxHeight: 260, overflowY: "auto" }}>
            {data.movements.length === 0 ? <p style={{ ...row, borderTop: "none", color: "var(--hf-text-faint)" }}>No movement is recorded against this lot.</p>
              : data.movements.map((m, i) => (
                <div key={i} style={{ ...row, borderTop: i === 0 ? "none" : row.borderTop }}>
                  <span>{m.at.slice(0, 10)} · {m.type}{m.referenceNumber ? ` · ${m.referenceNumber}` : ""}{m.locationCode ? ` · ${m.locationCode}` : ""}</span>
                  <span>{m.qtyChange > 0 ? "+" : ""}{fmtQty(m.qtyChange)}</span>
                </div>))}
          </div>
        </div>
      )}
    </Modal>
  )
}
