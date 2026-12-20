// src/pages/supply-chain/PurchaseOrdersTab.tsx
import React, { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { Plus, ChevronLeft, Send, CheckCircle, XCircle, Package, Download } from "lucide-react"
import { Modal, ErrBox, ModalFooter, Field } from "./scm.shared"
import ReceiveGoodsDialog from "./ReceiveGoodsDialog"

interface Supplier { id: string; name: string; paymentTermsDays: number }
interface Location { id: string; name: string; locationType: string }
interface PoLine { id: string; catalogueItemId?: string | null; itemName: string; supplierSku: string | null; qtyOrdered: number; qtyReceived: number; unitCost: number; vatRate: number; lineTotal: number; lineTotalIncl: number; isFullyReceived: boolean }
// NEW: backs the Goods Receipts section in the PO detail view.
interface GoodsReceipt { id: string; receiptNumber: string; status: string; receivedDate: string }
interface PO {
  id: string; orderNumber: string; supplierName: string; supplierId: string; status: string
  totalAmount: number; subtotal: number; vatAmount: number; orderDate: string
  requiredByDate: string | null; projectRef: string | null; notes: string | null
  projectId?: string | null; projectBudgetLineId?: string | null; projectCommitted?: number
  createdByName: string | null; approvedByName: string | null; rejectionReason: string | null
}

const ACCENT = "var(--hf-warning)"            // fills and borders
const ACCENT_TEXT = "var(--hf-warning-text)"  // text and icons (lighter in dark mode)
const inp: React.CSSProperties = { width: "100%", padding: "9px 12px", border: "1.5px solid var(--hf-border)", borderRadius: 9, fontSize: 14, boxSizing: "border-box", outline: "none", background: "var(--hf-surface)" }
const fmtR = (n: number) => `R ${Number(n ?? 0).toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
const fmtD = (d: string | null) => d ? new Date(d).toLocaleDateString("en-ZA") : "—"

const STATUS_CFG: Record<string, { bg: string; color: string; label: string }> = {
  DRAFT:              { bg: "var(--hf-surface-sunken)", color: "var(--hf-text-tertiary)",  label: "Draft" },
  PENDING_APPROVAL:   { bg: "var(--hf-warning-soft-strong)", color: "var(--hf-warning-text-deep)",  label: "Pending Approval" },
  APPROVED:           { bg: "var(--hf-info-soft-strong)", color: "var(--hf-info-text)",  label: "Approved" },
  SENT:               { bg: "var(--hf-violet-soft-strong)", color: "var(--hf-violet-text)",  label: "Sent to Supplier" },
  ACKNOWLEDGED:       { bg: "var(--hf-success-soft-strong)", color: "var(--hf-success-text-strong)",  label: "Acknowledged" },
  PARTIALLY_RECEIVED: { bg: "var(--hf-warning-soft)", color: "var(--hf-warning-text-deep)",  label: "Partially Received" },
  FULLY_RECEIVED:     { bg: "var(--hf-success-soft-strong)", color: "var(--hf-success-text-strong)",  label: "Fully Received" },
  CLOSED:             { bg: "var(--hf-success-soft-strong)", color: "var(--hf-success-text-strong)",  label: "Closed short" },
  INVOICED:           { bg: "var(--hf-info-soft-strong)", color: "var(--hf-info-text-strong)",  label: "Invoiced" },
  CANCELLED:          { bg: "var(--hf-danger-soft-strong)", color: "var(--hf-danger-text)",  label: "Cancelled" },
}

const STATUS_FILTERS = ["", "DRAFT", "PENDING_APPROVAL", "APPROVED", "SENT", "PARTIALLY_RECEIVED", "FULLY_RECEIVED"]

export function PurchaseOrdersTab() {
  const qc = useQueryClient()
  const [statusFilter, setStatusFilter] = useState("")
  const [detail, setDetail]   = useState<PO | null>(null)
  const [showCreate, setShowCreate] = useState(false)
  const [showAddLine, setShowAddLine] = useState(false)
  const [showReject, setShowReject]  = useState(false)
  const [rejectReason, setRejectReason] = useState("")
  const [showCancel, setShowCancel] = useState(false)
  const [cancelReason, setCancelReason] = useState("")
  const [showClose, setShowClose] = useState(false)
  const [showReceive, setShowReceive] = useState(false)
  const [reverseGr, setReverseGr] = useState<GoodsReceipt | null>(null)
  const [reverseReason, setReverseReason] = useState("")
  const [catQ, setCatQ] = useState("")
  const [pickedCat, setPickedCat] = useState<{ id: string; name: string } | null>(null)
  const [closeReason, setCloseReason] = useState("")
  const [err, setErr]         = useState("")

  const initPO = () => ({ supplierId: "", deliverToLocation: "", requiredByDate: "", projectRef: "", notes: "", internalNotes: "", projectId: "", projectBudgetLineId: "" })
  const initLine = () => ({ itemName: "", supplierSku: "", qtyOrdered: "", unitCost: "", vatRate: "15" })
  const [poForm, setPoForm]   = useState(initPO())
  const [lineForm, setLineForm] = useState(initLine())
  const spf = (k: string, v: string) => setPoForm(p => ({ ...p, [k]: v }))
  const slf = (k: string, v: string) => setLineForm(p => ({ ...p, [k]: v }))

  const { data: pos = [], isLoading } = useQuery<PO[]>({
    queryKey: ["scm-pos", statusFilter],
    queryFn: async () => {
      const url = statusFilter ? `/api/v1/supply-chain/purchase-orders?status=${statusFilter}&size=50` : "/api/v1/supply-chain/purchase-orders?size=50"
      const r = await apiClient.get(url); const d = r.data?.data ?? r.data; return Array.isArray(d) ? d : d?.content ?? []
    }, staleTime: 30_000,
  })

  const { data: lines = [] } = useQuery<PoLine[]>({
    queryKey: ["scm-po-lines", detail?.id],
    queryFn: async () => { const r = await apiClient.get(`/api/v1/supply-chain/purchase-orders/${detail!.id}/lines`); const d = r.data?.data ?? r.data; return Array.isArray(d) ? d : [] },
    enabled: !!detail,
    staleTime: 30_000,
  })

  // NEW: gap-analysis item — no way to see or download a GRN for a PO's
  // deliveries. Reuses the same endpoint already built for InvoicesTab's
  // GR-linking picker.
  const { data: goodsReceipts = [] } = useQuery<GoodsReceipt[]>({
    queryKey: ["scm-po-goods-receipts-detail", detail?.id],
    queryFn: async () => { const r = await apiClient.get(`/api/v1/supply-chain/purchase-orders/${detail!.id}/goods-receipts`); const d = r.data?.data ?? r.data; return Array.isArray(d) ? d : [] },
    enabled: !!detail,
    staleTime: 30_000,
  })

  // SC-2: PO lines can be linked to a catalogue item; only linked lines move stock when received.
  const { data: catalogue = [] } = useQuery<{ id: string; name: string }[]>({
    queryKey: ["scm-po-catalogue"],
    enabled: showAddLine,
    staleTime: 120_000,
    retry: false,
    queryFn: async () => {
      const r = await apiClient.get("/api/v1/catalogue/items")
      const d = r.data?.data ?? r.data
      return Array.isArray(d) ? d : Array.isArray(d?.content) ? d.content : []
    },
  })
  const catMatches = catQ.trim().length >= 2 ? catalogue.filter(i => i.name?.toLowerCase().includes(catQ.trim().toLowerCase()) && i.id !== pickedCat?.id).slice(0, 6) : []

  interface CostTarget { projectId: string; projectNumber: string; projectName: string; lines: { id: string; label: string }[] }
  const { data: costTargets = [] } = useQuery<CostTarget[]>({
    queryKey: ["po-project-targets"],
    enabled: showCreate || !!detail,
    staleTime: 60_000,
    retry: false,
    queryFn: async () => { const r = await apiClient.get("/api/v1/projects/cost-targets"); return r.data?.data ?? r.data ?? [] },
  })
  const [chg, setChg] = useState<{ projectId: string; lineId: string } | null>(null)
  const projectMut = useMutation({
    mutationFn: (b: { projectId: string | null; projectBudgetLineId: string | null }) => apiClient.put(`/api/v1/supply-chain/purchase-orders/${detail!.id}/project`, b),
    onSuccess: (r) => { invalidate(); const po = r.data?.data ?? r.data; if (po?.id) setDetail(po); setChg(null); setErr("") },
    onError: (e: any) => setErr(e.response?.data?.message || "Could not change the project"),
  })
  const { data: suppliers = [] } = useQuery<Supplier[]>({
    queryKey: ["scm-suppliers-list"],
    queryFn: async () => { const r = await apiClient.get("/api/v1/supply-chain/suppliers?size=200"); const d = r.data?.data ?? r.data; return Array.isArray(d) ? d : d?.content ?? [] },
    staleTime: 120_000,
  })

  const { data: locations = [] } = useQuery<Location[]>({
    queryKey: ["scm-locations"],
    queryFn: async () => { const r = await apiClient.get("/api/v1/supply-chain/locations"); const d = r.data?.data ?? r.data; return Array.isArray(d) ? d : [] },
    staleTime: 120_000,
  })

  const invalidate = () => { qc.invalidateQueries({ queryKey: ["scm-pos"] }); qc.invalidateQueries({ queryKey: ["scm-summary"] }) }
  const afterReceipt = () => { invalidate(); qc.invalidateQueries({ queryKey: ["scm-po-lines", detail?.id] }); qc.invalidateQueries({ queryKey: ["scm-po-goods-receipts-detail", detail?.id] }); qc.invalidateQueries({ queryKey: ["scm-receipts-posted"] }) }
  const invalidateLines = () => qc.invalidateQueries({ queryKey: ["scm-po-lines", detail?.id] })

  const createMut  = useMutation({ mutationFn: (b: any) => apiClient.post("/api/v1/supply-chain/purchase-orders", b), onSuccess: (r) => { invalidate(); setShowCreate(false); setPoForm(initPO()); setErr(""); const po = r.data?.data ?? r.data; if (po) setDetail(po) }, onError: (e: any) => setErr(e.response?.data?.message || "Failed to create PO") })
  const addLineMut = useMutation({ mutationFn: (b: any) => apiClient.post(`/api/v1/supply-chain/purchase-orders/${detail!.id}/lines`, b), onSuccess: (r) => { invalidateLines(); invalidate(); setShowAddLine(false); setLineForm(initLine()); setPickedCat(null); setCatQ(""); setErr(""); const po = r.data?.data ?? r.data; if (po) setDetail(po) }, onError: (e: any) => setErr(e.response?.data?.message || "Failed to add line") })
  const actionMut  = useMutation({ mutationFn: ({ action, body }: { action: string; body?: any }) => apiClient.post(`/api/v1/supply-chain/purchase-orders/${detail!.id}/${action}`, body), onSuccess: (r) => { invalidate(); const po = r.data?.data ?? r.data; if (po?.id) setDetail(po); setShowReject(false); setRejectReason(""); setShowCancel(false); setCancelReason(""); setShowClose(false); setCloseReason("") }, onError: (e: any) => setErr(e.response?.data?.message || "Action failed") })

  // NEW (gap analysis): "the single most common missing artifact" for a
  // procurement system. Blob download rather than a plain <a href> —
  // this endpoint requires the Bearer auth header apiClient already
  // attaches, which a plain anchor link can't carry.
  const [downloadingPdf, setDownloadingPdf] = useState(false)
  const downloadPdf = async (po: PO) => {
    setDownloadingPdf(true)
    try {
      const res = await apiClient.get(`/api/v1/supply-chain/purchase-orders/${po.id}/pdf`, { responseType: "blob" })
      const blob = new Blob([res.data], { type: "application/pdf" })
      const url = URL.createObjectURL(blob)
      const a = document.createElement("a")
      a.href = url
      a.download = `${po.orderNumber}.pdf`
      document.body.appendChild(a)
      a.click()
      a.remove()
      URL.revokeObjectURL(url)
    } catch (e: any) {
      setErr(e.response?.data?.message || "Failed to download PDF")
    } finally {
      setDownloadingPdf(false)
    }
  }

  // NEW: gap-analysis item — "for warehouse/delivery sign-off and dispute
  // evidence". Same blob-download pattern as the PO PDF.
  const [downloadingGrnId, setDownloadingGrnId] = useState<string | null>(null)
  const downloadGrn = async (gr: GoodsReceipt) => {
    setDownloadingGrnId(gr.id)
    try {
      const res = await apiClient.get(`/api/v1/supply-chain/goods-receipts/${gr.id}/pdf`, { responseType: "blob" })
      const blob = new Blob([res.data], { type: "application/pdf" })
      const url = URL.createObjectURL(blob)
      const a = document.createElement("a")
      a.href = url
      a.download = `${gr.receiptNumber}.pdf`
      document.body.appendChild(a)
      a.click()
      a.remove()
      URL.revokeObjectURL(url)
    } catch (e: any) {
      setErr(e.response?.data?.message || "Failed to download GRN")
    } finally {
      setDownloadingGrnId(null)
    }
  }

  if (detail) {
    const st = STATUS_CFG[detail.status] ?? STATUS_CFG.DRAFT
    return (
      <div>
        <button onClick={() => setDetail(null)} style={{ display: "flex", alignItems: "center", gap: 4, background: "none", border: "none", cursor: "pointer", color: "var(--hf-text-muted)", fontSize: 13, marginBottom: 16, padding: 0 }}>
          <ChevronLeft size={15} /> All Purchase Orders
        </button>

        {/* PO Header */}
        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-start", marginBottom: 20 }}>
          <div>
            <div style={{ display: "flex", alignItems: "center", gap: 10, marginBottom: 6 }}>
              <span style={{ fontSize: 11, fontWeight: 700, color: ACCENT_TEXT }}>{detail.orderNumber}</span>
              <span style={{ background: st.bg, color: st.color, fontSize: 11, fontWeight: 700, padding: "2px 9px", borderRadius: 20 }}>{st.label}</span>
            </div>
            <div style={{ fontSize: 18, fontWeight: 800, color: "var(--hf-text)", marginBottom: 4 }}>{detail.supplierName}</div>
            <div style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>
              Order date: {fmtD(detail.orderDate)}
              {detail.requiredByDate && ` · Required by: ${fmtD(detail.requiredByDate)}`}
              {detail.projectRef && ` · Ref: ${detail.projectRef}`}
              {detail.projectId && ` · Project: ${costTargets.find(t => t.projectId === detail.projectId)?.projectNumber ?? "charged"}`}
            </div>
            {detail.projectId && Number(detail.projectCommitted ?? 0) > 0 && (
              <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginTop: 4 }}>Committed on the project: R {Number(detail.projectCommitted).toLocaleString("en-ZA", { minimumFractionDigits: 2 })} (ex VAT)</div>
            )}
            {detail.status === "DRAFT" && costTargets.length > 0 && (
              <div style={{ marginTop: 8, display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
                <select aria-label="Charge to project" value={(chg ?? { projectId: detail.projectId ?? "" }).projectId}
                  onChange={e => setChg({ projectId: e.target.value, lineId: "" })} style={{ ...inp, width: "auto" }}>
                  <option value="">Not a project cost</option>
                  {costTargets.map(t => <option key={t.projectId} value={t.projectId}>{t.projectNumber} — {t.projectName}</option>)}
                </select>
                {chg && chg.projectId && (
                  <select aria-label="Budget line" value={chg.lineId} onChange={e => setChg({ ...chg, lineId: e.target.value })} style={{ ...inp, width: "auto" }}>
                    <option value="">Choose a line</option>
                    {(costTargets.find(t => t.projectId === chg.projectId)?.lines ?? []).map(l => <option key={l.id} value={l.id}>{l.label}</option>)}
                  </select>
                )}
                {chg && (
                  <button disabled={projectMut.isPending || (!!chg.projectId && !chg.lineId)}
                    onClick={() => projectMut.mutate({ projectId: chg.projectId || null, projectBudgetLineId: chg.projectId ? chg.lineId : null })}
                    style={{ padding: "6px 12px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", cursor: "pointer", fontSize: 12 }}>Save project</button>
                )}
              </div>
            )}
            {detail.rejectionReason && (
              <div style={{ marginTop: 8, padding: "8px 12px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 8, fontSize: 12, color: "var(--hf-danger-text)" }}>
                ✕ Returned: {detail.rejectionReason}
              </div>
            )}
          </div>
          {/* Action buttons */}
          <div style={{ display: "flex", gap: 8, flexWrap: "wrap", justifyContent: "flex-end" }}>
            {/* NEW (gap analysis): available regardless of status, unlike
                the lifecycle-transition buttons below — this is a
                reference/download action, not a state change. */}
            <ActionBtn onClick={() => downloadPdf(detail)} color="var(--hf-text-secondary)" bg="var(--hf-surface-muted)" border="var(--hf-border)" icon={Download}>
              {downloadingPdf ? "Downloading…" : "Download PDF"}
            </ActionBtn>
            {detail.status === "DRAFT" && (
              <>
                <ActionBtn onClick={() => { setShowAddLine(true); setErr("") }} color={ACCENT_TEXT} bg="var(--hf-warning-soft-strong)" border="var(--hf-warning-border-strong)" icon={Plus}>Add Line</ActionBtn>
                <ActionBtn onClick={() => { setErr(""); actionMut.mutate({ action: "submit" }) }} color="var(--hf-info-text)" bg="var(--hf-info-soft-strong)" border="var(--hf-info-border)" icon={Send}>Submit for Approval</ActionBtn>
              </>
            )}
            {detail.status === "PENDING_APPROVAL" && (
              <>
                <ActionBtn onClick={() => { setErr(""); actionMut.mutate({ action: "approve" }) }} color="var(--hf-success-text-strong)" bg="var(--hf-success-soft-strong)" border="var(--hf-success-border)" icon={CheckCircle}>Approve</ActionBtn>
                <ActionBtn onClick={() => { setShowReject(true); setErr("") }} color="var(--hf-danger-text)" bg="var(--hf-danger-soft-strong)" border="var(--hf-danger-border)" icon={XCircle}>Reject</ActionBtn>
              </>
            )}
            {["APPROVED", "SENT", "ACKNOWLEDGED", "PARTIALLY_RECEIVED"].includes(detail.status) && (
              <ActionBtn onClick={() => { setShowReceive(true); setErr("") }} color="var(--hf-success-text-strong)" bg="var(--hf-success-soft-strong)" border="var(--hf-success-border)" icon={Package}>Receive goods</ActionBtn>
            )}
            {detail.status === "PARTIALLY_RECEIVED" && (
              <ActionBtn onClick={() => { setShowClose(true); setErr("") }} color="var(--hf-danger-text)" bg="var(--hf-danger-soft-strong)" border="var(--hf-danger-border)" icon={XCircle}>Close short</ActionBtn>
            )}
            {["DRAFT", "PENDING_APPROVAL", "APPROVED", "SENT", "ACKNOWLEDGED"].includes(detail.status) && (
              <ActionBtn onClick={() => { setShowCancel(true); setErr("") }} color="var(--hf-danger-text)" bg="var(--hf-danger-soft-strong)" border="var(--hf-danger-border)" icon={XCircle}>Cancel order</ActionBtn>
            )}
            {detail.status === "APPROVED" && (
              <ActionBtn onClick={() => { setErr(""); actionMut.mutate({ action: "send" }) }} color="var(--hf-violet-text)" bg="var(--hf-violet-soft-strong)" border="var(--hf-violet-border)" icon={Send}>Mark as Sent</ActionBtn>
            )}
          </div>
        </div>

        {/* NEW: previously nothing rendered here at all — Submit for
            Approval / Approve / Mark as Sent all mutate directly from
            this view (it's a full inline detail view, not a modal, so
            it fell outside the Modal/ErrBox consolidation pass, which
            only touched the actual popup modals below). A failed
            action set the err state but had nothing to display it —
            confirmed via a real "Cannot submit a PO with no lines"
            response that produced no visible warning at all. Placed
            outside the header's flex row on purpose — that row is
            justifyContent: space-between with two children already;
            adding this as a third child there would squeeze it in
            sideways instead of showing as a proper full-width block. */}
        {err && <ErrBox msg={err} />}

        {/* Lines table */}
        <div style={{ border: "1px solid var(--hf-border)", borderRadius: 10, overflow: "hidden", marginBottom: 16 }}>
          <div style={{ background: "var(--hf-surface-muted)", padding: "10px 16px", fontSize: 12, fontWeight: 700, color: "var(--hf-text-tertiary)" }}>Line Items</div>
          {lines.length === 0
            ? <div style={{ padding: "24px 16px", textAlign: "center", color: "var(--hf-text-faint)", fontSize: 13 }}>
                No lines yet — {detail.status === "DRAFT" ? "add items using the button above" : "lines will appear once added"}
              </div>
            : <table style={{ width: "100%", borderCollapse: "collapse" }}>
                <thead><tr style={{ background: "var(--hf-surface-muted)", borderTop: "1px solid var(--hf-border)" }}>
                  {["Item", "SKU", "Qty Ordered", "Qty Received", "Unit Cost", "Subtotal", "VAT", "Total Incl.", ""].map(h => (
                    <th key={h} style={{ padding: "8px 12px", textAlign: "left", fontSize: 10, fontWeight: 700, color: "var(--hf-text-faint)", textTransform: "uppercase", letterSpacing: "0.04em" }}>{h}</th>
                  ))}
                </tr></thead>
                <tbody>
                  {lines.map((l, i) => (
                    <tr key={l.id} style={{ borderTop: "1px solid var(--hf-border-subtle)", background: i % 2 === 0 ? "var(--hf-surface)" : "var(--hf-surface-muted)" }}>
                      <td style={{ padding: "10px 12px", fontSize: 13, fontWeight: 600, color: "var(--hf-text)" }}>{l.itemName}</td>
                      <td style={{ padding: "10px 12px", fontSize: 12, color: "var(--hf-text-muted)" }}>{l.supplierSku ?? "—"}</td>
                      <td style={{ padding: "10px 12px", fontSize: 13 }}>{l.qtyOrdered.toFixed(2)}</td>
                      <td style={{ padding: "10px 12px", fontSize: 13, color: l.isFullyReceived ? "var(--hf-success-text)" : l.qtyReceived > 0 ? ACCENT_TEXT : "var(--hf-text-faint)" }}>{l.qtyReceived.toFixed(2)}{l.isFullyReceived && " ✓"}</td>
                      <td style={{ padding: "10px 12px", fontSize: 13 }}>{fmtR(l.unitCost)}</td>
                      <td style={{ padding: "10px 12px", fontSize: 13 }}>{fmtR(l.lineTotal)}</td>
                      <td style={{ padding: "10px 12px", fontSize: 12, color: "var(--hf-text-muted)" }}>{l.vatRate}%</td>
                      <td style={{ padding: "10px 12px", fontSize: 13, fontWeight: 600 }}>{fmtR(l.lineTotalIncl)}</td>
                      <td />
                    </tr>
                  ))}
                </tbody>
              </table>
          }
        </div>

        {/* NEW: gap-analysis item — no way to see or download a GRN for
            this PO's deliveries. Only shown once at least one GR exists,
            since most POs won't have one until goods actually arrive. */}
        {goodsReceipts.length > 0 && (
          <div style={{ border: "1px solid var(--hf-border)", borderRadius: 10, overflow: "hidden", marginBottom: 16 }}>
            <div style={{ background: "var(--hf-surface-muted)", padding: "10px 16px", fontSize: 12, fontWeight: 700, color: "var(--hf-text-tertiary)" }}>Goods Receipts</div>
            <div style={{ display: "flex", flexDirection: "column" }}>
              {goodsReceipts.map((gr, i) => (
                <div key={gr.id} style={{ display: "flex", justifyContent: "space-between", alignItems: "center", padding: "10px 16px", borderTop: i > 0 ? "1px solid var(--hf-border-subtle)" : "none" }}>
                  <div style={{ display: "flex", alignItems: "center", gap: 10 }}>
                    <span style={{ fontSize: 13, fontWeight: 700, color: ACCENT_TEXT }}>{gr.receiptNumber}</span>
                    <span style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>{gr.receivedDate ? fmtD(gr.receivedDate) : "—"}</span>
                    <span style={{ background: gr.status === "POSTED" ? "var(--hf-success-soft-strong)" : "var(--hf-surface-sunken)", color: gr.status === "POSTED" ? "var(--hf-success-text-strong)" : "var(--hf-text-tertiary)", fontSize: 10, fontWeight: 700, padding: "2px 8px", borderRadius: 20 }}>
                      {gr.status}
                    </span>
                  </div>
                  {gr.status === "POSTED" && (
                    <button onClick={() => { setReverseGr(gr); setReverseReason(""); setErr("") }}
                      style={{ padding: "5px 10px", background: "var(--hf-surface)", border: "1px solid var(--hf-danger-border)", borderRadius: 7, fontSize: 11, fontWeight: 600, color: "var(--hf-danger-text)", cursor: "pointer", marginLeft: "auto", marginRight: 8 }}>
                      Reverse
                    </button>
                  )}
                  <button onClick={() => downloadGrn(gr)} disabled={downloadingGrnId === gr.id}
                    style={{ display: "flex", alignItems: "center", gap: 5, padding: "5px 10px", background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 7, fontSize: 11, fontWeight: 600, color: "var(--hf-text-secondary)", cursor: "pointer" }}>
                    <Download size={11} /> {downloadingGrnId === gr.id ? "Downloading…" : "Download GRN"}
                  </button>
                </div>
              ))}
            </div>
          </div>
        )}

        {/* Totals */}
        <div style={{ display: "flex", justifyContent: "flex-end" }}>
          <div style={{ background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)", borderRadius: 10, padding: "16px 20px", minWidth: 260 }}>
            {[["Subtotal (excl. VAT)", fmtR(detail.subtotal)], ["VAT", fmtR(detail.vatAmount)]].map(([k, v]) => (
              <div key={k} style={{ display: "flex", justifyContent: "space-between", fontSize: 13, color: "var(--hf-text-muted)", marginBottom: 8 }}>
                <span>{k}</span><span>{v}</span>
              </div>
            ))}
            <div style={{ borderTop: "1px solid var(--hf-border)", paddingTop: 8, display: "flex", justifyContent: "space-between", fontSize: 15, fontWeight: 800, color: "var(--hf-text)" }}>
              <span>Total (incl. VAT)</span><span style={{ color: ACCENT_TEXT }}>{fmtR(detail.totalAmount)}</span>
            </div>
          </div>
        </div>

        {/* Receive goods (SC-2) */}
        {showReceive && (
          <ReceiveGoodsDialog poId={detail.id} orderNumber={detail.orderNumber} lines={lines} locations={locations}
            onClose={() => setShowReceive(false)} onDone={() => { setShowReceive(false); afterReceipt(); apiClient.get(`/api/v1/supply-chain/purchase-orders/${detail.id}`).then(r => { const po = r.data?.data ?? r.data; if (po?.id) setDetail(po) }).catch(() => {}) }} />
        )}

        {/* Reverse a posted receipt (SC-2): stock and the order's received quantities go back. */}
        {reverseGr && (
          <Modal title={`Reverse ${reverseGr.receiptNumber}`} onClose={() => setReverseGr(null)}>
            <p style={{ fontSize: 13, color: "var(--hf-text-muted)", marginTop: 0 }}>The stock comes back out and the order's received quantities go back down. Use this for a receipt captured by mistake.</p>
            <textarea aria-label="Reason for reversing" value={reverseReason} onChange={e => setReverseReason(e.target.value)} placeholder="e.g. Wrong delivery captured." autoFocus maxLength={300} style={{ ...inp, minHeight: 80, resize: "vertical" }} />
            {err && <ErrBox msg={err} />}
            <ModalFooter onCancel={() => setReverseGr(null)} label="Reverse receipt" accent="var(--hf-danger)"
              onConfirm={() => {
                if (reverseReason.trim().length < 3) { setErr("Give a reason, at least 3 characters"); return }
                apiClient.post(`/api/v1/supply-chain/goods-receipts/${reverseGr.id}/reverse`, { reason: reverseReason.trim() })
                  .then(() => { setReverseGr(null); afterReceipt(); apiClient.get(`/api/v1/supply-chain/purchase-orders/${detail.id}`).then(r => { const po = r.data?.data ?? r.data; if (po?.id) setDetail(po) }).catch(() => {}) })
                  .catch((e: any) => setErr(e.response?.data?.message || "The receipt could not be reversed"))
              }} />
          </Modal>
        )}

        {/* Cancel modal (SC-1): frees the budget and project commitment. Refused once goods are received or an invoice is logged. */}
        {showCancel && (
          <Modal title="Cancel this purchase order" onClose={() => setShowCancel(false)}>
            <p style={{ fontSize: 13, color: "var(--hf-text-muted)", marginTop: 0 }}>The budget and project commitment are released. Tell the supplier yourself if the order was already sent.</p>
            <textarea aria-label="Reason for cancelling" value={cancelReason} onChange={e => setCancelReason(e.target.value)}
              placeholder="e.g. Ordered from the wrong supplier." autoFocus maxLength={300}
              style={{ ...inp, minHeight: 80, resize: "vertical" }} />
            {err && <ErrBox msg={err} />}
            <ModalFooter onCancel={() => setShowCancel(false)} onConfirm={() => actionMut.mutate({ action: "cancel", body: { reason: cancelReason } })} label="Cancel order" accent="var(--hf-danger)" />
          </Modal>
        )}

        {/* Close short (SC-1): the supplier will not deliver the rest. Lines are cut back to what was received; the commitment falls. */}
        {showClose && (
          <Modal title="Close this order short" onClose={() => setShowClose(false)}>
            <p style={{ fontSize: 13, color: "var(--hf-text-muted)", marginTop: 0 }}>Every line is cut back to what was received, the order total falls and the budget and project commitment fall with it. This cannot be undone.</p>
            <textarea aria-label="Reason for closing short" value={closeReason} onChange={e => setCloseReason(e.target.value)}
              placeholder="e.g. Supplier cannot deliver the balance." autoFocus maxLength={300}
              style={{ ...inp, minHeight: 80, resize: "vertical" }} />
            {err && <ErrBox msg={err} />}
            <ModalFooter onCancel={() => setShowClose(false)} onConfirm={() => actionMut.mutate({ action: "close", body: { reason: closeReason } })} label="Close order" accent="var(--hf-danger)" />
          </Modal>
        )}

        {/* Reject modal */}
        {showReject && (
          <Modal title="Return PO for Revision" onClose={() => setShowReject(false)}>
            <p style={{ fontSize: 13, color: "var(--hf-text-muted)", marginTop: 0 }}>Provide a reason so the buyer knows what to fix.</p>
            <textarea value={rejectReason} onChange={e => setRejectReason(e.target.value)}
              placeholder="e.g. Unit costs don't match the agreed quotation." autoFocus
              style={{ ...inp, minHeight: 80, resize: "vertical" }} />
            <ModalFooter onCancel={() => setShowReject(false)} onConfirm={() => actionMut.mutate({ action: "reject", body: { reason: rejectReason } })} label="Return PO" accent="var(--hf-danger)" />
          </Modal>
        )}

        {/* Add line modal */}
        {showAddLine && (
          <Modal title="Add Line Item" onClose={() => { setShowAddLine(false); setErr("") }}>
            <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12 }}>
              <Field label="Catalogue item (links the line to stock)" span={2}>
                {pickedCat
                  ? <div style={{ fontSize: 13 }}>{pickedCat.name} <button type="button" aria-label="Unlink catalogue item" onClick={() => setPickedCat(null)}>×</button></div>
                  : <>
                      <input aria-label="Find catalogue item" value={catQ} onChange={e => setCatQ(e.target.value)} placeholder="Type 2 letters to search…" style={inp} />
                      {catMatches.map(m => <div key={m.id}><button type="button" onClick={() => { setPickedCat({ id: m.id, name: m.name }); setCatQ(""); slf("itemName", m.name) }}>Use {m.name}</button></div>)}
                    </>}
              </Field>
              <Field label="Item Name *" span={2}><input value={lineForm.itemName} onChange={e => slf("itemName", e.target.value)} placeholder="Concrete blocks 190mm" style={inp} autoFocus /></Field>
              <Field label="Supplier SKU"><input value={lineForm.supplierSku} onChange={e => slf("supplierSku", e.target.value)} placeholder="CB-190" style={inp} /></Field>
              <Field label="VAT Rate (%)"><input type="number" value={lineForm.vatRate} onChange={e => slf("vatRate", e.target.value)} style={inp} /></Field>
              <Field label="Qty Ordered *"><input type="number" value={lineForm.qtyOrdered} onChange={e => slf("qtyOrdered", e.target.value)} style={inp} /></Field>
              <Field label="Unit Cost (R) *"><input type="number" value={lineForm.unitCost} onChange={e => slf("unitCost", e.target.value)} style={inp} /></Field>
            </div>
            {err && <ErrBox msg={err} />}
            <ModalFooter onCancel={() => { setShowAddLine(false); setErr("") }} onConfirm={() => {
              if (!lineForm.itemName.trim() || !lineForm.qtyOrdered || !lineForm.unitCost) { setErr("Item name, quantity and unit cost are required"); return }
              if (!(parseFloat(lineForm.qtyOrdered) > 0)) { setErr("The quantity must be more than zero"); return }
              if (parseFloat(lineForm.unitCost) < 0) { setErr("The unit cost cannot be negative"); return }
              addLineMut.mutate({ catalogueItemId: pickedCat?.id ?? null, itemName: lineForm.itemName.trim(), supplierSku: lineForm.supplierSku || null, qtyOrdered: parseFloat(lineForm.qtyOrdered), unitCost: parseFloat(lineForm.unitCost), vatRate: parseFloat(lineForm.vatRate) || 15 })
            }} label={addLineMut.isPending ? "Adding…" : "Add Line"} loading={addLineMut.isPending} accent={ACCENT} />
          </Modal>
        )}
      </div>
    )
  }

  return (
    <div>
      {/* Toolbar */}
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 16, gap: 10, flexWrap: "wrap" }}>
        <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
          {STATUS_FILTERS.map(s => (
            <button key={s} onClick={() => setStatusFilter(s)}
              style={{ padding: "5px 12px", borderRadius: 20, fontSize: 12, cursor: "pointer", fontWeight: statusFilter === s ? 700 : 400, border: statusFilter === s ? `1.5px solid ${ACCENT}` : "1px solid var(--hf-border)", background: statusFilter === s ? "var(--hf-warning-soft-strong)" : "var(--hf-surface)", color: statusFilter === s ? ACCENT_TEXT : "var(--hf-text-muted)" }}>
              {s ? STATUS_CFG[s]?.label : "All"}
            </button>
          ))}
        </div>
        <button onClick={() => { setShowCreate(true); setErr("") }}
          style={{ display: "flex", alignItems: "center", gap: 5, padding: "8px 14px", background: ACCENT, color: "var(--hf-text-on-solid)", border: "none", borderRadius: 9, fontSize: 13, fontWeight: 600, cursor: "pointer" }}>
          <Plus size={14} /> New Order
        </button>
      </div>

      {/* PO table */}
      {isLoading
        ? <div style={{ padding: 40, textAlign: "center", color: "var(--hf-text-faint)" }}>Loading…</div>
        : pos.length === 0
          ? <div style={{ textAlign: "center", padding: "50px 0", color: "var(--hf-text-faint)" }}><Package size={36} style={{ opacity: .3, marginBottom: 10 }} /><div style={{ fontWeight: 600, color: "var(--hf-text-tertiary)" }}>No purchase orders</div></div>
          : <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, overflow: "hidden" }}>
              <table style={{ width: "100%", borderCollapse: "collapse" }}>
                <thead><tr style={{ background: "var(--hf-surface-muted)" }}>
                  {["PO #", "Supplier", "Amount", "Order Date", "Required By", "Status", ""].map(h => (
                    <th key={h} style={{ padding: "10px 14px", textAlign: "left", fontSize: 10, fontWeight: 700, color: "var(--hf-text-faint)", textTransform: "uppercase", letterSpacing: "0.05em" }}>{h}</th>
                  ))}
                </tr></thead>
                <tbody>
                  {pos.map((po, i) => {
                    const st = STATUS_CFG[po.status] ?? STATUS_CFG.DRAFT
                    return (
                      <tr key={po.id} onClick={() => setDetail(po)} style={{ borderTop: "1px solid var(--hf-border-subtle)", background: i % 2 === 0 ? "var(--hf-surface)" : "var(--hf-surface-muted)", cursor: "pointer" }}
                        onMouseEnter={e => (e.currentTarget as HTMLElement).style.background = "var(--hf-info-soft)"}
                        onMouseLeave={e => (e.currentTarget as HTMLElement).style.background = i % 2 === 0 ? "var(--hf-surface)" : "var(--hf-surface-muted)"}>
                        <td style={{ padding: "11px 14px", fontSize: 12, fontWeight: 700, color: ACCENT_TEXT }}>{po.orderNumber}</td>
                        <td style={{ padding: "11px 14px", fontSize: 13, fontWeight: 600, color: "var(--hf-text)" }}>{po.supplierName}</td>
                        <td style={{ padding: "11px 14px", fontSize: 13, fontWeight: 600 }}>{fmtR(po.totalAmount)}</td>
                        <td style={{ padding: "11px 14px", fontSize: 12, color: "var(--hf-text-muted)" }}>{fmtD(po.orderDate)}</td>
                        <td style={{ padding: "11px 14px", fontSize: 12, color: "var(--hf-text-muted)" }}>{fmtD(po.requiredByDate)}</td>
                        <td style={{ padding: "11px 14px" }}><span style={{ background: st.bg, color: st.color, fontSize: 10, fontWeight: 700, padding: "2px 8px", borderRadius: 20 }}>{st.label}</span></td>
                        <td style={{ padding: "11px 14px", fontSize: 12, color: "var(--hf-info-text)", fontWeight: 600 }}>Open →</td>
                      </tr>
                    )
                  })}
                </tbody>
              </table>
            </div>
      }

      {/* Create PO Modal */}
      {showCreate && (
        <Modal title="New Purchase Order" onClose={() => { setShowCreate(false); setErr("") }}>
          <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12 }}>
            <Field label="Supplier *" span={2}>
              <select value={poForm.supplierId} onChange={e => spf("supplierId", e.target.value)} style={inp}>
                <option value="">Select supplier…</option>
                {suppliers.map(s => <option key={s.id} value={s.id}>{s.name}</option>)}
              </select>
            </Field>
            <Field label="Deliver To">
              <select value={poForm.deliverToLocation} onChange={e => spf("deliverToLocation", e.target.value)} style={inp}>
                <option value="">Select location…</option>
                {locations.map(l => <option key={l.id} value={l.id}>{l.name} ({l.locationType})</option>)}
              </select>
            </Field>
            <Field label="Required By Date"><input type="date" value={poForm.requiredByDate} onChange={e => spf("requiredByDate", e.target.value)} style={inp} /></Field>
            <Field label="Project Reference"><input value={poForm.projectRef} onChange={e => spf("projectRef", e.target.value)} placeholder="PRJ-001" style={inp} /></Field>
            {costTargets.length > 0 && (
              <>
                <Field label="Charge to project">
                  <select aria-label="Charge to project" value={poForm.projectId} onChange={e => setPoForm(p => ({ ...p, projectId: e.target.value, projectBudgetLineId: "" }))} style={inp}>
                    <option value="">Not a project cost</option>
                    {costTargets.map(t => <option key={t.projectId} value={t.projectId}>{t.projectNumber} — {t.projectName}</option>)}
                  </select>
                </Field>
                <Field label={`Budget line${poForm.projectId ? " *" : ""}`}>
                  <select aria-label="Budget line" value={poForm.projectBudgetLineId} disabled={!poForm.projectId} onChange={e => spf("projectBudgetLineId", e.target.value)} style={inp}>
                    <option value="">{poForm.projectId ? "Choose a line" : "—"}</option>
                    {(costTargets.find(t => t.projectId === poForm.projectId)?.lines ?? []).map(l => <option key={l.id} value={l.id}>{l.label}</option>)}
                  </select>
                </Field>
              </>
            )}
            <Field label="Notes"><input value={poForm.notes} onChange={e => spf("notes", e.target.value)} style={inp} /></Field>
            <Field label="Internal Notes" span={2}><textarea value={poForm.internalNotes} onChange={e => spf("internalNotes", e.target.value)} style={{ ...inp, minHeight: 48, resize: "vertical" }} /></Field>
          </div>
          <div style={{ marginTop: 12, padding: "10px 12px", background: "var(--hf-warning-soft)", borderRadius: 8, fontSize: 12, color: "var(--hf-warning-text-deep)" }}>
            ℹ After creating the PO you can add line items before submitting for approval.
          </div>
          {err && <ErrBox msg={err} />}
          <ModalFooter onCancel={() => { setShowCreate(false); setErr("") }} onConfirm={() => {
            if (!poForm.supplierId) { setErr("Please select a supplier"); return }
            if (poForm.projectId && !poForm.projectBudgetLineId) { setErr("Choose the project's budget line"); return }
            createMut.mutate({ supplierId: poForm.supplierId, deliverToLocation: poForm.deliverToLocation || null, requiredByDate: poForm.requiredByDate || null, projectRef: poForm.projectRef || null, notes: poForm.notes || null, internalNotes: poForm.internalNotes || null, projectId: poForm.projectId || null, projectBudgetLineId: poForm.projectBudgetLineId || null })
          }} label={createMut.isPending ? "Creating…" : "Create PO"} loading={createMut.isPending} accent={ACCENT} />
        </Modal>
      )}
    </div>
  )
}

function ActionBtn({ onClick, color, bg, border, icon: Icon, children }: any) {
  return <button onClick={onClick} style={{ display: "flex", alignItems: "center", gap: 5, padding: "6px 12px", background: bg, color, border: `1px solid ${border}`, borderRadius: 8, fontSize: 12, fontWeight: 600, cursor: "pointer" }}><Icon size={13} />{children}</button>
}
