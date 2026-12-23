// src/pages/warehousing/WhseLabelsTab.tsx
//
// Labels: location, item and pallet licence plate labels as ZPL text (for Zebra-type printers). The text is shown to copy or download;
// nothing is sent to a printer from here. Issuing a plate records a new number; the other labels change nothing.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { WHSE_PLATE_ISSUE, WHSE_PLATE_VOID } from "./whsePermissions"
import { btnGhost, btnPrimary, card, Chip, ErrorLine, inputStyle, labelStyle, ReasonModal, today } from "./whseUi"
import { PlateContents } from "./PlateContents"
import { copiesProblem, idsProblem, issueProblem, PLATE_STATUS, sizeBody, zplFileName, MAX_LABELS } from "./labels.logic"

interface Warehouse { id: string; code: string; name: string; active: boolean }
interface Client { id: string; tradingName: string }
interface Location { id: string; code: string; zone?: string | null; description?: string | null; active: boolean }
interface Item { id: string; sku: string; description: string }
export interface Plate { id: string; plateNumber: string; warehouseId: string; warehouseCode: string; status: "ISSUED" | "VOIDED"; voidReason: string | null; issuedAt: string; voidedAt: string | null }
interface Labels { labels: number; zpl: string }

const BASE = "/api/v1/warehousing"
const LBL = `${BASE}/labels`

function SizeFields({ w, h, d, set }: { w: string; h: string; d: string; set: (k: "w" | "h" | "d", v: string) => void }) {
  return (
    <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
      <div><label style={labelStyle} htmlFor="lb-w">Width (mm)</label><input id="lb-w" inputMode="numeric" placeholder="default" style={{ ...inputStyle, width: 90 }} value={w} onChange={e => set("w", e.target.value)} /></div>
      <div><label style={labelStyle} htmlFor="lb-h">Height (mm)</label><input id="lb-h" inputMode="numeric" placeholder="default" style={{ ...inputStyle, width: 90 }} value={h} onChange={e => set("h", e.target.value)} /></div>
      <div><label style={labelStyle} htmlFor="lb-d">Dots per mm</label>
        <select id="lb-d" style={inputStyle} value={d} onChange={e => set("d", e.target.value)}><option value="">8 (default)</option><option value="6">6</option><option value="8">8</option><option value="12">12</option></select></div>
    </div>
  )
}

function useSize() {
  const [s, setS] = useState({ w: "", h: "", d: "" })
  return { ...s, set: (k: "w" | "h" | "d", v: string) => setS({ ...s, [k]: v }), parsed: sizeBody(s.w, s.h, s.d) }
}

/** The label text, with copy and download. Nothing here sends anything to a printer. */
function Output({ result, kind }: { result: Labels | null; kind: string }) {
  const [copied, setCopied] = useState(false)
  if (!result) return null
  const copy = async () => { try { await navigator.clipboard.writeText(result.zpl); setCopied(true) } catch { setCopied(false) } }
  const download = () => {
    const url = URL.createObjectURL(new Blob([result.zpl], { type: "text/plain" }))
    const a = document.createElement("a"); a.href = url; a.download = zplFileName(kind, today()); a.click(); URL.revokeObjectURL(url)
  }
  return (
    <div style={{ ...card, padding: 12, marginTop: 12 }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 8, flexWrap: "wrap", marginBottom: 8 }}>
        <p style={{ fontSize: 13, fontWeight: 700, margin: 0 }}>{result.labels} label{result.labels === 1 ? "" : "s"} ready</p>
        <div style={{ display: "flex", gap: 8 }}>
          <button style={btnGhost} onClick={copy}>{copied ? "Copied" : "Copy text"}</button>
          <button style={btnPrimary} onClick={download}>Download .zpl</button>
        </div>
      </div>
      <textarea aria-label="Label text" readOnly style={{ ...inputStyle, width: "100%", minHeight: 140, fontFamily: "monospace", fontSize: 11.5 }} value={result.zpl} />
      <p style={{ fontSize: 11.5, color: "var(--hf-text-faint)", margin: "6px 0 0" }}>Send this text to your label printer yourself. Nothing is printed from here.</p>
    </div>
  )
}

