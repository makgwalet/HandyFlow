// src/pages/supply-chain/StockCountsTab.tsx — stock counts, the manager's review list and the investigation list.
// The server decides what a counter may see on a blind count; this screen only shows what it is sent.
import { useEffect, useMemo, useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { ClipboardCheck } from "lucide-react"
import { TH, TD, Modal, ModalFooter, ErrBox, Spinner, EmptyState, Field, inp, filterPill, fmtDate, fmtR } from "./scm.shared"
import { asList, asOne, errorText } from "./scmOps"
import { Pill, type Tone } from "./scmUi"
import {
  REASONS, countStatusText, draftsFrom, entriesFrom, lineStatusText, needsReasonOnScreen, reasonLabel, signed, uncounted, whyText,
  type CountLine, type CountSummary, type CountView, type Draft,
} from "./scmCounts"

const BASE = "/api/v1/supply-chain"
const TONE: Record<string, Tone> = { DRAFT: "info", SUBMITTED: "warn", CLOSED: "ok", CANCELLED: "neutral" }

interface Named { id: string; name: string }

export function StockCountsTab() {
  const canCount = usePermissions(["SCM_COUNT", "SCM_ADMIN"])
  const canApprove = usePermissions(["SCM_VARIANCE_APPROVE", "SCM_ADMIN"])
  const [view, setView] = useState<"counts" | "review" | "investigate">("counts")
  const [openId, setOpenId] = useState<string | null>(null)
  const [creating, setCreating] = useState(false)

  const locations = useQuery({ queryKey: ["scm-locations"], queryFn: () => apiClient.get(`${BASE}/locations`).then(asList<Named>) })
  const items = useQuery({ queryKey: ["scm-count-items"], queryFn: () => apiClient.get("/api/v1/catalogue/items").then(asList<Named>) })
  const itemName = useMemo(() => new Map((items.data ?? []).map((i) => [i.id, i.name])), [items.data])
  const locName = useMemo(() => new Map((locations.data ?? []).map((l) => [l.id, l.name])), [locations.data])

  return (
    <div style={{ padding: 20, display: "grid", gap: 14 }}>
      <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
        <button style={filterPill(view === "counts")} onClick={() => setView("counts")}>Counts</button>
        {canApprove && <button style={filterPill(view === "review")} onClick={() => setView("review")}>Waiting for a manager</button>}
        {canApprove && <button style={filterPill(view === "investigate")} onClick={() => setView("investigate")}>To investigate</button>}
        <div style={{ flex: 1 }} />
        {canCount && view === "counts" && <button style={filterPill(true)} onClick={() => setCreating(true)}>New count</button>}
      </div>
      {view === "counts" && <CountList locName={locName} onOpen={setOpenId} />}
      {view === "review" && canApprove && <ReviewList itemName={itemName} onOpen={setOpenId} />}
      {view === "investigate" && canApprove && <InvestigateList itemName={itemName} />}
      {creating && <NewCount locations={locations.data ?? []} onClose={() => setCreating(false)} onCreated={(id) => { setCreating(false); setOpenId(id) }} />}
      {openId && <CountSheet id={openId} itemName={itemName} canCount={canCount} canApprove={canApprove} onClose={() => setOpenId(null)} />}
    </div>
  )
}

// ── Counts ──────────────────────────────────────────────────────────────────────────────────────────────────────────────────────

function CountList({ locName, onOpen }: { locName: Map<string, string>; onOpen: (id: string) => void }) {
  const q = useQuery({ queryKey: ["scm-counts"], queryFn: () => apiClient.get(`${BASE}/stock-counts`).then(asList<CountSummary>) })
  if (q.isLoading) return <Spinner />
  if (q.isError) return <ErrBox msg={errorText(q.error, "Could not load counts")} />
  const rows = q.data ?? []
  if (rows.length === 0) return <EmptyState icon={ClipboardCheck} title="No counts yet" sub="A count compares what is on the shelf with what the system expects. Differences of R500 or more need a manager." />
  return (
    <div style={{ overflowX: "auto", background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12 }}>
      <table style={{ width: "100%", borderCollapse: "collapse" }}>
        <thead><tr><th style={TH}>Count</th><th style={TH}>Location</th><th style={TH}>Status</th><th style={TH}>Started</th><th style={TH}></th></tr></thead>
        <tbody>{rows.map((r) => (
          <tr key={r.id}>
            <td style={TD}>{r.countNumber}{r.blind && <span style={{ marginLeft: 6, fontSize: 11, opacity: 0.7 }}>blind</span>}</td>
            <td style={TD}>{locName.get(r.locationId) ?? ""}</td>
            <td style={TD}><Pill tone={TONE[r.status] ?? "neutral"}>{countStatusText(r.status)}</Pill></td>
            <td style={TD}>{fmtDate(r.createdAt)}</td>
            <td style={TD}><button onClick={() => onOpen(r.id)}>Open</button></td>
          </tr>))}</tbody>
      </table>
    </div>
  )
}

function NewCount({ locations, onClose, onCreated }: { locations: Named[]; onClose: () => void; onCreated: (id: string) => void }) {
  const qc = useQueryClient()
  const [locationId, setLocationId] = useState(""); const [blind, setBlind] = useState(false); const [notes, setNotes] = useState(""); const [err, setErr] = useState("")
  const create = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/stock-counts`, { locationId, blind, notes: notes || null, catalogueItemIds: null }).then(asOne<CountView>),
    onSuccess: (c) => { qc.invalidateQueries({ queryKey: ["scm-counts"] }); if (c) onCreated(c.id) },
    onError: (e) => setErr(errorText(e)),
  })
  const go = () => { if (!locationId) { setErr("Choose the location to count"); return } setErr(""); create.mutate() }
  return (
    <Modal title="New stock count" onClose={onClose}>
      <div style={{ display: "grid", gap: 12 }}>
        <Field label="Location">
          <select aria-label="Location" style={inp} value={locationId} onChange={(e) => setLocationId(e.target.value)}>
            <option value="">Choose…</option>{locations.map((l) => <option key={l.id} value={l.id}>{l.name}</option>)}
          </select>
        </Field>
        <label style={{ fontSize: 13 }}><input type="checkbox" checked={blind} onChange={(e) => setBlind(e.target.checked)} /> Blind count (the counter does not see what the system expects)</label>
        <Field label="Notes (optional)"><input aria-label="Notes" style={inp} value={notes} onChange={(e) => setNotes(e.target.value)} /></Field>
        <p style={{ fontSize: 12, opacity: 0.75, margin: 0 }}>Every stock record at the location is listed with what the system expects now. Stock that moves while you count is allowed for; only the difference is adjusted.</p>
      </div>
      {err && <ErrBox msg={err} />}
      <ModalFooter onCancel={onClose} onConfirm={go} label="Open count" loading={create.isPending} />
    </Modal>
  )
}

// ── The count sheet ─────────────────────────────────────────────────────────────────────────────────────────────────────────────

function CountSheet({ id, itemName, canCount, canApprove, onClose }: { id: string; itemName: Map<string, string>; canCount: boolean; canApprove: boolean; onClose: () => void }) {
  const qc = useQueryClient()
  const q = useQuery({ queryKey: ["scm-count", id], queryFn: () => apiClient.get(`${BASE}/stock-counts/${id}`).then(asOne<CountView>) })
  const c = q.data
  const [drafts, setDrafts] = useState<Record<string, Draft>>({})
  const [err, setErr] = useState(""); const [note, setNote] = useState<Record<string, string>>({})
  useEffect(() => { if (c) setDrafts(draftsFrom(c.lines)) }, [c?.id, c?.status, c?.lines.length]) // eslint-disable-line react-hooks/exhaustive-deps

  const refresh = (view?: CountView) => {
    if (view) qc.setQueryData(["scm-count", id], view)
    qc.invalidateQueries({ queryKey: ["scm-counts"] }); qc.invalidateQueries({ queryKey: ["scm-count-review"] }); qc.invalidateQueries({ queryKey: ["scm-count-investigate"] })
  }
  const send = useMutation({
    mutationFn: async (kind: "save" | "submit" | "cancel") => {
      if (kind === "save" || kind === "submit") {
        const { entries, problem } = entriesFrom(drafts)
        if (problem) throw new Error(problem)
        if (entries.length > 0) await apiClient.put(`${BASE}/stock-counts/${id}/counts`, { entries })
      }
      if (kind === "submit") return apiClient.post(`${BASE}/stock-counts/${id}/submit`).then(asOne<CountView>)
      if (kind === "cancel") return apiClient.post(`${BASE}/stock-counts/${id}/cancel`).then(asOne<CountView>)
      return apiClient.get(`${BASE}/stock-counts/${id}`).then(asOne<CountView>)
    },
    onSuccess: (v) => { setErr(""); refresh(v) },
    onError: (e) => { setErr(errorText(e)); qc.invalidateQueries({ queryKey: ["scm-count", id] }) },
  })
  const review = useMutation({
    mutationFn: ({ line, kind }: { line: CountLine; kind: "approve" | "reject" }) =>
      apiClient.post(`${BASE}/stock-counts/lines/${line.id}/${kind}`, { note: note[line.id] ?? "" }).then(asOne<CountView>),
    onSuccess: (v) => { setErr(""); refresh(v) },
    onError: (e) => setErr(errorText(e)),
  })

  if (q.isLoading || !c) return <Modal title="Stock count" onClose={onClose} wide>{q.isError ? <ErrBox msg={errorText(q.error, "Could not load the count")} /> : <Spinner />}</Modal>
  const draft = c.status === "DRAFT"
  const hidden = c.expectedHidden
  const missing = uncounted(c.lines, drafts)

  return (
    <Modal title={<>{c.countNumber} <Pill tone={TONE[c.status] ?? "neutral"}>{countStatusText(c.status)}</Pill>{c.blind && <span style={{ marginLeft: 8, fontSize: 11, opacity: 0.7 }}>blind count</span>}</>} onClose={onClose} wide>
      <div style={{ overflowX: "auto" }}>
        <table style={{ width: "100%", borderCollapse: "collapse" }}>
          <thead><tr>
            <th style={TH}>Item</th>
            {!hidden && <th style={{ ...TH, textAlign: "right" }}>Expected</th>}
            <th style={{ ...TH, textAlign: "right" }}>Counted</th>
            {!hidden && <><th style={{ ...TH, textAlign: "right" }}>Difference</th><th style={{ ...TH, textAlign: "right" }}>Value</th><th style={TH}>Reason</th></>}
            <th style={TH}>{hidden ? "" : "Status"}</th>
          </tr></thead>
          <tbody>{c.lines.map((l) => {
            const d = drafts[l.id] ?? { counted: "", reason: "" }
            const askReason = draft && needsReasonOnScreen(l, d.counted, hidden)
            return (
              <tr key={l.id}>
                <td style={TD}>{itemName.get(l.catalogueItemId) ?? l.catalogueItemId}</td>
                {!hidden && <td style={{ ...TD, textAlign: "right" }}>{l.expectedQty}</td>}
                <td style={{ ...TD, textAlign: "right" }}>
                  {draft && canCount
                    ? <input aria-label={`Counted ${itemName.get(l.catalogueItemId) ?? ""}`} inputMode="decimal" style={{ ...inp, width: 90, textAlign: "right" }} value={d.counted}
                        onChange={(e) => setDrafts({ ...drafts, [l.id]: { ...d, counted: e.target.value } })} />
                    : l.countedQty}
                </td>
                {!hidden && <>
                  <td style={{ ...TD, textAlign: "right" }}>{signed(l.varianceQty)}</td>
                  <td style={{ ...TD, textAlign: "right" }}>{l.varianceAmount == null ? "" : fmtR(l.varianceAmount)}</td>
                  <td style={TD}>
                    {askReason
                      ? <select aria-label={`Reason ${itemName.get(l.catalogueItemId) ?? ""}`} style={inp} value={d.reason} onChange={(e) => setDrafts({ ...drafts, [l.id]: { ...d, reason: e.target.value } })}>
                          <option value="">Choose…</option>{REASONS.map((r) => <option key={r.code} value={r.code}>{r.label}</option>)}
                        </select>
                      : reasonLabel(l.reasonCode)}
                  </td>
                </>}
                <td style={TD}>
                  {!hidden && lineStatusText(l.status)}
                  {!hidden && l.reviewReasons && <div style={{ fontSize: 11, opacity: 0.8 }}>{whyText(l.reviewReasons)}</div>}
                  {l.reviewNote && <div style={{ fontSize: 11, opacity: 0.8 }}>{l.reviewedByName}: {l.reviewNote}</div>}
                  {canApprove && l.status === "NEEDS_REVIEW" && (
                    <div style={{ display: "grid", gap: 4, marginTop: 4 }}>
                      <input aria-label="Note" placeholder="Note (needed to reject)" style={inp} value={note[l.id] ?? ""} onChange={(e) => setNote({ ...note, [l.id]: e.target.value })} />
                      <div style={{ display: "flex", gap: 6 }}>
                        <button disabled={review.isPending} onClick={() => review.mutate({ line: l, kind: "approve" })}>Approve</button>
                        <button disabled={review.isPending} onClick={() => review.mutate({ line: l, kind: "reject" })}>Reject</button>
                      </div>
                    </div>)}
                </td>
              </tr>)
          })}</tbody>
        </table>
      </div>
      {draft && missing > 0 && <p style={{ fontSize: 12, opacity: 0.8 }}>{missing} item(s) not counted yet. Every item must be counted before you can submit.</p>}
      {!draft && c.status === "SUBMITTED" && <p style={{ fontSize: 12 }}>Differences marked "Needs a manager" change no stock until a manager other than the counter approves them.</p>}
      {err && <ErrBox msg={err} />}
      {draft && canCount ? (
        <div style={{ display: "flex", justifyContent: "flex-end", gap: 10, marginTop: 16 }}>
          <button disabled={send.isPending} onClick={() => send.mutate("cancel")}>Cancel count</button>
          <button disabled={send.isPending} onClick={() => send.mutate("save")}>Save</button>
          <button disabled={send.isPending || missing > 0} onClick={() => send.mutate("submit")}>Submit</button>
        </div>
      ) : <ModalFooter onCancel={onClose} onConfirm={onClose} label="Close" />}
    </Modal>
  )
}

// ── Manager lists ───────────────────────────────────────────────────────────────────────────────────────────────────────────────

function ReviewList({ itemName, onOpen }: { itemName: Map<string, string>; onOpen: (id: string) => void }) {
  const q = useQuery({ queryKey: ["scm-count-review"], queryFn: () => apiClient.get(`${BASE}/stock-counts/review`).then(asList<CountLine>) })
  return <LineTable q={q} itemName={itemName} empty="Nothing is waiting for a manager." onOpen={onOpen} />
}

function InvestigateList({ itemName }: { itemName: Map<string, string> }) {
  const q = useQuery({ queryKey: ["scm-count-investigate"], queryFn: () => apiClient.get(`${BASE}/stock-counts/investigate`).then(asList<CountLine>) })
  return <LineTable q={q} itemName={itemName} empty="No rejected differences are waiting to be investigated. Count the item again to clear it." />
}

function LineTable({ q, itemName, empty, onOpen }: { q: { isLoading: boolean; isError: boolean; error: unknown; data?: CountLine[] }; itemName: Map<string, string>; empty: string; onOpen?: (id: string) => void }) {
  if (q.isLoading) return <Spinner />
  if (q.isError) return <ErrBox msg={errorText(q.error, "Could not load the list")} />
  const rows = q.data ?? []
  if (rows.length === 0) return <EmptyState icon={ClipboardCheck} title="All clear" sub={empty} />
  return (
    <div style={{ overflowX: "auto", background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12 }}>
      <table style={{ width: "100%", borderCollapse: "collapse" }}>
        <thead><tr><th style={TH}>Item</th><th style={{ ...TH, textAlign: "right" }}>Expected</th><th style={{ ...TH, textAlign: "right" }}>Counted</th><th style={{ ...TH, textAlign: "right" }}>Difference</th><th style={{ ...TH, textAlign: "right" }}>Value</th><th style={TH}>Why</th><th style={TH}>Note</th>{onOpen && <th style={TH}></th>}</tr></thead>
        <tbody>{rows.map((l) => (
          <tr key={l.id}>
            <td style={TD}>{itemName.get(l.catalogueItemId) ?? l.catalogueItemId}</td>
            <td style={{ ...TD, textAlign: "right" }}>{l.expectedQty}</td><td style={{ ...TD, textAlign: "right" }}>{l.countedQty}</td>
            <td style={{ ...TD, textAlign: "right" }}>{signed(l.varianceQty)}</td>
            <td style={{ ...TD, textAlign: "right" }}>{l.varianceAmount == null ? "" : fmtR(l.varianceAmount)}</td>
            <td style={TD}>{whyText(l.reviewReasons)}{l.reasonCode ? ` (${reasonLabel(l.reasonCode)})` : ""}</td>
            <td style={TD}>{l.reviewNote ?? ""}</td>
            {onOpen && <td style={TD}><button onClick={() => onOpen(l.countId)}>Open count</button></td>}
          </tr>))}</tbody>
      </table>
    </div>
  )
}
