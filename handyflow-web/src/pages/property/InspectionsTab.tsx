// Inspection reports: room by room, with photos, a move-in comparison on move-out, and a signature that locks the report.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { inspectionApi, reportPaths, STANDARD_ROOMS, COND_LABEL, TYPE_LABEL, type Cond, type ItemIn, type ReportView, type ReportRow } from "../../api/propertyInspections.api"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { downloadFile } from "../agriculture/agDownload"
import { money, day, parseAmount } from "./format"
import PhotoStrip from "./PhotoStrip"
import { Btn, Pill, Banner, Empty, Field, Table, th, td, inp } from "./ui"

const unwrapList = (r: any) => { const p = r.data?.data ?? r.data; const x = p?.content ?? p ?? []; return Array.isArray(x) ? x : [] }
const nowLocal = () => { const d = new Date(); d.setMinutes(d.getMinutes() - d.getTimezoneOffset()); return d.toISOString().slice(0, 16) }
const TONE: Record<Cond, "ok" | "warn" | "bad" | undefined> = { GOOD: "ok", FAIR: "warn", POOR: "bad", DAMAGED: "bad", NA: undefined }

export default function InspectionsTab() {
  const [unit, setUnit] = useState<any | null>(null)
  const [open, setOpen] = useState<string | null>(null)
  const units = useQuery<any[]>({ queryKey: ["units-all"], queryFn: async () => unwrapList(await apiClient.get("/api/v1/property/units?size=200")) })
  if (unit && open) return <Editor unit={unit} id={open} onBack={() => setOpen(null)} />
  return (
    <div style={{ display: "flex", gap: 16, flexWrap: "wrap" }}>
      <div style={{ width: 240, flexShrink: 0 }}>
        <div style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-text-faint)", textTransform: "uppercase", marginBottom: 8 }}>Unit</div>
        {(units.data ?? []).map(u => (
          <button key={u.id} onClick={() => setUnit(u)} style={{ display: "block", width: "100%", textAlign: "left", padding: "9px 12px", marginBottom: 5, borderRadius: 8, cursor: "pointer",
            border: `1px solid ${unit?.id === u.id ? "var(--hf-primary)" : "var(--hf-border)"}`, background: unit?.id === u.id ? "var(--hf-info-soft)" : "var(--hf-surface)" }}>
            <b style={{ fontSize: 13 }}>Unit {u.unitNumber}</b> <span style={{ fontSize: 11, color: "var(--hf-text-muted)" }}>{u.status}</span></button>))}
        {(units.data ?? []).length === 0 && <Empty>{units.isLoading ? "Loading…" : "No units."}</Empty>}
      </div>
      <div style={{ flex: 1, minWidth: 280 }}>{unit ? <Reports unit={unit} onOpen={setOpen} /> : <Empty>Choose a unit to see its inspection reports.</Empty>}</div>
    </div>
  )
}

function Reports({ unit, onOpen }: { unit: any; onOpen: (id: string) => void }) {
  const qc = useQueryClient()
  const can = usePermission("PROPERTY_LEASE")
  const [adding, setAdding] = useState(false)
  const q = useQuery<ReportRow[]>({ queryKey: ["inspection-reports", unit.id], queryFn: () => inspectionApi.list(unit.id) })
  return (
    <div>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 10 }}>
        <b>Unit {unit.unitNumber} · inspection reports</b>
        {can && <Btn onClick={() => setAdding(true)}>New report</Btn>}
      </div>
      {adding && <NewReport unit={unit} onCancel={() => setAdding(false)} onCreated={id => { setAdding(false); qc.invalidateQueries({ queryKey: ["inspection-reports"] }); onOpen(id) }} />}
      {(q.data ?? []).length === 0 ? <Empty>{q.isLoading ? "Loading…" : "No reports yet."}</Empty> : (
        <Table><thead><tr><th style={th}>Date</th><th style={th}>Type</th><th style={th}>Report</th><th style={th}>Lines</th><th style={th}>Photos</th><th style={th} /></tr></thead>
          <tbody>{(q.data ?? []).map(r => (
            <tr key={r.id}><td style={td}>{day(r.inspectedAt)}</td><td style={td}>{TYPE_LABEL[r.type] ?? r.type}</td>
              <td style={td}>{r.status === "SIGNED" ? <><Pill tone="ok">Signed</Pill> {r.number}</> : r.status === "DRAFT" ? <Pill tone="warn">Draft</Pill> : <Pill>Old record</Pill>}</td>
              <td style={td}>{r.items}</td><td style={td}>{r.photos}</td>
              <td style={td}>{r.status !== "LEGACY" && <Btn kind="ghost" onClick={() => onOpen(r.id)}>{r.status === "DRAFT" && can ? "Continue" : "Open"}</Btn>}</td></tr>))}</tbody></Table>)}
    </div>
  )
}