function Checks<T extends { id: string }>({ rows, picked, setPicked, render, empty }: { rows: T[]; picked: string[]; setPicked: (v: string[]) => void; render: (r: T) => React.ReactNode; empty: string }) {
  if (rows.length === 0) return <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>{empty}</p>
  const toggle = (id: string) => setPicked(picked.includes(id) ? picked.filter(x => x !== id) : [...picked, id])
  return (
    <div style={{ ...card, maxHeight: 280, overflow: "auto" }}>
      {rows.map(r => (
        <label key={r.id} style={{ display: "flex", gap: 8, alignItems: "center", padding: "6px 12px", fontSize: 12.5, borderTop: "1px solid var(--hf-border-subtle)" }}>
          <input type="checkbox" checked={picked.includes(r.id)} onChange={() => toggle(r.id)} />{render(r)}
        </label>))}
    </div>
  )
}

function LocationLabels() {
  const [wh, setWh] = useState("")
  const [picked, setPicked] = useState<string[]>([])
  const size = useSize()
  const [result, setResult] = useState<Labels | null>(null)
  const { data: warehouses = [] } = useQuery<Warehouse[]>({ queryKey: ["whse-warehouses"], queryFn: async () => (await apiClient.get(`${BASE}/warehouses`)).data })
  const { data: locations = [] } = useQuery<Location[]>({ queryKey: ["whse-locations", wh], enabled: !!wh, queryFn: async () => (await apiClient.get(`${BASE}/locations?warehouseId=${wh}`)).data })
  const rows = locations.filter(l => l.active)
  const problem = idsProblem(picked.length) ?? size.parsed.problem
  const make = useMutation({ mutationFn: async () => (await apiClient.post(`${LBL}/locations`, { ids: picked, size: size.parsed.body })).data as Labels, onSuccess: setResult })
  return (
    <div>
      <label style={labelStyle} htmlFor="ll-wh">Warehouse</label>
      <select id="ll-wh" style={{ ...inputStyle, marginBottom: 10 }} value={wh} onChange={e => { setWh(e.target.value); setPicked([]); setResult(null) }}>
        <option value="">Choose…</option>{warehouses.filter(w => w.active).map(w => <option key={w.id} value={w.id}>{w.code} · {w.name}</option>)}</select>
      {wh && (
        <>
          <div style={{ display: "flex", gap: 8, marginBottom: 6 }}>
            <button style={btnGhost} onClick={() => setPicked(rows.slice(0, MAX_LABELS).map(r => r.id))}>Choose all</button>
            <button style={btnGhost} onClick={() => setPicked([])}>Clear</button>
          </div>
          <Checks rows={rows} picked={picked} setPicked={setPicked} empty="This warehouse has no active locations." render={l => <><strong>{l.code}</strong><span style={{ color: "var(--hf-text-muted)" }}>{[l.zone, l.description].filter(Boolean).join(" · ")}</span></>} />
          <div style={{ margin: "12px 0" }}><SizeFields w={size.w} h={size.h} d={size.d} set={size.set} /></div>
          <button style={btnPrimary} disabled={problem != null || make.isPending} title={problem ?? undefined} onClick={() => make.mutate()}>{make.isPending ? "Making…" : "Make labels"}</button>
          <p style={{ fontSize: 11.5, color: "var(--hf-text-faint)", margin: "6px 0 0" }}>Default size 100 × 50 mm.</p>
        </>)}
      <ErrorLine error={make.error} fallback="Could not make the labels" />
      <Output result={result} kind="locations" />
    </div>
  )
}

