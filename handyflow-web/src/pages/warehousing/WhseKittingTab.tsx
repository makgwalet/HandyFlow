// src/pages/warehousing/WhseKittingTab.tsx
//
// Kitting: a recipe says which components go into one kit; a build takes exactly those components from good stock in one warehouse and adds the kits.
import { Fragment, useMemo, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { WHSE_KIT_BUILD, WHSE_KIT_RECIPE, WHSE_KIT_UNBUILD } from "./whsePermissions"
import { btnGhost, btnPrimary, card, Chip, ErrorLine, fmtQty, inputStyle, labelStyle, Modal } from "./whseUi"
import { buildPicks, kitsProblem, matchProblem, needed, picked, recipeProblem, shareOf, unbuildProblem, unkitsProblem, usedGroups, type StockPosition } from "./kitting.logic"
import { parseQty } from "./receiving"

export interface RecipeLine { componentItemId: string; sku: string; description: string; qtyPerKit: number }
export interface Recipe { id: string; clientId: string; clientName: string; kitItemId: string; kitSku: string; kitDescription: string; active: boolean; lines: RecipeLine[] }
export interface BuildLine { componentItemId: string; sku: string; lotId: string | null; lotNumber: string | null; locationId: string; locationCode: string; qtyUsed: number }
export interface Build { id: string; number: string; recipeId: string; clientId: string; clientName: string; kitItemId: string; kitSku: string; qtyKits: number; kitLocationId: string
  kitLocationCode: string; notes: string | null; builtAt: string; lines: BuildLine[]; qtyUnbuilt?: number }
export interface Unbuild { id: string; number: string; buildNumber: string; kitSku: string; qtyKits: number; fromLocationCode: string; notes: string | null; doneAt: string
  lines: { componentItemId: string; sku: string; lotNumber: string | null; locationCode: string; qtyReturned: number }[] }
interface Client { id: string; tradingName: string }
interface Item { id: string; sku: string; description: string; serialTracked?: boolean; lotTracked?: boolean }
interface Warehouse { id: string; code: string; name: string; active: boolean }
interface Location { id: string; code: string; active: boolean }

const BASE = "/api/v1/warehousing"
const day = (s: string) => s.slice(0, 10)

function RecipeForm({ onDone, onClose }: { onDone: () => void; onClose: () => void }) {
  const [clientId, setClientId] = useState("")
  const [kitItemId, setKitItemId] = useState("")
  const [lines, setLines] = useState([{ itemId: "", qty: "" }])
  const { data: clients = [] } = useQuery<Client[]>({ queryKey: ["whse-clients"], queryFn: async () => (await apiClient.get(`${BASE}/clients`)).data })
  const { data: items = [] } = useQuery<Item[]>({ queryKey: ["whse-items", clientId], enabled: !!clientId, queryFn: async () => (await apiClient.get(`${BASE}/clients/${clientId}/items`)).data })
  const kitChoices = items.filter(i => !i.serialTracked && !i.lotTracked)
  const compChoices = items.filter(i => !i.serialTracked)
  const problem = !clientId ? "Choose a client." : recipeProblem(kitItemId, lines)
  const save = useMutation({
    mutationFn: async () => apiClient.put(`${BASE}/kitting/recipes`, { clientId, kitItemId,
      lines: lines.filter(l => l.itemId).map(l => ({ componentItemId: l.itemId, qtyPerKit: parseQty(l.qty) })) }),
    onSuccess: () => { onDone(); onClose() },
  })
  const set = (i: number, patch: Partial<{ itemId: string; qty: string }>) => setLines(lines.map((l, k) => (k === i ? { ...l, ...patch } : l)))
  return (
    <Modal title="Kit recipe" onClose={onClose} width={620}>
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", marginBottom: 12 }}>
        <div><label style={labelStyle} htmlFor="kr-client">Client</label>
          <select id="kr-client" style={inputStyle} value={clientId} onChange={e => { setClientId(e.target.value); setKitItemId(""); setLines([{ itemId: "", qty: "" }]) }}>
            <option value="">Choose…</option>{clients.map(c => <option key={c.id} value={c.id}>{c.tradingName}</option>)}</select></div>
        <div><label style={labelStyle} htmlFor="kr-kit">Kit item (what is sold)</label>
          <select id="kr-kit" style={inputStyle} value={kitItemId} disabled={!clientId} onChange={e => setKitItemId(e.target.value)}>
            <option value="">Choose…</option>{kitChoices.map(i => <option key={i.id} value={i.id}>{i.sku} · {i.description}</option>)}</select></div>
      </div>
      <p style={{ fontSize: 12.5, fontWeight: 700, margin: "0 0 6px" }}>Components in one kit</p>
      {lines.map((l, i) => (
        <div key={i} style={{ display: "flex", gap: 8, alignItems: "center", marginBottom: 6 }}>
          <select aria-label={`Component ${i + 1}`} style={inputStyle} value={l.itemId} disabled={!clientId} onChange={e => set(i, { itemId: e.target.value })}>
            <option value="">Choose…</option>{compChoices.filter(c => c.id !== kitItemId).map(c => <option key={c.id} value={c.id}>{c.sku} · {c.description}</option>)}</select>
          <input aria-label={`Quantity ${i + 1}`} inputMode="decimal" style={{ ...inputStyle, width: 80 }} value={l.qty} onChange={e => set(i, { qty: e.target.value })} />
          {lines.length > 1 && <button style={btnGhost} aria-label={`Remove component ${i + 1}`} onClick={() => setLines(lines.filter((_, k) => k !== i))}>Remove</button>}
        </div>))}
      <button style={btnGhost} onClick={() => setLines([...lines, { itemId: "", qty: "" }])}>Add a component</button>
      <p style={{ fontSize: 11.5, color: "var(--hf-text-faint)", margin: "8px 0" }}>Saving again for the same kit item replaces its components. Kits already built are not changed. Serial-tracked and lot-tracked items cannot be the kit yet.</p>
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8 }}>
        <button style={btnGhost} onClick={onClose}>Close</button>
        <button style={btnPrimary} disabled={problem != null || save.isPending} title={problem ?? undefined} onClick={() => save.mutate()}>{save.isPending ? "Saving…" : "Save recipe"}</button>
      </div>
      <ErrorLine error={save.error} fallback="Could not save the recipe" />
    </Modal>
  )
}

