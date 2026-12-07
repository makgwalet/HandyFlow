import { KpiGrid, KpiTile, StatusPill } from "./fuelUi"
import type { CustomerAccount } from "./customerOps"
import { useState } from "react"
import { usePermissions } from "../../hooks/usePermission"
import { deepLinkId } from "./deepLinks"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import ReverseModal from "./ReverseModal"
import EvidenceModal from "./EvidenceModal"
import ExecutionModal from "./ExecutionModal"
import { ArrivalCheckDialog, PodExceptionDialog } from "./ArrivalPodDialogs"
import ReceiverSignatureField from "./ReceiverSignatureField"
import { POD_EXCEPTIONS, buildCompleteBody, unwrap as unwrapData, type PodPolicy } from "./opsPolicyOps"
import { apiClient } from "../../api/client"
import { Plus, Truck, CheckCircle, X, Download } from "lucide-react"
interface Delivery {
  id: string
  tankId: string
  customerId: string | null
  deliveryAddress: Record<string, string> | null
  fuelType: string
  litresOrdered: number
  litresDelivered: number | null
  pricePerLitre: number
  totalAmount: number
  status: "SCHEDULED" | "IN_TRANSIT" | "DELIVERED" | "CANCELLED" | "REVERSED"
  scheduledAt: string
  deliveredAt: string | null
  driverName: string | null
  vehicleReg: string | null
  receiverName: string | null
  receiverIdBadge: string | null
  receiptNumber: string | null
  signedOnBehalf: boolean
  onBehalfOf: string | null
  createdAt: string
}

interface Tank { id: string; name: string; currentLitres: number }

const STATUS_CONFIG = {
  SCHEDULED:  { color: "var(--hf-info-text)", bg: "var(--hf-info-soft)", label: "Scheduled"  },
  IN_TRANSIT: { color: "var(--hf-warning-text)", bg: "var(--hf-warning-soft)", label: "In Transit" },
  DELIVERED:  { color: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)", label: "Delivered"  },
  CANCELLED:  { color: "var(--hf-text-faint)", bg: "var(--hf-surface-muted)", label: "Cancelled"  },
  REVERSED:   { color: "var(--hf-danger-text)", bg: "var(--hf-danger-soft)", label: "Reversed"  },
}