function ItemLabels() {
  const [client, setClient] = useState("")
  const [picked, setPicked] = useState<string[]>([])
  const [copies, setCopies] = useState("1")
  const size = useSize()
  const [result, setResult] = useState<Labels | null>(null)
  const { data: clients = [] } = useQuery<Client[]>({ queryKey: ["whse-clients"], queryFn: async () => (await apiClient.get(`${BASE}/clients`)).data })
  const { data: items = [] } = useQuery<Item[]>({ queryKey: ["whse-items", client], enabled: !!client, queryFn: async () => (await apiClient.get(`${BASE}/clients/${client}/items`)).data })
  const problem = idsProblem(picked.length) ?? copiesProblem(copies) ?? size.parsed.problem
  const make = useMutation({ mutationFn: async () => (await apiClient.post(`${LBL}/items`, { ids: picked, copies: Number(copies), size: size.parsed.body })).data as Labels, onSuccess: setResult })
  return (
    <div>
      <label style={labelStyle} htmlFor="il-client">Client</label>
      <select id="il-client" style={{ ...inputStyle, marginBottom: 10 }} value={client} onChange={e => { setClient(e.target.value); setPicked([]); setResult(null) }}>
        <option value="">Choose…</option>{clients.map(c => <option key={c.id} value={c.id}>{c.tradingName}</option>)}</select>
      {client && (
        <>
          <Checks rows={items} picked={picked} setPicked={setPicked} empty="This client has no items." render={i => <><strong>{i.sku}</strong><span style={{ color: "var(--hf-text-muted)" }}>{i.description}</span></>} />
          <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end", margin: "12px 0" }}>
            <div><label style={labelStyle} htmlFor="il-copies">Copies of each</label><input id="il-copies" inputMode="numeric" style={{ ...inputStyle, width: 80 }} value={copies} onChange={e => setCopies(e.target.value)} /></div>
            <SizeFields w={size.w} h={size.h} d={size.d} set={size.set} />
          </div>
          <button style={btnPrimary} disabled={problem != null || make.isPending} title={problem ?? undefined} onClick={() => make.mutate()}>{make.isPending ? "Making…" : "Make labels"}</button>
          <p style={{ fontSize: 11.5, color: "var(--hf-text-faint)", margin: "6px 0 0" }}>Default size 100 × 50 mm. The item's barcode is printed, or its SKU when it has none.</p>
        </>)}
      <ErrorLine error={make.error} fallback="Could not make the labels" />
      <Output result={result} kind="items" />
    </div>
  )
}