function NewReport({ unit, onCancel, onCreated }: { unit: any; onCancel: () => void; onCreated: (id: string) => void }) {
  const [type, setType] = useState("MOVE_IN"); const [lease, setLease] = useState(""); const [at, setAt] = useState(nowLocal()); const [by, setBy] = useState("")
  const leases = useQuery<any[]>({ queryKey: ["leases-of-unit", unit.id], queryFn: async () => (unwrapList(await apiClient.get("/api/v1/property/leases?size=100")) as any[]).filter(l => l.unitId === unit.id) })
  const needLease = type === "MOVE_IN" || type === "MOVE_OUT"
  const create = useMutation({
    mutationFn: () => inspectionApi.create(unit.id, { type, leaseId: lease || undefined, inspectedAt: at + ":00", inspectedBy: by.trim() || undefined }),
    onSuccess: r => onCreated(r.id), onError: e => toast.error(errorMessage(e, "Could not start the report.")),
  })
  return (
    <div style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 14, marginBottom: 12 }}>
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap" }}>
        <Field label="Kind of inspection"><select style={inp} value={type} onChange={e => setType(e.target.value)}>{Object.entries(TYPE_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select></Field>
        <Field label={needLease ? "Lease" : "Lease (if any)"}><select style={inp} value={lease} onChange={e => setLease(e.target.value)}><option value="">{needLease ? "Choose…" : "None"}</option>
          {(leases.data ?? []).map(l => <option key={l.id} value={l.id}>{l.lesseeName} · {l.status}</option>)}</select></Field>
        <Field label="Date and time"><input style={inp} type="datetime-local" value={at} onChange={e => setAt(e.target.value)} /></Field>
        <Field label="Inspected by"><input style={inp} value={by} onChange={e => setBy(e.target.value)} /></Field>
      </div>
      <div style={{ display: "flex", gap: 8, justifyContent: "flex-end" }}><Btn kind="ghost" onClick={onCancel}>Cancel</Btn><Btn disabled={create.isPending || !at || (needLease && !lease)} onClick={() => create.mutate()}>Start report</Btn></div>
    </div>
  )
}

interface Line extends ItemIn { key: string; before?: Cond | null; worse?: boolean }

function Editor({ unit, id, onBack }: { unit: any; id: string; onBack: () => void }) {
  const qc = useQueryClient()
  const can = usePermission("PROPERTY_LEASE")
  const q = useQuery<ReportView>({ queryKey: ["inspection-report", id], queryFn: () => inspectionApi.get(unit.id, id) })
  if (!q.data) return <div><Btn kind="ghost" onClick={onBack}>Back</Btn><Empty>{q.isLoading ? "Loading…" : "Could not load the report."}</Empty></div>
  return <EditorBody key={q.data.status + q.data.items.length} unit={unit} r={q.data} can={can} onBack={onBack} refresh={() => { qc.invalidateQueries({ queryKey: ["inspection-report", id] }); qc.invalidateQueries({ queryKey: ["inspection-reports"] }) }} />
}