export default function DeliveriesTab() {
  // Writes need the operations permission on the server; hide the buttons from read-only users instead of letting them hit a 403.
  const canOps = usePermissions(["FUEL_MANAGE", "FUEL_OPERATIONS_MANAGE"])
  const qc = useQueryClient()
  const [showSchedule, setShowSchedule] = useState(false)
  const [showComplete, setShowComplete] = useState<Delivery | null>(null)
  const [reversing, setReversing] = useState<Delivery | null>(null)
  const [proofFor, setProofFor] = useState<Delivery | null>(null)
  const [timelineFor, setTimelineFor] = useState<Delivery | null>(null)
  const [deepDeliveryId, setDeepDeliveryId] = useState<string | null>(() => deepLinkId(window.location.search, "delivery")) // a notification opens its delivery
  const [arrivalFor, setArrivalFor] = useState<Delivery | null>(null)
  const [podFor, setPodFor] = useState<Delivery | null>(null)
  const [filterStatus, setFilterStatus] = useState("ALL")
  const [error, setError] = useState("")

  const [scheduleForm, setScheduleForm] = useState({
    tankId: "", fuelType: "DIESEL", litresOrdered: "",
    pricePerLitre: "", scheduledAt: "", driverName: "", vehicleReg: "",
    street: "", suburb: "", city: "", postalCode: "",
  })

  const [completeForm, setCompleteForm] = useState({
    litresDelivered: "", receiverName: "", receiverIdBadge: "",
    meterReadingStart: "", meterReadingEnd: "",
    signedOnBehalf: false, onBehalfOf: "",
    signature: "", podExceptionType: "", podExceptionReason: "",
  })
  // Once the company enforces proof of delivery, an attended delivery needs the receiver's signature, or an allowed exception.
  const podPolicy = useQuery<PodPolicy>({ queryKey: ["fuel-pod-policy"], retry: false, queryFn: async () => unwrapData(await apiClient.get("/api/v1/fuel/settings/pod-policy")) })

  const { data: deliveries = [], isLoading } = useQuery({
    queryKey: ["deliveries"],
    queryFn: async () => {
      const res = await apiClient.get("/api/v1/fuel/deliveries?size=50")
      return res.data.content as Delivery[]
    },
  })

  const { data: tanks = [] } = useQuery({
    queryKey: ["tanks"],
    queryFn: async () => {
      const res = await apiClient.get("/api/v1/fuel/tanks")
      return res.data as Tank[]
    },
  })

  // Stage 1B: pick the customer account and delivery site; accounts on credit hold cannot be chosen.
  const [accountId, setAccountId] = useState("")
  const [siteId, setSiteId] = useState("")
  const { data: accounts = [] } = useQuery<CustomerAccount[]>({
    queryKey: ["fuel-customer-accounts"], enabled: showSchedule,
    queryFn: async () => { const r = await apiClient.get("/api/v1/fuel/customer-accounts"); return r.data?.data ?? r.data },
  })
  const { data: accountDetail } = useQuery<CustomerAccount>({
    queryKey: ["fuel-customer-account", accountId], enabled: showSchedule && !!accountId,
    queryFn: async () => { const r = await apiClient.get(`/api/v1/fuel/customer-accounts/${accountId}`); return r.data?.data ?? r.data },
  })

  const scheduleDelivery = useMutation({
    mutationFn: (body: any) => apiClient.post("/api/v1/fuel/deliveries", body),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["deliveries"] })
      setShowSchedule(false)
      setScheduleForm({ tankId: "", fuelType: "DIESEL", litresOrdered: "", pricePerLitre: "", scheduledAt: "", driverName: "", vehicleReg: "", street: "", suburb: "", city: "", postalCode: "" })
      setAccountId(""); setSiteId("")
      setError("")
    },
    onError: (e: any) => setError(e.response?.data?.message || "Failed to schedule delivery"),
  })

  const completeDelivery = useMutation({
    mutationFn: ({ id, body }: { id: string; body: any }) =>
      apiClient.post(`/api/v1/fuel/deliveries/${id}/complete`, body),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["deliveries"] })
      qc.invalidateQueries({ queryKey: ["tanks"] })
      setShowComplete(null)
      setCompleteForm({ litresDelivered: "", receiverName: "", receiverIdBadge: "", meterReadingStart: "", meterReadingEnd: "", signedOnBehalf: false, onBehalfOf: "", signature: "", podExceptionType: "", podExceptionReason: "" })
      setError("")
    },
    onError: (e: any) => setError(e.response?.data?.message || "Failed to complete delivery"),
  })

  // FIX (P1 backlog): dispatch and cancel both existed server-side
  // (confirmed and just wired in a prior backend fix — see
  // FuelDelivery.dispatch()/.cancel()'s own comments) with no buttons
  // anywhere in this tab. Deliveries jumped straight from SCHEDULED to
  // DELIVERED with no in-transit tracking and no way to cancel one.
  const [showDispatch, setShowDispatch] = useState<Delivery | null>(null)
  const [dispatchForm, setDispatchForm] = useState({ driverName: "", vehicleReg: "" })
  const dispatchDelivery = useMutation({
    mutationFn: ({ id, body }: { id: string; body: any }) =>
      apiClient.post(`/api/v1/fuel/deliveries/${id}/dispatch`, body),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["deliveries"] })
      setShowDispatch(null)
      setDispatchForm({ driverName: "", vehicleReg: "" })
      setError("")
    },
    onError: (e: any) => setError(e.response?.data?.message || "Failed to dispatch delivery"),
  })

  const cancelDelivery = useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/fuel/deliveries/${id}/cancel`),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["deliveries"] }),
    onError: (e: any) => setError(e.response?.data?.message || "Failed to cancel delivery"),
  })

  const downloadReceipt = async (deliveryId: string, receiptNumber: string) => {
    try {
      const res = await apiClient.get(`/api/v1/fuel/deliveries/${deliveryId}/receipt`, { responseType: "blob" })
      const url = URL.createObjectURL(new Blob([res.data], { type: "application/pdf" }))
      const a = document.createElement("a"); a.href = url; a.download = `${receiptNumber}.pdf`; a.click()
      URL.revokeObjectURL(url)
    } catch { alert("Failed to download receipt") }
  }

  const filtered = filterStatus === "ALL" ? deliveries : deliveries.filter(d => d.status === filterStatus)
  const fmtDate  = (iso: string) => new Date(iso).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" })
  const fmtR     = (n: number) => `R ${n.toLocaleString("en-ZA", { minimumFractionDigits: 2 })}`

  return (
    <div>
      <div style={{ marginBottom: 18 }}>
        <KpiGrid>
          <KpiTile label="Scheduled" tone="blue" icon={Truck} value={deliveries.filter(d => d.status === "SCHEDULED").length} hint="waiting to leave" />
          <KpiTile label="In transit" tone="amber" icon={Truck} value={deliveries.filter(d => d.status === "IN_TRANSIT").length} hint="on the road" />
          <KpiTile label="Delivered" tone="green" icon={CheckCircle} value={deliveries.filter(d => d.status === "DELIVERED").length} hint={`${deliveries.filter(d => d.status === "DELIVERED").reduce((sum, d) => sum + Number(d.litresDelivered ?? d.litresOrdered ?? 0), 0).toLocaleString("en-ZA")}\u00a0L received`} />
          <KpiTile label="Reversed / cancelled" tone="slate" icon={X} value={deliveries.filter(d => d.status === "CANCELLED" || d.status === "REVERSED").length} />
        </KpiGrid>
      </div>

      {/* Toolbar */}
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 18, flexWrap: "wrap", gap: 10 }}>
        <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
          {["ALL", "SCHEDULED", "IN_TRANSIT", "DELIVERED", "CANCELLED", "REVERSED"].map(s => (
            <button key={s} onClick={() => setFilterStatus(s)} style={{ padding: "6px 12px", borderRadius: 20, border: "1px solid", borderColor: filterStatus === s ? "var(--hf-primary)" : "var(--hf-border)", background: filterStatus === s ? "var(--hf-primary)" : "var(--hf-surface)", color: filterStatus === s ? "var(--hf-text-on-solid)" : "var(--hf-text-muted)", fontSize: 12, fontWeight: 500, cursor: "pointer" }}>
              {s === "ALL" ? "All" : STATUS_CONFIG[s as keyof typeof STATUS_CONFIG]?.label}
            </button>
          ))}
        </div>
        {canOps && (
        <button onClick={() => setShowSchedule(true)} style={btnPrimary}>
          <Plus size={15} /> Schedule Delivery
        </button>
        )}
      </div>

      {/* Delivery list */}
      {isLoading ? (
        <div style={{ textAlign: "center", padding: 40, color: "var(--hf-text-faint)" }}>Loading deliveries...</div>
      ) : filtered.length === 0 ? (
        <div style={{ textAlign: "center", padding: "60px 20px", color: "var(--hf-text-faint)" }}>
          <Truck size={40} style={{ margin: "0 auto 12px", opacity: 0.4 }} />
          <div style={{ fontWeight: 600, color: "var(--hf-text-tertiary)" }}>No deliveries found</div>
        </div>
      ) : (
        <div style={{ display: "flex", flexDirection: "column", gap: 10 }}>
          {filtered.map(d => {
            const cfg = STATUS_CONFIG[d.status]
            return (
              <div key={d.id} style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: "16px 20px" }}>
                <div style={{ display: "flex", alignItems: "flex-start", justifyContent: "space-between", flexWrap: "wrap", gap: 12 }}>
                  <div style={{ display: "flex", gap: 14, alignItems: "flex-start", flex: "1 1 320px", minWidth: 0 }}>
                    <div style={{ width: 42, height: 42, borderRadius: 10, background: cfg.bg, display: "flex", alignItems: "center", justifyContent: "center", flexShrink: 0 }}>
                      <Truck size={20} style={{ color: cfg.color }} />
                    </div>
                    <div>
                      <div style={{ display: "flex", alignItems: "center", gap: 8, marginBottom: 3, flexWrap: "wrap" }}>
                        <span style={{ fontWeight: 700, fontSize: 15, color: "var(--hf-text)" }}>{d.fuelType}</span>
                        <span style={{ color: "var(--hf-text-faint)" }}>·</span>
                        <span style={{ fontWeight: 600, color: "var(--hf-accent-text)", whiteSpace: "nowrap" }}>{d.litresOrdered.toLocaleString()} L ordered</span>
                        {d.litresDelivered && d.litresDelivered !== d.litresOrdered && (
                          <span style={{ color: "var(--hf-text-muted)", fontSize: 13 }}>({d.litresDelivered.toLocaleString()} L delivered)</span>
                        )}
                      </div>
                      <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>
                        {fmtDate(d.scheduledAt)}
                        {d.driverName && ` · Driver: ${d.driverName}`}
                        {d.vehicleReg && ` (${d.vehicleReg})`}
                      </div>
                      {d.deliveryAddress && (
                        <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginTop: 2 }}>
                          📍 {d.deliveryAddress.street}, {d.deliveryAddress.city}
                        </div>
                      )}
                      {d.receiverName && (
                        <div style={{ fontSize: 12, color: "var(--hf-text-tertiary)", marginTop: 2 }}>
                          Received by: <strong>{d.receiverName}</strong>
                          {d.signedOnBehalf && d.onBehalfOf && (
                            <span style={{ color: "var(--hf-orange-text)" }}> (on behalf of {d.onBehalfOf})</span>
                          )}
                        </div>
                      )}
                    </div>
                  </div>

                  <div style={{ display: "flex", alignItems: "center", gap: 10, flexWrap: "wrap", minWidth: 0 }}>
                    <div style={{ textAlign: "right" }}>
                      <div style={{ fontWeight: 700, color: "var(--hf-text)" }}>{fmtR(d.totalAmount)}</div>
                      {d.receiptNumber && <div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>{d.receiptNumber}</div>}
                    </div>
                    <StatusPill status={d.status} label={cfg.label} />
                    {canOps && d.status === "SCHEDULED" && (
                      <button onClick={() => { setShowDispatch(d); setError("") }} style={{ display: "flex", alignItems: "center", gap: 5, background: "var(--hf-warning-soft)", color: "var(--hf-warning-text-strong)", border: "1px solid var(--hf-warning-border)", borderRadius: 7, padding: "7px 14px", fontSize: 13, fontWeight: 500, cursor: "pointer" }}>
                        <Truck size={13} /> Mark In Transit
                      </button>
                    )}
                    {canOps && (d.status === "SCHEDULED" || d.status === "IN_TRANSIT") && (
                      <button onClick={() => { setShowComplete(d); setCompleteForm(f => ({ ...f, litresDelivered: d.litresOrdered.toString() })); setError("") }} style={{ display: "flex", alignItems: "center", gap: 5, background: "var(--hf-success-solid-strong)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 7, padding: "7px 14px", fontSize: 13, fontWeight: 500, cursor: "pointer" }}>
                        <CheckCircle size={13} /> Complete
                      </button>
                    )}
                    {canOps && (d.status === "SCHEDULED" || d.status === "IN_TRANSIT") && (
                      <button onClick={() => { if (confirm("Cancel this delivery?")) cancelDelivery.mutate(d.id) }} disabled={cancelDelivery.isPending} style={{ display: "flex", alignItems: "center", gap: 5, background: "var(--hf-danger-soft)", color: "var(--hf-danger-text)", border: "1px solid var(--hf-danger-border)", borderRadius: 7, padding: "7px 12px", fontSize: 12, fontWeight: 600, cursor: "pointer" }}>
                        <X size={13} /> Cancel
                      </button>
                    )}
                    {d.status === "DELIVERED" && d.receiptNumber && (
                      <button onClick={() => downloadReceipt(d.id, d.receiptNumber!)} style={{ display: "flex", alignItems: "center", gap: 5, background: "var(--hf-sky-soft)", color: "var(--hf-sky-text-strong)", border: "1px solid var(--hf-sky-border)", borderRadius: 7, padding: "7px 12px", fontSize: 13, cursor: "pointer" }}>
                        <Download size={13} /> Receipt
                      </button>
                    )}
                    {(d.status === "SCHEDULED" || d.status === "IN_TRANSIT") && (
                      <button onClick={() => setArrivalFor(d)} aria-label={`Arrival check for ${d.receiptNumber ?? d.fuelType + " delivery"}`} style={{ display: "flex", alignItems: "center", gap: 5, background: "var(--hf-surface)", color: "var(--hf-text)", border: "1px solid var(--hf-border)", borderRadius: 7, padding: "7px 12px", fontSize: 12, cursor: "pointer" }}>
                        Arrival check
                      </button>
                    )}
                    {(d.status === "SCHEDULED" || d.status === "IN_TRANSIT") && (
                      <button onClick={() => setPodFor(d)} aria-label={`POD exception for ${d.receiptNumber ?? d.fuelType + " delivery"}`} style={{ display: "flex", alignItems: "center", gap: 5, background: "var(--hf-surface)", color: "var(--hf-text)", border: "1px solid var(--hf-border)", borderRadius: 7, padding: "7px 12px", fontSize: 12, cursor: "pointer" }}>
                        POD exception
                      </button>
                    )}
                    {d.status !== "CANCELLED" && (
                      <button onClick={() => setTimelineFor(d)} aria-label={`Timeline for ${d.receiptNumber ?? d.fuelType + " delivery"}`} style={{ display: "flex", alignItems: "center", gap: 5, background: "var(--hf-surface)", color: "var(--hf-text)", border: "1px solid var(--hf-border)", borderRadius: 7, padding: "7px 12px", fontSize: 12, cursor: "pointer" }}>
                        Timeline
                      </button>
                    )}
                    {(d.status === "IN_TRANSIT" || d.status === "DELIVERED") && (
                      <button onClick={() => setProofFor(d)} style={{ display: "flex", alignItems: "center", gap: 5, background: "var(--hf-surface)", color: "var(--hf-text)", border: "1px solid var(--hf-border)", borderRadius: 7, padding: "7px 12px", fontSize: 12, cursor: "pointer" }}>
                        Proof of delivery
                      </button>
                    )}
                    {canOps && d.status === "DELIVERED" && (
                      <button onClick={() => setReversing(d)} style={{ display: "flex", alignItems: "center", gap: 5, background: "var(--hf-danger-soft)", color: "var(--hf-danger-text)", border: "1px solid var(--hf-danger-border)", borderRadius: 7, padding: "7px 12px", fontSize: 12, fontWeight: 600, cursor: "pointer" }}>
                        Reverse
                      </button>
                    )}
                  </div>
                </div>
              </div>
            )
          })}
        </div>
      )}

      {/* Schedule Delivery Modal */}
      {showSchedule && (
        <Modal title="Schedule Fuel Delivery" onClose={() => { setShowSchedule(false); setError("") }}>
          <div style={{ display: "flex", flexDirection: "column", gap: 14 }}>
            <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12 }}>
              <div>
                <label style={labelStyle}>Source Tank *</label>
                <select value={scheduleForm.tankId} onChange={e => setScheduleForm(f => ({ ...f, tankId: e.target.value }))} style={selectStyle}>
                  <option value="">Select tank...</option>
                  {tanks.map(t => <option key={t.id} value={t.id}>{t.name}</option>)}
                </select>
              </div>
              <div>
                <label style={labelStyle}>Fuel Type</label>
                <select value={scheduleForm.fuelType} onChange={e => setScheduleForm(f => ({ ...f, fuelType: e.target.value }))} style={selectStyle}>
                  {["DIESEL", "PETROL", "PARAFFIN", "GAS"].map(t => <option key={t}>{t}</option>)}
                </select>
              </div>
              <div>
                <label style={labelStyle}>Litres Ordered *</label>
                <input type="number" value={scheduleForm.litresOrdered} onChange={e => setScheduleForm(f => ({ ...f, litresOrdered: e.target.value }))} placeholder="2000" style={inputStyle} />
              </div>
              <div>
                <label style={labelStyle}>Price per Litre (R) *</label>
                <input type="number" value={scheduleForm.pricePerLitre} onChange={e => setScheduleForm(f => ({ ...f, pricePerLitre: e.target.value }))} placeholder="22.85" style={inputStyle} />
              </div>
              <div>
                <label style={labelStyle}>Scheduled Date *</label>
                <input type="datetime-local" value={scheduleForm.scheduledAt} onChange={e => setScheduleForm(f => ({ ...f, scheduledAt: e.target.value }))} style={inputStyle} />
              </div>
              <div>
                <label style={labelStyle}>Driver Name</label>
                <input value={scheduleForm.driverName} onChange={e => setScheduleForm(f => ({ ...f, driverName: e.target.value }))} placeholder="Moses Sithole" style={inputStyle} />
              </div>
              <div>
                <label style={labelStyle}>Vehicle Reg</label>
                <input value={scheduleForm.vehicleReg} onChange={e => setScheduleForm(f => ({ ...f, vehicleReg: e.target.value }))} placeholder="GP-45-67-JHB" style={inputStyle} />
              </div>
            </div>
            <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12 }}>
              <div>
                <label style={labelStyle}>Customer account</label>
                <select aria-label="Customer account" value={accountId} onChange={e => { setAccountId(e.target.value); setSiteId("") }} style={selectStyle}>
                  <option value="">No account (walk-in)</option>
                  {accounts.map(a => <option key={a.id} value={a.id} disabled={a.creditHold}>{a.customerName}{a.creditHold ? " (on credit hold)" : ""}</option>)}
                </select>
              </div>
              <div>
                <label style={labelStyle}>Delivery site</label>
                <select aria-label="Delivery site" value={siteId} disabled={!accountId}
                  onChange={e => {
                    setSiteId(e.target.value)
                    const s = accountDetail?.sites?.find(x => x.id === e.target.value)
                    if (s?.address) setScheduleForm(f => ({ ...f, street: s.address! }))
                  }} style={selectStyle}>
                  <option value="">Choose a site…</option>
                  {(accountDetail?.sites ?? []).map(s => <option key={s.id} value={s.id}>{s.name}</option>)}
                </select>
              </div>
            </div>
            <div style={{ borderTop: "1px solid var(--hf-border-subtle)", paddingTop: 14 }}>
              <div style={{ fontSize: 12, fontWeight: 600, color: "var(--hf-text-muted)", marginBottom: 10, letterSpacing: "0.05em" }}>DELIVERY ADDRESS</div>
              <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12 }}>
                <div><label style={labelStyle}>Street</label><input value={scheduleForm.street} onChange={e => setScheduleForm(f => ({ ...f, street: e.target.value }))} placeholder="Mine Gate 3, Shaft Road" style={inputStyle} /></div>
                <div><label style={labelStyle}>Suburb</label><input value={scheduleForm.suburb} onChange={e => setScheduleForm(f => ({ ...f, suburb: e.target.value }))} placeholder="Carletonville" style={inputStyle} /></div>
                <div><label style={labelStyle}>City</label><input value={scheduleForm.city} onChange={e => setScheduleForm(f => ({ ...f, city: e.target.value }))} placeholder="West Rand" style={inputStyle} /></div>
                <div><label style={labelStyle}>Postal Code</label><input value={scheduleForm.postalCode} onChange={e => setScheduleForm(f => ({ ...f, postalCode: e.target.value }))} placeholder="2499" style={inputStyle} /></div>
              </div>
            </div>
          </div>
          {error && <div style={{ marginTop: 10, color: "var(--hf-danger-text)", fontSize: 13 }}>{error}</div>}
          <div style={{ display: "flex", justifyContent: "flex-end", gap: 10, marginTop: 20 }}>
            <button onClick={() => { setShowSchedule(false); setError("") }} style={cancelBtn}>Cancel</button>
            <button
              onClick={() => scheduleDelivery.mutate({
                tankId: scheduleForm.tankId,
                customerId: accountDetail?.crmCustomerId ?? null,
                siteId: siteId || null,
                fuelType: scheduleForm.fuelType,
                litresOrdered: Number(scheduleForm.litresOrdered),
                pricePerLitre: Number(scheduleForm.pricePerLitre),
                scheduledAt: scheduleForm.scheduledAt ? new Date(scheduleForm.scheduledAt).toISOString() : new Date().toISOString(),
                driverName: scheduleForm.driverName || null,
                vehicleReg: scheduleForm.vehicleReg || null,
                deliveryAddress: { street: scheduleForm.street, suburb: scheduleForm.suburb, city: scheduleForm.city, postalCode: scheduleForm.postalCode },
              })}
              disabled={!scheduleForm.tankId || !scheduleForm.litresOrdered || !scheduleForm.pricePerLitre || scheduleDelivery.isPending}
              style={submitBtn}
            >
              {scheduleDelivery.isPending ? "Scheduling..." : "Schedule Delivery"}
            </button>
          </div>
        </Modal>
      )}

      {arrivalFor && <ArrivalCheckDialog deliveryId={arrivalFor.id} label={arrivalFor.receiptNumber ?? `${arrivalFor.fuelType} delivery`} onClose={() => setArrivalFor(null)} />}
      {podFor && <PodExceptionDialog deliveryId={podFor.id} label={podFor.receiptNumber ?? `${podFor.fuelType} delivery`} onClose={() => setPodFor(null)} />}
      {!timelineFor && deepDeliveryId && <ExecutionModal deliveryId={deepDeliveryId} label="Delivery" onClose={() => setDeepDeliveryId(null)} />}
      {timelineFor && <ExecutionModal deliveryId={timelineFor.id} label={timelineFor.receiptNumber ?? `${timelineFor.fuelType} delivery`} onClose={() => setTimelineFor(null)} />}
      {proofFor && <EvidenceModal deliveryId={proofFor.id} label={proofFor.receiptNumber ?? `${proofFor.fuelType} delivery`} canAdd={proofFor.status !== "CANCELLED"} onClose={() => setProofFor(null)} />}
      {reversing && (
        <ReverseModal
          title="Reverse delivery"
          summary={`This puts ${Number(reversing.litresDelivered ?? 0).toLocaleString()} L back into the tank and marks the delivery${reversing.receiptNumber ? ` (receipt ${reversing.receiptNumber})` : ""} as reversed. The original record is kept for audit.`}
          endpoint={`/api/v1/fuel/deliveries/${reversing.id}/reverse`}
          invalidate={[["deliveries"], ["tanks"]]}
          onClose={() => setReversing(null)}
        />
      )}

      {/* Complete Delivery Modal */}
      {showDispatch && (
        <Modal title={`Mark In Transit — ${showDispatch.fuelType} ${showDispatch.litresOrdered.toLocaleString()}L`} onClose={() => { setShowDispatch(null); setError("") }}>
          <div style={{ display: "flex", flexDirection: "column", gap: 14 }}>
            <div>
              <label style={labelStyle}>Driver Name *</label>
              <input value={dispatchForm.driverName} onChange={e => setDispatchForm(f => ({ ...f, driverName: e.target.value }))} placeholder="Sipho Ndlovu" style={inputStyle} />
            </div>
            <div>
              <label style={labelStyle}>Vehicle Registration *</label>
              <input value={dispatchForm.vehicleReg} onChange={e => setDispatchForm(f => ({ ...f, vehicleReg: e.target.value }))} placeholder="CA 123-456" style={inputStyle} />
            </div>
            {error && <div style={{ color: "var(--hf-danger-text)", fontSize: 13 }}>{error}</div>}
            <div style={{ display: "flex", justifyContent: "flex-end", gap: 10, marginTop: 6 }}>
              <button onClick={() => { setShowDispatch(null); setError("") }} style={{ padding: "9px 16px", background: "var(--hf-surface-sunken)", border: "none", borderRadius: 8, fontSize: 14, cursor: "pointer", color: "var(--hf-text-muted)" }}>Cancel</button>
              <button
                onClick={() => dispatchDelivery.mutate({ id: showDispatch.id, body: dispatchForm })}
                disabled={dispatchDelivery.isPending || !dispatchForm.driverName.trim() || !dispatchForm.vehicleReg.trim()}
                style={btnPrimary}>
                {dispatchDelivery.isPending ? "Saving…" : "Mark In Transit"}
              </button>
            </div>
          </div>
        </Modal>
      )}

      {showComplete && (
        <Modal title={`Complete Delivery — ${showComplete.fuelType} ${showComplete.litresOrdered.toLocaleString()}L`} onClose={() => { setShowComplete(null); setError("") }}>
          <div style={{ display: "flex", flexDirection: "column", gap: 14 }}>
            <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12 }}>
              <div>
                <label style={labelStyle}>Litres Delivered *</label>
                <input type="number" value={completeForm.litresDelivered} onChange={e => setCompleteForm(f => ({ ...f, litresDelivered: e.target.value }))} style={inputStyle} />
              </div>
              <div>
                <label style={labelStyle}>Receiver Name</label>
                <input value={completeForm.receiverName} disabled={!!completeForm.podExceptionType} onChange={e => setCompleteForm(f => ({ ...f, receiverName: e.target.value }))} placeholder="Johannes van Wyk" style={inputStyle} />
              </div>
              <div>
                <label style={labelStyle}>Receiver ID / Badge</label>
                <input value={completeForm.receiverIdBadge} onChange={e => setCompleteForm(f => ({ ...f, receiverIdBadge: e.target.value }))} placeholder="MINE-BADGE-4471" style={inputStyle} />
              </div>
              <div />
              <div>
                <label style={labelStyle}>Meter Start (L)</label>
                <input type="number" value={completeForm.meterReadingStart} onChange={e => setCompleteForm(f => ({ ...f, meterReadingStart: e.target.value }))} placeholder="12450" style={inputStyle} />
              </div>
              <div>
                <label style={labelStyle}>Meter End (L)</label>
                <input type="number" value={completeForm.meterReadingEnd} onChange={e => setCompleteForm(f => ({ ...f, meterReadingEnd: e.target.value }))} placeholder="14435" style={inputStyle} />
              </div>
            </div>

            {/* Signature, or an allowed exception when nobody can sign */}
            <div style={{ padding: "12px 14px", background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)", borderRadius: 8 }}>
              <label style={labelStyle}>Receiver's signature</label>
              <ReceiverSignatureField disabled={!!completeForm.podExceptionType} onChange={sig => setCompleteForm(f => ({ ...f, signature: sig }))} />
              <div style={{ fontSize: 11.5, color: "var(--hf-text-muted)", marginTop: 3 }}>Needed wherever the company's proof-of-delivery policy is enforced. A typed name does not replace it.</div>
              {(podPolicy.data?.allowedExceptions ?? []).length > 0 && (
                <div style={{ marginTop: 10 }}>
                  <label style={labelStyle} htmlFor="pod-ex-type">Nobody can receive or sign (exception)</label>
                  <select id="pod-ex-type" aria-label="POD exception" value={completeForm.podExceptionType} onChange={e => setCompleteForm(f => ({ ...f, podExceptionType: e.target.value, receiverName: e.target.value ? "" : f.receiverName }))} style={inputStyle}>
                    <option value="">No exception: the receiver signs</option>
                    {POD_EXCEPTIONS.filter(x => (podPolicy.data?.allowedExceptions ?? []).includes(x.code)).map(x => <option key={x.code} value={x.code}>{x.label}</option>)}
                  </select>
                  {completeForm.podExceptionType && (
                    <>
                      <label style={{ ...labelStyle, marginTop: 8 }} htmlFor="pod-ex-why">Why nobody could receive the fuel</label>
                      <textarea id="pod-ex-why" aria-label="Exception reason" rows={2} value={completeForm.podExceptionReason} onChange={e => setCompleteForm(f => ({ ...f, podExceptionReason: e.target.value }))} style={inputStyle} />
                      <div style={{ fontSize: 11.5, color: "var(--hf-text-muted)", marginTop: 3 }}>Needs a photo, location, document or signature already on the load, and the site or an approval must allow this kind of exception.</div>
                    </>
                  )}
                </div>
              )}
            </div>

            {/* On behalf toggle */}
            <div style={{ padding: "12px 14px", background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)", borderRadius: 8 }}>
              <label style={{ display: "flex", alignItems: "center", gap: 10, cursor: "pointer" }}>
                <input type="checkbox" checked={completeForm.signedOnBehalf} onChange={e => setCompleteForm(f => ({ ...f, signedOnBehalf: e.target.checked }))} style={{ width: 16, height: 16 }} />
                <span style={{ fontSize: 14, fontWeight: 500, color: "var(--hf-text-secondary)" }}>Signing on behalf of designated receiver</span>
              </label>
              {completeForm.signedOnBehalf && (
                <div style={{ marginTop: 10 }}>
                  <label style={labelStyle}>Designated Receiver Name</label>
                  <input value={completeForm.onBehalfOf} onChange={e => setCompleteForm(f => ({ ...f, onBehalfOf: e.target.value }))} placeholder="Name of person who should have signed" style={inputStyle} />
                </div>
              )}
            </div>

            <div style={{ padding: "10px 14px", background: "var(--hf-sky-soft)", border: "1px solid var(--hf-sky-border)", borderRadius: 8, fontSize: 13, color: "var(--hf-sky-text-strong)" }}>
              💡 A PDF delivery receipt (FDR-YYYY-NNNNN) will be generated automatically.
            </div>
          </div>

          {error && <div style={{ marginTop: 10, color: "var(--hf-danger-text)", fontSize: 13 }}>{error}</div>}
          <div style={{ display: "flex", justifyContent: "flex-end", gap: 10, marginTop: 20 }}>
            <button onClick={() => { setShowComplete(null); setError("") }} style={cancelBtn}>Cancel</button>
            <button
              onClick={() => completeDelivery.mutate({
                id: showComplete.id,
                body: buildCompleteBody(completeForm),
              })}
              disabled={!completeForm.litresDelivered || completeDelivery.isPending}
              style={submitBtn}
            >
              {completeDelivery.isPending ? "Completing..." : "Complete & Generate Receipt"}
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}

function Modal({ title, onClose, children }: { title: string; onClose: () => void; children: React.ReactNode }) {
  return (
    <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000 }}>
      <div style={{ background: "var(--hf-surface)", borderRadius: 14, padding: 28, width: 560, maxHeight: "85vh", overflowY: "auto", boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }}>
        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 22 }}>
          <h3 style={{ margin: 0, fontSize: 17, fontWeight: 700, color: "var(--hf-text)" }}>{title}</h3>
          <button onClick={onClose} style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-text-faint)" }}><X size={20} /></button>
        </div>
        {children}
      </div>
    </div>
  )
}

const btnPrimary: React.CSSProperties = { display: "flex", alignItems: "center", gap: 7, background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 8, padding: "9px 18px", fontSize: 14, fontWeight: 500, cursor: "pointer" }
const labelStyle: React.CSSProperties = { display: "block", fontSize: 13, fontWeight: 500, color: "var(--hf-text-secondary)", marginBottom: 5 }
const selectStyle: React.CSSProperties = { width: "100%", padding: "9px 12px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 14, background: "var(--hf-surface)" }
const inputStyle: React.CSSProperties = { width: "100%", padding: "9px 12px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 14, boxSizing: "border-box" as const }
const cancelBtn: React.CSSProperties = { padding: "9px 18px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", fontSize: 14, cursor: "pointer", color: "var(--hf-text-secondary)" }
const submitBtn: React.CSSProperties = { padding: "9px 20px", background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 8, fontSize: 14, fontWeight: 500, cursor: "pointer" }