function PlateLabels() {
  const qc = useQueryClient()
  const canIssue = usePermissions(WHSE_PLATE_ISSUE)
  const canVoid = usePermissions(WHSE_PLATE_VOID)
  const [wh, setWh] = useState("")
  const [count, setCount] = useState("10")
  const [picked, setPicked] = useState<string[]>([])
  const [voiding, setVoiding] = useState<Plate | null>(null)
  const [viewing, setViewing] = useState<string | null>(null)
  const size = useSize()
  const [result, setResult] = useState<Labels | null>(null)
  const { data: warehouses = [] } = useQuery<Warehouse[]>({ queryKey: ["whse-warehouses"], queryFn: async () => (await apiClient.get(`${BASE}/warehouses`)).data })
  const { data: plates = [] } = useQuery<Plate[]>({ queryKey: ["whse-plates"], queryFn: async () => (await apiClient.get(`${LBL}/plates`)).data })
  const refresh = () => qc.invalidateQueries({ queryKey: ["whse-plates"] })
  const issue = useMutation({
    mutationFn: async () => (await apiClient.post(`${LBL}/plates/issue`, { warehouseId: wh, count: Number(count), size: size.parsed.body })).data as { plates: Plate[]; zpl: string },
    onSuccess: r => { setResult({ labels: r.plates.length, zpl: r.zpl }); refresh() },
  })
  const reprint = useMutation({ mutationFn: async () => (await apiClient.post(`${LBL}/plates/reprint`, { ids: picked, size: size.parsed.body })).data as Labels, onSuccess: setResult })
  const doVoid = useMutation({
    mutationFn: async (reason: string) => apiClient.post(`${LBL}/plates/${voiding!.id}/void`, { reason }),
    onSuccess: () => { setPicked(p => p.filter(x => x !== voiding!.id)); setVoiding(null); refresh() },
  })
  const issued = plates.filter(p => p.status === "ISSUED")
  const issueBlock = issueProblem(wh, count) ?? size.parsed.problem
  const reprintBlock = idsProblem(picked.length) ?? size.parsed.problem
  return (
    <div>
      {canIssue && (
        <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end", marginBottom: 10 }}>
          <div><label style={labelStyle} htmlFor="pl-wh">Warehouse</label>
            <select id="pl-wh" style={inputStyle} value={wh} onChange={e => setWh(e.target.value)}><option value="">Choose…</option>{warehouses.filter(w => w.active).map(w => <option key={w.id} value={w.id}>{w.code} · {w.name}</option>)}</select></div>
          <div><label style={labelStyle} htmlFor="pl-count">How many</label><input id="pl-count" inputMode="numeric" style={{ ...inputStyle, width: 80 }} value={count} onChange={e => setCount(e.target.value)} /></div>
          <button style={btnPrimary} disabled={issueBlock != null || issue.isPending} title={issueBlock ?? undefined} onClick={() => issue.mutate()}>{issue.isPending ? "Issuing…" : "Issue new plates"}</button>
        </div>)}
      <div style={{ marginBottom: 10 }}><SizeFields w={size.w} h={size.h} d={size.d} set={size.set} /></div>
      <p style={{ fontSize: 11.5, color: "var(--hf-text-faint)", margin: "0 0 10px" }}>Default size 100 × 150 mm. Plate numbers are never reused. Use Stock on a plate to record what is on it; that does not move stock.</p>
      <ErrorLine error={issue.error} fallback="Could not issue the plates" />
      <Output result={result} kind="plates" />
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", margin: "14px 0 6px" }}>
        <p style={{ fontSize: 13, fontWeight: 700, margin: 0 }}>Plates issued</p>
        <button style={btnGhost} disabled={reprintBlock != null || reprint.isPending} title={reprintBlock ?? undefined} onClick={() => reprint.mutate()}>{reprint.isPending ? "Making…" : "Print chosen again"}</button>
      </div>
      <ErrorLine error={reprint.error} fallback="Could not print the plates again" />
      {plates.length === 0
        ? <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>No plates have been issued yet.</p>
        : (
          <div style={{ ...card, overflowX: "auto" }}>
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12.5 }}>
              <thead><tr style={{ textAlign: "left", color: "var(--hf-text-faint)" }}>{["", "Plate", "Warehouse", "Status", "Issued", ""].map((h, i) => <th key={i} style={{ padding: "8px 12px", fontWeight: 600 }}>{h}</th>)}</tr></thead>
              <tbody>{plates.map(p => { const st = PLATE_STATUS[p.status]; return (
                <tr key={p.id} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
                  <td style={{ padding: "6px 12px" }}>{p.status === "ISSUED" && <input type="checkbox" aria-label={`Choose ${p.plateNumber}`} checked={picked.includes(p.id)} onChange={() => setPicked(picked.includes(p.id) ? picked.filter(x => x !== p.id) : [...picked, p.id])} />}</td>
                  <td style={{ padding: "6px 12px", fontWeight: 600 }}>{p.plateNumber}</td>
                  <td style={{ padding: "6px 12px" }}>{p.warehouseCode}</td>
                  <td style={{ padding: "6px 12px" }}><Chip bg={st.bg} fg={st.fg}>{st.label}</Chip>{p.voidReason && <span style={{ color: "var(--hf-text-faint)", marginLeft: 6 }}>{p.voidReason}</span>}</td>
                  <td style={{ padding: "6px 12px" }}>{p.issuedAt.slice(0, 10)}</td>
                  <td style={{ padding: "6px 12px", whiteSpace: "nowrap" }}>
                    {p.status === "ISSUED" && <button style={{ ...btnGhost, padding: "4px 10px", marginRight: 6 }} aria-label={`Stock on ${p.plateNumber}`} onClick={() => setViewing(p.id)}>Stock</button>}
                    {p.status === "ISSUED" && canVoid && <button style={{ ...btnGhost, padding: "4px 10px" }} onClick={() => setVoiding(p)}>Void</button>}</td>
                </tr>) })}</tbody>
            </table>
          </div>)}
      {issued.length > 0 && <p style={{ fontSize: 11.5, color: "var(--hf-text-faint)", margin: "6px 0 0" }}>The list shows the newest 500 plates.</p>}
      {viewing && <PlateContents plateId={viewing} onClose={() => setViewing(null)} />}
      {voiding && (
        <ReasonModal title={`Void ${voiding.plateNumber}`} intro="Use this when a plate was printed by mistake. The number is never used again." confirmLabel="Void plate"
          pending={doVoid.isPending} error={doVoid.error} onConfirm={r => doVoid.mutate(r)} onClose={() => setVoiding(null)} />)}
    </div>
  )
}

const VIEWS = [["locations", "Locations"], ["items", "Items"], ["plates", "Pallet plates"]] as const

export default function WhseLabelsTab() {
  const [view, setView] = useState<(typeof VIEWS)[number][0]>("locations")
  return (
    <div>
      <div role="tablist" style={{ display: "flex", gap: 8, marginBottom: 14 }}>
        {VIEWS.map(([k, label]) => (
          <button key={k} role="tab" aria-selected={view === k} style={view === k ? btnPrimary : btnGhost} onClick={() => setView(k)}>{label}</button>))}
      </div>
      {view === "locations" && <LocationLabels />}
      {view === "items" && <ItemLabels />}
      {view === "plates" && <PlateLabels />}
    </div>
  )
}