function BuildForm({ recipe, onDone, onClose }: { recipe: Recipe; onDone: () => void; onClose: () => void }) {
  const [kitsText, setKitsText] = useState("1")
  const [warehouseId, setWarehouseId] = useState("")
  const [kitLoc, setKitLoc] = useState("")
  const [notes, setNotes] = useState("")
  const [typed, setTyped] = useState<Record<string, string>>({})
  const { data: warehouses = [] } = useQuery<Warehouse[]>({ queryKey: ["whse-warehouses"], queryFn: async () => (await apiClient.get(`${BASE}/warehouses`)).data })
  const { data: locations = [] } = useQuery<Location[]>({ queryKey: ["whse-locations", warehouseId], enabled: !!warehouseId, queryFn: async () => (await apiClient.get(`${BASE}/locations?warehouseId=${warehouseId}`)).data })
  const { data: stock = [] } = useQuery<{ itemId: string; locationId: string; available: number; status: string; lotId: string | null }[]>({ queryKey: ["whse-client-inventory", recipe.clientId],
    queryFn: async () => (await apiClient.get(`${BASE}/clients/${recipe.clientId}/inventory`)).data })
  const { data: lots = [] } = useQuery<{ id: string; lotNumber: string; blocked: boolean }[]>({ queryKey: ["whse-lots", recipe.clientId], queryFn: async () => (await apiClient.get(`${BASE}/lots?clientId=${recipe.clientId}`)).data })

  const positions: StockPosition[] = useMemo(() => {
    const loc = new Map(locations.filter(l => l.active).map(l => [l.id, l.code]))
    const sku = new Map(recipe.lines.map(l => [l.componentItemId, l.sku]))
    const lot = new Map(lots.map(l => [l.id, l]))
    return stock.filter(s => s.status === "AVAILABLE" && s.available > 0 && loc.has(s.locationId) && sku.has(s.itemId) && !(s.lotId && lot.get(s.lotId)?.blocked))
      .map(s => ({ key: `${s.itemId}|${s.lotId ?? ""}|${s.locationId}`, itemId: s.itemId, sku: sku.get(s.itemId)!, lotId: s.lotId, lotNumber: s.lotId ? lot.get(s.lotId)?.lotNumber ?? null : null,
        locationId: s.locationId, locationCode: loc.get(s.locationId)!, available: s.available }))
      .sort((a, b) => a.sku.localeCompare(b.sku) || a.locationCode.localeCompare(b.locationCode))
  }, [stock, locations, lots, recipe])

  const kitsErr = kitsProblem(kitsText)
  const kits = kitsErr ? 0 : Number(kitsText.replace(",", "."))
  const built = buildPicks(positions, typed)
  const need = kitsErr ? {} : needed(recipe.lines.map(l => ({ componentItemId: l.componentItemId, sku: l.sku, qtyPerKit: l.qtyPerKit })), kits)
  const got = picked(built.picks)
  const problem = kitsErr ?? (!warehouseId ? "Choose the warehouse." : !kitLoc ? "Choose where the finished kits go." : built.problem
    ?? matchProblem(recipe.lines.map(l => ({ componentItemId: l.componentItemId, sku: l.sku, qtyPerKit: l.qtyPerKit })), kits, built.picks))
  const save = useMutation({
    mutationFn: async () => apiClient.post(`${BASE}/kitting/builds`, { recipeId: recipe.id, kits, kitLocationId: kitLoc, notes: notes.trim() || null, picks: built.picks }),
    onSuccess: () => { onDone(); onClose() },
  })
  return (
    <Modal title={`Build ${recipe.kitSku}`} onClose={onClose} width={760}>
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", marginBottom: 12 }}>
        <div><label style={labelStyle} htmlFor="kb-kits">Kits to build</label><input id="kb-kits" inputMode="numeric" style={{ ...inputStyle, width: 90 }} value={kitsText} onChange={e => setKitsText(e.target.value)} /></div>
        <div><label style={labelStyle} htmlFor="kb-wh">Warehouse</label>
          <select id="kb-wh" style={inputStyle} value={warehouseId} onChange={e => { setWarehouseId(e.target.value); setKitLoc(""); setTyped({}) }}>
            <option value="">Choose…</option>{warehouses.filter(w => w.active).map(w => <option key={w.id} value={w.id}>{w.code} · {w.name}</option>)}</select></div>
        <div><label style={labelStyle} htmlFor="kb-loc">Finished kits go to</label>
          <select id="kb-loc" style={inputStyle} value={kitLoc} disabled={!warehouseId} onChange={e => setKitLoc(e.target.value)}>
            <option value="">Choose…</option>{locations.filter(l => l.active).map(l => <option key={l.id} value={l.id}>{l.code}</option>)}</select></div>
      </div>
      <div style={{ marginBottom: 10 }}>
        {recipe.lines.map(l => {
          const n = need[l.componentItemId] ?? 0, g = got[l.componentItemId] ?? 0
          return <p key={l.componentItemId} style={{ fontSize: 12.5, margin: "2px 0", color: g === n && n > 0 ? "var(--hf-success-text-strong)" : "var(--hf-text-secondary)" }}>{l.sku}: {fmtQty(n)} needed · {fmtQty(g)} picked</p>
        })}
      </div>
      {warehouseId && (positions.length === 0
        ? <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>There is no good, unallocated stock of these components in this warehouse.</p>
        : (
          <div style={{ ...card, maxHeight: 260, overflow: "auto", marginBottom: 12 }}>
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12.5 }}>
              <thead><tr style={{ textAlign: "left", color: "var(--hf-text-faint)" }}>{["Component", "Lot", "Location", "Available", "Use"].map(h => <th key={h} style={{ padding: "8px 12px", fontWeight: 600 }}>{h}</th>)}</tr></thead>
              <tbody>{positions.map(p => (
                <tr key={p.key} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
                  <td style={{ padding: "6px 12px" }}>{p.sku}</td><td style={{ padding: "6px 12px" }}>{p.lotNumber ?? "–"}</td><td style={{ padding: "6px 12px" }}>{p.locationCode}</td>
                  <td style={{ padding: "6px 12px" }}>{fmtQty(p.available)}</td>
                  <td style={{ padding: "6px 12px" }}><input aria-label={`Use ${p.sku} from ${p.locationCode}`} inputMode="decimal" style={{ ...inputStyle, width: 90 }} value={typed[p.key] ?? ""} onChange={e => setTyped({ ...typed, [p.key]: e.target.value })} /></td>
                </tr>))}</tbody>
            </table>
          </div>))}
      <label style={labelStyle} htmlFor="kb-notes">Notes (optional)</label>
      <textarea id="kb-notes" style={{ ...inputStyle, width: "100%", minHeight: 44 }} maxLength={1000} value={notes} onChange={e => setNotes(e.target.value)} />
      <p style={{ fontSize: 11.5, color: "var(--hf-text-faint)", margin: "8px 0" }}>The components leave their locations and the kits arrive now. A finished build cannot be changed.</p>
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8 }}>
        <button style={btnGhost} onClick={onClose}>Close</button>
        <button style={btnPrimary} disabled={problem != null || save.isPending} title={problem ?? undefined} onClick={() => save.mutate()}>{save.isPending ? "Building…" : "Build kits"}</button>
      </div>
      <ErrorLine error={save.error} fallback="Could not build the kits" />
    </Modal>
  )
}

