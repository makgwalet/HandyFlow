// src/pages/agriculture/agOutlines.logic.ts
//
// The shape of a field or camp on the map: what the server sends, the small changes a person makes while drawing (add, move or remove a
// corner), and the words that compare the mapped area with the typed size. No rules about what a good outline is live here: the server
// checks every outline (3 to 200 corners, real places, no crossing sides) and its message is shown as it is.
export type LatLng = [number, number]

export interface OutlinePoint { latitude: number; longitude: number }

export interface AreaOutline {
  areaId: string
  name: string
  areaType: string
  status: string
  typedHectares: number | null
  mappedHectares: number
  points: OutlinePoint[]
  updatedAt: string
}

/** The farm's own GPS point, to centre the map before anything is drawn; null when either number is missing. */
export function farmCentreOf(lat: number | null, lng: number | null): LatLng | null {
  return lat != null && lng != null ? [lat, lng] : null
}

/** The outline of a whole farm. typedHectares is the farm's typed total; neither number changes the other. */
export interface FarmBoundary { farmId: string; typedHectares: number | null; mappedHectares: number; points: OutlinePoint[]; updatedAt: string }

/** What the drawing state holds while the whole farm's boundary (not one area) is being drawn. */
export const FARM_KEY = "__farm__"

export const MAX_CORNERS = 200
export const MIN_CORNERS = 3

export const toLatLngs = (pts: OutlinePoint[]): LatLng[] => pts.map(p => [p.latitude, p.longitude])
export const toBody = (corners: LatLng[]) => ({ points: corners.map(([latitude, longitude]) => ({ latitude, longitude })) })

/** A click adds a corner at the end. Past the most corners the server accepts, a click changes nothing. */
export function addCorner(corners: LatLng[], p: LatLng): LatLng[] {
  return corners.length >= MAX_CORNERS ? corners : [...corners, p]
}
export function moveCorner(corners: LatLng[], i: number, p: LatLng): LatLng[] {
  return corners.map((c, k) => (k === i ? p : c))
}
export function removeCorner(corners: LatLng[], i: number): LatLng[] {
  return corners.filter((_, k) => k !== i)
}

/** Why Save is not offered yet, or null when it is. The server still has the last word. */
export function drawProblem(corners: LatLng[]): string | null {
  if (corners.length < MIN_CORNERS) return `Click at least ${MIN_CORNERS} corners (${corners.length} so far).`
  return null
}

const ha = (n: number) => `${n.toFixed(2)} ha`

/**
 * The mapped area beside the typed size. Nothing is changed and no gap is called too big: the two numbers and the difference are shown.
 */
export function areaCompareText(typed: number | null, mapped: number): string {
  if (typed == null || typed <= 0) return `Mapped ${ha(mapped)}. No size typed.`
  const diff = mapped - typed
  if (Math.abs(diff) < 0.005) return `Mapped ${ha(mapped)}, same as the typed ${ha(typed)}.`
  const pct = Math.round((Math.abs(diff) / typed) * 100)
  return `Mapped ${ha(mapped)}, typed ${ha(typed)}: ${diff > 0 ? "larger" : "smaller"} by ${ha(Math.abs(diff))} (${pct}%).`
}

/** Every corner on the map, to fit the view. A drawing in progress counts, and so does a saved outline being redrawn is left out. */
export function focusPoints(saved: AreaOutline[], drawingAreaId: string | null, draft: LatLng[], boundary: FarmBoundary | null = null): LatLng[] {
  const areas = saved.filter(o => o.areaId !== drawingAreaId).flatMap(o => toLatLngs(o.points))
  const shown = boundary && drawingAreaId !== FARM_KEY ? [...toLatLngs(boundary.points), ...areas] : areas
  return draft.length > 0 ? [...draft, ...shown] : shown
}
