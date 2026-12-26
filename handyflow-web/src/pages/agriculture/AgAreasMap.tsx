// src/pages/agriculture/AgAreasMap.tsx
// The map surface for field and camp outlines (react-leaflet, lazy loaded): saved outlines in grey with their names, the one being drawn in
// blue with draggable corners. Clicks and drags are handed up; this component holds no rules.
import { useEffect, useRef } from "react"
import { MapContainer, TileLayer, Polygon, Polyline, Marker, Tooltip, useMap, useMapEvents } from "react-leaflet"
import L from "leaflet"
import "leaflet/dist/leaflet.css"
import { areaCompareText, FARM_KEY, focusPoints, toLatLngs, type AreaOutline, type FarmBoundary, type LatLng } from "./agOutlines.logic"

const DEFAULT_CENTRE: LatLng = [-28.5, 25]
const corner = L.divIcon({ className: "", html: '<div style="width:14px;height:14px;border-radius:50%;background:#2563eb;border:2px solid #fff;box-shadow:0 0 3px rgba(0,0,0,.5)"></div>', iconSize: [14, 14], iconAnchor: [7, 7] })
const GREY = { color: "#6b7280", weight: 2, fillOpacity: 0.12 }
const GREEN = { color: "#15803d", weight: 3, fillOpacity: 0, dashArray: "10 6" }
const BLUE = { color: "#2563eb", weight: 3, fillOpacity: 0.2 }

function Clicks({ onClick }: { onClick: (p: LatLng) => void }) { useMapEvents({ click: e => onClick([e.latlng.lat, e.latlng.lng]) }); return null }

function Fit({ points, token }: { points: LatLng[]; token: string }) {
  const map = useMap()
  const fitted = useRef<string | null>(null)   // refit only when what is shown changes, not on every corner added
  useEffect(() => {
    if (fitted.current === token) return
    fitted.current = token
    if (points.length > 1) map.fitBounds(L.latLngBounds(points), { padding: [40, 40], maxZoom: 17 }); else if (points.length === 1) map.setView(points[0], 16)
  }, [token, points, map])
  return null
}

export default function AgAreasMap({ outlines, boundary, drawingAreaId, draft, farmCentre, onClick, onMove, onRemove }: {
  outlines: AreaOutline[]; boundary: FarmBoundary | null; drawingAreaId: string | null; draft: LatLng[]; farmCentre: LatLng | null
  onClick: (p: LatLng) => void; onMove: (i: number, p: LatLng) => void; onRemove: (i: number) => void
}) {
  const drawing = drawingAreaId != null
  const focus = focusPoints(outlines, drawingAreaId, draft, boundary)
  const start = focus[0] ?? farmCentre ?? DEFAULT_CENTRE
  return (
    <MapContainer center={start} zoom={focus.length || farmCentre ? 14 : 5} style={{ height: 460, width: "100%", borderRadius: 10, cursor: drawing ? "crosshair" : undefined }} scrollWheelZoom>
      <TileLayer attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors' url="https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png" />
      <Fit points={focus.length ? focus : farmCentre ? [farmCentre] : []} token={drawing ? `draw:${drawingAreaId}` : "list"} />
      {drawing && <Clicks onClick={onClick} />}
      {boundary && drawingAreaId !== FARM_KEY && (
        <Polygon positions={toLatLngs(boundary.points)} pathOptions={GREEN}>
          <Tooltip sticky><strong>Farm boundary</strong><br />{areaCompareText(boundary.typedHectares, boundary.mappedHectares)}</Tooltip>
        </Polygon>
      )}
      {outlines.filter(o => o.areaId !== drawingAreaId).map(o => (
        <Polygon key={o.areaId} positions={toLatLngs(o.points)} pathOptions={o.status === "ACTIVE" ? GREY : { ...GREY, dashArray: "6" }}>
          <Tooltip sticky><strong>{o.name}</strong><br />{o.areaType}<br />{areaCompareText(o.typedHectares, o.mappedHectares)}</Tooltip>
        </Polygon>
      ))}
      {drawing && <>
        {draft.length >= 3 ? <Polygon positions={draft} pathOptions={BLUE} /> : draft.length === 2 ? <Polyline positions={draft} pathOptions={BLUE} /> : null}
        {draft.map((p, i) => (
          <Marker key={i} position={p} icon={corner} draggable
            eventHandlers={{ dragend: e => { const { lat, lng } = (e.target as L.Marker).getLatLng(); onMove(i, [lat, lng]) }, contextmenu: () => onRemove(i) }}>
            <Tooltip direction="top" offset={[0, -8]}>Corner {i + 1}: drag to move, right-click to remove</Tooltip>
          </Marker>
        ))}
      </>}
    </MapContainer>
  )
}