function UnbuildForm({ build, onDone, onClose }: { build: Build; onDone: () => void; onClose: () => void }) {
  const built = build.qtyKits, already = build.qtyUnbuilt ?? 0
  const [kitsText, setKitsText] = useState(String(Math.max(built - already, 0)))
  const [warehouseId, setWarehouseId] = useState("")
  const [fromLoc, setFromLoc] = useState("")
  const [where, setWhere] = useState<Record<string, string>>({})
  const [notes, setNotes] = useState("")
  const { data: warehouses = [] } = useQuery<Warehouse[]>({ queryKey: ["whse-warehouses"], queryFn: async () => (await apiClient.get(`${BASE}/warehouses`)).data })
  const { data: locations = [] } = useQuery<Location[]>({ queryKey: ["whse-locations", warehouseId], enabled: !!warehouseId, queryFn: async () => (await apiClient.get(`${BASE}/locations?warehouseId=${warehouseId}`)).data })
  const groups = usedGroups(build.lines)
  const kitsErr = unkitsProblem(kitsText, built, already)
  const kits = kitsErr ? 0 : Number(kitsText.replace(",", "."))
  const problem = kitsErr ?? (!warehouseId ? "Choose the warehouse." : !fromLoc ? "Choose where the kits are taken from." : unbuildProblem(groups, where, built, kits))
  const save = useMutation({
    mutationFn: async () => apiClient.post(`${BASE}/kitting/builds/${build.id}/unbuild`, { kits, fromLocationId: fromLoc, notes: notes.trim() || null,
      returns: groups.map(g => ({ componentItemId: g.componentItemId, lotId: g.lotId, locationId: where[g.key] })) }),
    onSuccess: () => { onDone(); onClose() },
  })
  const active = locations.filter(l => l.active)
  return (
    <Modal title={`Take apart ${build.number}`} onClose={onClose} width={700}>
      <p style={{ fontSize: 12.5, color: "var(--hf-text-muted)", margin: "0 0 10px" }}>{build.kitSku}: {fmtQty(built)} built, {fmtQty(already)} already taken apart.</p>
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", marginBottom: 12 }}>
        <div><label style={labelStyle} htmlFor="ub-kits">Kits to take apart</label><input id="ub-kits" inputMode="numeric" style={{ ...inputStyle, width: 90 }} value={kitsText} onChange={e => setKitsText(e.target.value)} /></div>
        <div><label style={labelStyle} htmlFor="ub-wh">Warehouse</label>
          <select id="ub-wh" style={inputStyle} value={warehouseId} onChange={e => { setWarehouseId(e.target.value); setFromLoc(""); setWhere({}) }}>
            <option value="">Choose…</option>{warehouses.filter(w => w.active).map(w => <option key={w.id} value={w.id}>{w.code} · {w.name}</option>)}</select></div>
        <div><label style={labelStyle} htmlFor="ub-from">Kits are taken from</label>
          <select id="ub-from" style={inputStyle} value={fromLoc} disabled={!warehouseId} onChange={e => setFromLoc(e.target.value)}>
            <option value="">Choose…</option>{active.map(l => <option key={l.id} value={l.id}>{l.code}</option>)}</select></div>
      </div>
      <div style={{ ...card, marginBottom: 12, overflowX: "auto" }}>
        <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12.5 }}>
          <thead><tr style={{ textAlign: "left", color: "var(--hf-text-faint)" }}>{["Component", "Lot", "Comes back", "Goes to"].map(h => <th key={h} style={{ padding: "8px 12px", fontWeight: 600 }}>{h}</th>)}</tr></thead>
          <tbody>{groups.map(g => { const back = kitsErr ? null : shareOf(g.used, built, kits); return (
            <tr key={g.key} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
              <td style={{ padding: "6px 12px" }}>{g.sku}</td><td style={{ padding: "6px 12px" }}>{g.lotNumber ?? "–"}</td>
              <td style={{ padding: "6px 12px" }}>{back == null ? "–" : fmtQty(back)}</td>
              <td style={{ padding: "6px 12px" }}><select aria-label={`Return ${g.sku}${g.lotNumber ? ` lot ${g.lotNumber}` : ""} to`} style={inputStyle} value={where[g.key] ?? ""} disabled={!warehouseId}
                onChange={e => setWhere({ ...where, [g.key]: e.target.value })}><option value="">Choose…</option>{active.map(l => <option key={l.id} value={l.id}>{l.code}</option>)}</select></td>
            </tr>) })}</tbody>
        </table>
      </div>
      <label style={labelStyle} htmlFor="ub-notes">Notes (optional)</label>
      <textarea id="ub-notes" style={{ ...inputStyle, width: "100%", minHeight: 44 }} maxLength={1000} value={notes} onChange={e => setNotes(e.target.value)} />
      <p style={{ fontSize: 11.5, color: "var(--hf-text-faint)", margin: "8px 0" }}>The kits leave now and the components come back as good stock, each in its own lot. The original build is not changed.</p>
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8 }}>
        <button style={btnGhost} onClick={onClose}>Close</button>
        <button style={btnPrimary} disabled={problem != null || save.isPending} title={problem ?? undefined} onClick={() => save.mutate()}>{save.isPending ? "Working…" : "Take apart"}</button>
      </div>
      <ErrorLine error={save.error} fallback="Could not take the kits apart" />
    </Modal>
  )
}

