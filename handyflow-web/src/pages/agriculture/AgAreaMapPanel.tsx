// src/pages/agriculture/AgAreaMapPanel.tsx
//
// The map of a farm's fields and camps. Anyone who can see the farm sees the outlines; a person who can edit the farm's setup can draw,
// redraw and remove them. An outline never changes the typed size of an area: the mapped area is shown beside it. The server checks every
// outline and its message is shown as it is.
import { lazy, Suspense, useState } from "react"
import { useAgAccess } from "./useAgAccess"
import { btnGhost, btnPrimary, inp } from "./constants"
import { agConfirm } from "./agConfirm"
import { apiErrorMessage } from "./agErrors"
import { Field, QueryError } from "./agUi"
import { outlineApi, useAreaOutlines, useFarmBoundary, useOutlineAction } from "./agOutlines.api"
import { addCorner, areaCompareText, drawProblem, FARM_KEY, moveCorner, removeCorner, toLatLngs, type LatLng } from "./agOutlines.logic"

const AgAreasMap = lazy(() => import("./AgAreasMap"))

interface AreaRef { id: string; name: string; sizeHectares: number | null }

export default function AgAreaMapPanel({ farmId, areas, farmCentre }: { farmId: string; areas: AreaRef[]; farmCentre: LatLng | null }) {
  const canDraw = useAgAccess("farmSetup")
  const { data, isLoading, isError, refetch } = useAreaOutlines(farmId, true)
  const boundaryQ = useFarmBoundary(farmId, true)
  const boundary = boundaryQ.data ?? null
  const outlines = data ?? []
  const [drawingId, setDrawingId] = useState<string | null>(null)
  const [draft, setDraft] = useState<LatLng[]>([])
  const [pick, setPick] = useState("")
  const [problem, setProblem] = useState<string | null>(null)

  const stop = () => { setDrawingId(null); setDraft([]); setProblem(null) }
  const save = useOutlineAction(farmId, (v: { id: string; corners: LatLng[] }) => (v.id === FARM_KEY ? outlineApi.saveBoundary(farmId, v.corners) : outlineApi.save(v.id, v.corners)), stop)
  const remove = useOutlineAction(farmId, (id: string) => (id === FARM_KEY ? outlineApi.removeBoundary(farmId) : outlineApi.remove(id)))

  const start = (id: string) => {
    const existing = id === FARM_KEY ? boundary : outlines.find(o => o.areaId === id)
    setDrawingId(id); setDraft(existing ? toLatLngs(existing.points) : []); setProblem(null)
  }
  const drawing = drawingId === FARM_KEY ? { id: FARM_KEY, name: "the farm boundary", sizeHectares: null } : areas.find(a => a.id === drawingId) ?? null
  const blocked = drawProblem(draft)
  const undrawn = areas.filter(a => !outlines.some(o => o.areaId === a.id))
  const muted = { fontSize: 12.5, color: "var(--hf-text-muted)", margin: 0 } as const

  if (isLoading || boundaryQ.isLoading) return <p style={muted}>Loading the map…</p>
  if (isError || boundaryQ.isError) return <QueryError onRetry={() => { void refetch(); void boundaryQ.refetch() }} />

  return (
    <div style={{ display: "grid", gap: 12, marginBottom: 16 }}>
      {canDraw && !drawing && (
        <div style={{ display: "flex", gap: 10, alignItems: "flex-end", flexWrap: "wrap" }}>
          <Field label="Draw the outline of">
            <select aria-label="Area to draw" value={pick} onChange={e => setPick(e.target.value)} style={{ ...inp, width: 240 }}>
              <option value="">Choose an area…</option>
              <option value={FARM_KEY}>Whole farm boundary{boundary ? " (drawn)" : ""}</option>
              {areas.map(a => <option key={a.id} value={a.id}>{a.name}{outlines.some(o => o.areaId === a.id) ? " (drawn)" : ""}</option>)}
            </select>
          </Field>
          <button type="button" style={{ ...btnPrimary, opacity: pick ? 1 : 0.6 }} disabled={!pick} onClick={() => start(pick)}>Start drawing</button>
        </div>
      )}
      {drawing && (
        <div role="status" style={{ display: "flex", gap: 10, alignItems: "center", flexWrap: "wrap", padding: "10px 12px", borderRadius: 10, border: "1px solid var(--hf-border)", background: "var(--hf-surface-muted)" }}>
          <span style={{ fontSize: 13 }}><strong>Drawing {drawing.name}.</strong> Click the map to add corners. Drag a corner to move it, right-click to remove it. {draft.length} corner{draft.length === 1 ? "" : "s"}.</span>
          <div style={{ flex: 1 }} />
          <button type="button" style={btnGhost} disabled={draft.length === 0} onClick={() => setDraft(d => d.slice(0, -1))}>Undo last corner</button>
          <button type="button" style={{ ...btnPrimary, opacity: blocked || save.isPending ? 0.6 : 1 }} disabled={!!blocked || save.isPending}
            onClick={() => { setProblem(null); save.mutate({ id: drawing.id, corners: draft }, { onError: e => setProblem(apiErrorMessage(e, "The outline could not be saved.")) }) }}>
            {save.isPending ? "Saving…" : "Save outline"}</button>
          <button type="button" style={btnGhost} onClick={stop}>Cancel</button>
          {blocked && <span style={{ ...muted, flexBasis: "100%" }}>{blocked}</span>}
        </div>
      )}
      {problem && <p role="alert" style={{ fontSize: 12.5, color: "var(--hf-danger-text)", margin: 0 }}>{problem}</p>}

      <Suspense fallback={<p style={muted}>Loading map…</p>}>
        <AgAreasMap outlines={outlines} boundary={boundary} drawingAreaId={drawingId} draft={draft} farmCentre={farmCentre}
          onClick={p => setDraft(d => addCorner(d, p))} onMove={(i, p) => setDraft(d => moveCorner(d, i, p))} onRemove={i => setDraft(d => removeCorner(d, i))} />
      </Suspense>

      {boundary && (
        <div style={{ display: "flex", justifyContent: "space-between", gap: 10, alignItems: "center", padding: "10px 14px", border: "1px solid var(--hf-border)", borderRadius: 12 }}>
          <div>
            <p style={{ fontSize: 13, fontWeight: 700, margin: 0 }}>Farm boundary</p>
            <p style={{ fontSize: 11.5, color: "var(--hf-text-faint)", margin: 0 }}>{areaCompareText(boundary.typedHectares, boundary.mappedHectares)}</p>
          </div>
          {canDraw && (
            <div style={{ display: "flex", gap: 8 }}>
              <button type="button" style={btnGhost} disabled={!!drawing} onClick={() => start(FARM_KEY)}>Redraw boundary</button>
              <button type="button" style={btnGhost} disabled={!!drawing || remove.isPending}
                onClick={async () => { if (await agConfirm({ title: "Remove the farm boundary?", confirmLabel: "Remove boundary", danger: true })) remove.mutate(FARM_KEY) }}>Remove boundary</button>
            </div>
          )}
        </div>
      )}
      {outlines.length === 0
        ? <p style={muted}>No field or camp outlines drawn yet.{canDraw ? " Choose an area above and click its corners on the map." : ""}</p>
        : (
          <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, overflow: "hidden" }}>
            {outlines.map((o, i) => (
              <div key={o.areaId} style={{ display: "flex", justifyContent: "space-between", gap: 10, alignItems: "center", padding: "10px 14px", borderTop: i === 0 ? "none" : "1px solid var(--hf-border-subtle)" }}>
                <div>
                  <p style={{ fontSize: 13, fontWeight: 700, margin: 0 }}>{o.name}</p>
                  <p style={{ fontSize: 11.5, color: "var(--hf-text-faint)", margin: 0 }}>{areaCompareText(o.typedHectares, o.mappedHectares)}</p>
                </div>
                {canDraw && (
                  <div style={{ display: "flex", gap: 8 }}>
                    <button type="button" style={btnGhost} disabled={!!drawing} onClick={() => start(o.areaId)}>Redraw</button>
                    <button type="button" style={btnGhost} disabled={!!drawing || remove.isPending}
                      onClick={async () => { if (await agConfirm({ title: `Remove the outline of "${o.name}"?`, confirmLabel: "Remove outline", danger: true })) remove.mutate(o.areaId) }}>Remove outline</button>
                  </div>
                )}
              </div>
            ))}
          </div>
        )}
      {undrawn.length > 0 && outlines.length > 0 && <p style={muted}>Not drawn yet: {undrawn.map(a => a.name).join(", ")}.</p>}
    </div>
  )
}