function EditorBody({ unit, r, can, onBack, refresh }: { unit: any; r: ReportView; can: boolean; onBack: () => void; refresh: () => void }) {
  const draft = r.status === "DRAFT" && can
  const [lines, setLines] = useState<Line[]>(() => r.items.map(i => ({ id: i.id, key: i.id, room: i.room, item: i.item, condition: i.condition, notes: i.notes ?? "", estCost: i.estCost, before: i.moveInCondition, worse: i.worse })))
  const [d, setD] = useState({ tenantPresent: r.tenantPresent, tenantRep: r.tenantRep ?? "", agentName: r.agentName ?? r.inspectedBy ?? "", electricity: r.electricity ?? "", water: r.water ?? "", keys: r.keysHanded == null ? "" : String(r.keysHanded), notes: r.notes ?? "" })
  const [sign, setSign] = useState(false); const [tenantName, setTenantName] = useState(r.lessee ?? "")
  const [dirty, setDirty] = useState(false)
  const body = () => ({ tenantPresent: d.tenantPresent, tenantRep: d.tenantRep, agentName: d.agentName, electricity: d.electricity, water: d.water, keysHanded: d.keys === "" ? null : Number(d.keys), notes: d.notes,
    items: lines.map(l => ({ id: l.id, room: l.room, item: l.item, condition: l.condition, notes: l.notes, estCost: l.estCost ?? null })) })
  const save = useMutation({ mutationFn: () => inspectionApi.save(unit.id, r.id, body()), onSuccess: () => { toast.success("Saved."); setDirty(false); refresh() }, onError: e => toast.error(errorMessage(e, "Could not save.")) })
  const doSign = useMutation({
    mutationFn: async () => { await inspectionApi.save(unit.id, r.id, body()); return inspectionApi.sign(unit.id, r.id, { tenantPresent: d.tenantPresent === true, tenantName: tenantName.trim() || undefined, agentName: d.agentName.trim() }) },
    onSuccess: s => { toast.success(`Signed as ${s.number}.`); setSign(false); refresh() }, onError: e => toast.error(errorMessage(e, "Could not sign.")),
  })
  const remove = useMutation({ mutationFn: () => inspectionApi.remove(unit.id, r.id), onSuccess: () => { refresh(); onBack() }, onError: e => toast.error(errorMessage(e, "Could not delete.")) })
  const move = (fn: (l: Line[]) => Line[]) => { setLines(fn); setDirty(true) }
  const upd = (key: string, patch: Partial<Line>) => move(ls => ls.map(l => l.key === key ? { ...l, ...patch } : l))
  const addRoom = (name: string, items: string[]) => move(ls => [...ls, ...items.map(it => ({ key: `${name}-${it}-${Math.random()}`, room: name, item: it, condition: "GOOD" as Cond, notes: "", estCost: null }))])
  const fromMoveIn = useMutation({
    mutationFn: async () => {
      const all = await inspectionApi.list(unit.id)
      const mi = all.find(x => x.type === "MOVE_IN" && x.status === "SIGNED")
      if (!mi) throw new Error("There is no signed move-in report for this unit.")
      return inspectionApi.get(unit.id, mi.id)
    },
    onSuccess: mi => move(ls => [...ls, ...mi.items.map(i => ({ key: `mi-${i.id}`, room: i.room, item: i.item, condition: i.condition, notes: "", estCost: null }))]),
    onError: e => toast.error(errorMessage(e, "Could not copy the move-in lines.")),
  })
  const rooms = Array.from(new Set(lines.map(l => l.room)))
  const worse = lines.filter(l => l.worse).length
  const compare = r.type === "MOVE_OUT" && !!r.moveInNumber
  const cost = lines.filter(l => compare ? l.worse : l.condition === "POOR" || l.condition === "DAMAGED").reduce((s, l) => s + (l.estCost ?? 0), 0)
  const canSign = !!d.agentName.trim() && lines.length > 0 && (d.tenantPresent !== true || !!tenantName.trim()) && d.tenantPresent !== null
  return (
    <div>
      <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap", marginBottom: 10 }}>
        <Btn kind="ghost" onClick={onBack}>Back</Btn>
        <b>{TYPE_LABEL[r.type]} · Unit {unit.unitNumber} · {day(r.inspectedAt)}</b>
        {r.status === "SIGNED" ? <Pill tone="ok">Signed {r.number}</Pill> : <Pill tone="warn">Draft</Pill>}
        <span style={{ flex: 1 }} />
        <Btn kind="ghost" onClick={() => downloadFile(reportPaths.pdf(unit.id, r.id), {}, "Inspection report.pdf")}>PDF</Btn>
      </div>
      {compare && <Banner tone="info">Compared with the move-in report {r.moveInNumber}. Lines marked "worse" count towards the cost.</Banner>}
      {r.type === "MOVE_OUT" && !r.moveInNumber && <Banner tone="warn">There is no signed move-in report for this lease, so nothing can be compared.</Banner>}
      {r.status === "SIGNED" && <Banner tone="info">This report is signed and locked.</Banner>}

      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", margin: "10px 0" }}>
        <Field label="Inspected by (landlord or agent)"><input style={inp} disabled={!draft} value={d.agentName} onChange={e => { setD({ ...d, agentName: e.target.value }); setDirty(true) }} /></Field>
        <Field label="Tenant present?"><select style={inp} disabled={!draft} value={d.tenantPresent == null ? "" : d.tenantPresent ? "Y" : "N"} onChange={e => { setD({ ...d, tenantPresent: e.target.value === "" ? null : e.target.value === "Y" }); setDirty(true) }}>
          <option value="">Choose…</option><option value="Y">Yes</option><option value="N">No</option></select></Field>
        <Field label="Electricity reading"><input style={inp} disabled={!draft} value={d.electricity} onChange={e => { setD({ ...d, electricity: e.target.value }); setDirty(true) }} /></Field>
        <Field label="Water reading"><input style={inp} disabled={!draft} value={d.water} onChange={e => { setD({ ...d, water: e.target.value }); setDirty(true) }} /></Field>
        <Field label="Keys handed over"><input style={inp} disabled={!draft} inputMode="numeric" value={d.keys} onChange={e => { setD({ ...d, keys: e.target.value }); setDirty(true) }} /></Field>
      </div>

      {draft && <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginBottom: 10 }}>
        <span style={{ fontSize: 12, alignSelf: "center" }}>Add a room:</span>
        {Object.entries(STANDARD_ROOMS).map(([n, it]) => <Btn key={n} kind="ghost" onClick={() => addRoom(n, it)}>{n}</Btn>)}
        <Btn kind="ghost" onClick={() => addRoom("New room", ["Walls", "Floor"])}>Other room</Btn>
        {r.type === "MOVE_OUT" && <Btn kind="ghost" disabled={fromMoveIn.isPending} onClick={() => fromMoveIn.mutate()}>Copy lines from move-in</Btn>}
      </div>}

      {lines.length === 0 ? <Empty>No lines yet. Add a room above.</Empty> : rooms.map(room => (
        <div key={room} style={{ marginBottom: 14 }}>
          <div style={{ fontWeight: 700, fontSize: 13, margin: "6px 0" }}>{draft ? <input aria-label={`Room name ${room}`} style={{ ...inp, maxWidth: 220 }} value={room} onChange={e => move(ls => ls.map(l => l.room === room ? { ...l, room: e.target.value } : l))} /> : room}</div>
          <Table><tbody>{lines.filter(l => l.room === room).map(l => (
            <tr key={l.key}>
              <td style={td}>{draft ? <input aria-label="Item" style={inp} value={l.item} onChange={e => upd(l.key, { item: e.target.value })} /> : l.item}</td>
              {compare && <td style={td}>{l.before ? COND_LABEL[l.before] : "—"}</td>}
              <td style={td}>{draft ? <select aria-label="Condition" style={inp} value={l.condition} onChange={e => upd(l.key, { condition: e.target.value as Cond })}>{(Object.keys(COND_LABEL) as Cond[]).map(c => <option key={c} value={c}>{COND_LABEL[c]}</option>)}</select>
                : <Pill tone={TONE[l.condition]}>{COND_LABEL[l.condition]}</Pill>}{l.worse && <Pill tone="bad">worse</Pill>}</td>
              <td style={td}>{draft ? <input aria-label="Notes" style={inp} value={l.notes ?? ""} onChange={e => upd(l.key, { notes: e.target.value })} /> : l.notes}</td>
              <td style={{ ...td, width: 90 }}>{draft ? <input aria-label="Cost" style={inp} inputMode="decimal" placeholder="R" defaultValue={l.estCost ?? ""} onBlur={e => upd(l.key, { estCost: e.target.value.trim() === "" ? null : parseAmount(e.target.value) })} /> : (l.estCost ? money(l.estCost) : "")}</td>
              <td style={{ ...td, width: 150 }}>{l.id
                ? <PhotoStrip listPath={reportPaths.photos(unit.id, r.id)} canAdd={draft} canDelete={draft} max={60} extra={{ itemId: l.id, room: l.room }} label="Photo" onlyItem={l.id} />
                : <span style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>Save to add photos</span>}</td>
              <td style={td}>{draft && <Btn kind="ghost" onClick={() => move(ls => ls.filter(x => x.key !== l.key))}>Remove</Btn>}</td>
            </tr>))}</tbody></Table>
        </div>))}
      {draft && lines.length > 0 && <Btn kind="ghost" onClick={() => addRoom(rooms[rooms.length - 1], ["New item"])}>Add a line to {rooms[rooms.length - 1]}</Btn>}

      <h4 style={{ margin: "16px 0 6px" }}>All photos on this report</h4>
      <PhotoStrip listPath={reportPaths.photos(unit.id, r.id)} canAdd={draft} canDelete={draft} max={60} label="Photo" />

      <div style={{ display: "flex", gap: 14, flexWrap: "wrap", margin: "14px 0", fontSize: 13 }}>
        <span>{lines.length} lines</span>{compare && <span>{worse} worse than at move-in</span>}<span>Estimated cost: <b>{money(cost)}</b></span>
      </div>
      {draft && <div style={{ display: "flex", gap: 8 }}>
        <Btn disabled={save.isPending || !dirty} onClick={() => save.mutate()}>Save</Btn>
        <Btn kind="ghost" disabled={lines.length === 0} onClick={() => setSign(true)}>Sign and lock</Btn>
        <Btn kind="ghost" onClick={() => { if (window.confirm("Delete this draft and its photos?")) remove.mutate() }}>Delete draft</Btn>
      </div>}
      {sign && <div style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 14, marginTop: 12 }}>
        <Banner tone="warn">Signing locks the report. Nothing can be changed after this. The report gets its number.</Banner>
        <div style={{ display: "flex", gap: 10, flexWrap: "wrap" }}>
          <Field label="Landlord or agent name"><input aria-label="Agent name" style={inp} value={d.agentName} onChange={e => setD({ ...d, agentName: e.target.value })} /></Field>
          {d.tenantPresent === true && <Field label="Tenant name (they agree in person)"><input aria-label="Tenant name" style={inp} value={tenantName} onChange={e => setTenantName(e.target.value)} /></Field>}
        </div>
        {d.tenantPresent === null && <Banner tone="bad">Say whether the tenant was present.</Banner>}
        {d.tenantPresent === false && <p style={{ fontSize: 12 }}>The tenant did not attend. Give them a copy of the PDF.</p>}
        <div style={{ display: "flex", gap: 8 }}><Btn kind="ghost" onClick={() => setSign(false)}>Cancel</Btn><Btn disabled={!canSign || doSign.isPending} onClick={() => doSign.mutate()}>Sign</Btn></div>
      </div>}
    </div>
  )
}