export default function WhseKittingTab() {
  const qc = useQueryClient()
  const canRecipe = usePermissions(WHSE_KIT_RECIPE)
  const canBuild = usePermissions(WHSE_KIT_BUILD)
  const canUnbuild = usePermissions(WHSE_KIT_UNBUILD)
  const [unbuilding, setUnbuilding] = useState<Build | null>(null)
  const [editing, setEditing] = useState(false)
  const [building, setBuilding] = useState<Recipe | null>(null)
  const [openBuild, setOpenBuild] = useState<string | null>(null)
  const { data: recipes = [], isLoading } = useQuery<Recipe[]>({ queryKey: ["whse-kit-recipes"], queryFn: async () => (await apiClient.get(`${BASE}/kitting/recipes`)).data })
  const { data: builds = [] } = useQuery<Build[]>({ queryKey: ["whse-kit-builds"], queryFn: async () => (await apiClient.get(`${BASE}/kitting/builds`)).data })
  const { data: unbuilds = [] } = useQuery<Unbuild[]>({ queryKey: ["whse-kit-unbuilds"], queryFn: async () => (await apiClient.get(`${BASE}/kitting/unbuilds`)).data })
  const refresh = () => { qc.invalidateQueries({ queryKey: ["whse-kit-unbuilds"] }); qc.invalidateQueries({ queryKey: ["whse-kit-recipes"] }); qc.invalidateQueries({ queryKey: ["whse-kit-builds"] }); qc.invalidateQueries({ queryKey: ["whse-client-inventory"] }) }
  const toggle = useMutation({ mutationFn: async (r: Recipe) => apiClient.post(`${BASE}/kitting/recipes/${r.id}/active`, { active: !r.active }), onSuccess: refresh })
  return (
    <div>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 12, gap: 8, flexWrap: "wrap" }}>
        <p style={{ fontSize: 13, color: "var(--hf-text-faint)", margin: 0 }}>{recipes.length} recipe{recipes.length === 1 ? "" : "s"}</p>
        {canRecipe && <button style={btnPrimary} onClick={() => setEditing(true)}>New recipe</button>}
      </div>
      <ErrorLine error={toggle.error} fallback="That could not be done" />
      {isLoading ? <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Loading…</p> : recipes.length === 0
        ? <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>No kit recipes yet. A recipe says which components go into one kit.</p>
        : (
          <div style={{ ...card, overflowX: "auto", marginBottom: 18 }}>
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12.5 }}>
              <thead><tr style={{ textAlign: "left", color: "var(--hf-text-faint)" }}>{["Kit", "Client", "Components", "Status", ""].map(h => <th key={h} style={{ padding: "8px 12px", fontWeight: 600 }}>{h}</th>)}</tr></thead>
              <tbody>{recipes.map(r => (
                <tr key={r.id} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
                  <td style={{ padding: "8px 12px", fontWeight: 600 }}>{r.kitSku} <span style={{ fontWeight: 400, color: "var(--hf-text-muted)" }}>{r.kitDescription}</span></td>
                  <td style={{ padding: "8px 12px" }}>{r.clientName}</td>
                  <td style={{ padding: "8px 12px" }}>{r.lines.map(l => `${fmtQty(l.qtyPerKit)} × ${l.sku}`).join(", ")}</td>
                  <td style={{ padding: "8px 12px" }}>{r.active ? <Chip bg="var(--hf-success-soft)" fg="var(--hf-success-text-strong)">On</Chip> : <Chip bg="var(--hf-surface-muted)" fg="var(--hf-text-muted)">Off</Chip>}</td>
                  <td style={{ padding: "8px 12px", whiteSpace: "nowrap" }}>
                    {canBuild && r.active && <button style={{ ...btnPrimary, padding: "4px 10px" }} onClick={() => setBuilding(r)}>Build</button>}
                    {canRecipe && <button style={{ ...btnGhost, padding: "4px 10px", marginLeft: 6 }} disabled={toggle.isPending} onClick={() => toggle.mutate(r)}>{r.active ? "Switch off" : "Switch on"}</button>}
                  </td>
                </tr>))}</tbody>
            </table>
          </div>)}
      <p style={{ fontSize: 13, fontWeight: 700, margin: "0 0 8px" }}>Builds</p>
      {builds.length === 0 ? <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>No kits built yet.</p> : (
        <div style={{ ...card, overflowX: "auto" }}>
          <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12.5 }}>
            <thead><tr style={{ textAlign: "left", color: "var(--hf-text-faint)" }}>{["Number", "Kit", "Client", "Kits", "Taken apart", "Put at", "Built", ""].map(h => <th key={h} style={{ padding: "8px 12px", fontWeight: 600 }}>{h}</th>)}</tr></thead>
            <tbody>{builds.map(b => (
              <Fragment key={b.id}>
                <tr style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
                  <td style={{ padding: "8px 12px", fontWeight: 600 }}>{b.number}</td><td style={{ padding: "8px 12px" }}>{b.kitSku}</td><td style={{ padding: "8px 12px" }}>{b.clientName}</td>
                  <td style={{ padding: "8px 12px" }}>{fmtQty(b.qtyKits)}</td><td style={{ padding: "8px 12px" }}>{(b.qtyUnbuilt ?? 0) > 0 ? fmtQty(b.qtyUnbuilt) : "–"}</td><td style={{ padding: "8px 12px" }}>{b.kitLocationCode}</td><td style={{ padding: "8px 12px" }}>{day(b.builtAt)}</td>
                  <td style={{ padding: "8px 12px" }}><button style={{ ...btnGhost, padding: "4px 10px" }} onClick={() => setOpenBuild(openBuild === b.id ? null : b.id)}>{openBuild === b.id ? "Hide" : "Used"}</button>
                    {canUnbuild && (b.qtyUnbuilt ?? 0) < b.qtyKits && <button style={{ ...btnGhost, padding: "4px 10px", marginLeft: 6 }} onClick={() => setUnbuilding(b)}>Take apart</button>}</td>
                </tr>
                {openBuild === b.id && <tr><td colSpan={8} style={{ padding: "6px 12px 10px", color: "var(--hf-text-muted)" }}>
                  {b.lines.map((l, i) => <div key={i}>{fmtQty(l.qtyUsed)} × {l.sku}{l.lotNumber ? ` (lot ${l.lotNumber})` : ""} from {l.locationCode}</div>)}{b.notes && <div style={{ marginTop: 4 }}>{b.notes}</div>}</td></tr>}
              </Fragment>))}</tbody>
          </table>
        </div>)}
      {unbuilds.length > 0 && (
        <div style={{ marginTop: 18 }}>
          <p style={{ fontSize: 13, fontWeight: 700, margin: "0 0 8px" }}>Taken apart</p>
          <div style={{ ...card, overflowX: "auto" }}>
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12.5 }}>
              <thead><tr style={{ textAlign: "left", color: "var(--hf-text-faint)" }}>{["Number", "Build", "Kit", "Kits", "Taken from", "Done", "Returned"].map(h => <th key={h} style={{ padding: "8px 12px", fontWeight: 600 }}>{h}</th>)}</tr></thead>
              <tbody>{unbuilds.map(u => (
                <tr key={u.id} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
                  <td style={{ padding: "8px 12px", fontWeight: 600 }}>{u.number}</td><td style={{ padding: "8px 12px" }}>{u.buildNumber}</td><td style={{ padding: "8px 12px" }}>{u.kitSku}</td>
                  <td style={{ padding: "8px 12px" }}>{fmtQty(u.qtyKits)}</td><td style={{ padding: "8px 12px" }}>{u.fromLocationCode}</td><td style={{ padding: "8px 12px" }}>{day(u.doneAt)}</td>
                  <td style={{ padding: "8px 12px", color: "var(--hf-text-muted)" }}>{u.lines.map(l => `${fmtQty(l.qtyReturned)} × ${l.sku}${l.lotNumber ? ` (lot ${l.lotNumber})` : ""} to ${l.locationCode}`).join("; ")}</td>
                </tr>))}</tbody>
            </table>
          </div>
        </div>)}
      {unbuilding && <UnbuildForm build={unbuilding} onDone={refresh} onClose={() => setUnbuilding(null)} />}
      {editing && <RecipeForm onDone={refresh} onClose={() => setEditing(false)} />}
      {building && <BuildForm recipe={building} onDone={refresh} onClose={() => setBuilding(null)} />}
    </div>
  )
}
