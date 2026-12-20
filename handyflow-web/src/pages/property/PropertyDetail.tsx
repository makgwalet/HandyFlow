// One property: owner, occupancy, rent roll and each unit's tenant.
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { detailApi } from "../../api/propertyDetail.api"
import { propertyApi } from "../../api/propertyLedger.api"
import { ownersApi } from "../../api/propertyOwners.api"
import { money } from "./format"
import { Banner, Empty, Modal, Pill, Table, Tile, th, td } from "./ui"
import { CoverBadge } from "../insurance/CoverBadge"

export default function PropertyDetail({ propertyId, name, onClose }: { propertyId: string; name: string; onClose: () => void }) {
  const prop = useQuery<any>({ queryKey: ["property", propertyId], queryFn: async () => { const r = await apiClient.get(`/api/v1/property/properties/${propertyId}`); return (r.data as any)?.data ?? r.data } })
  const leases = useQuery({ queryKey: ["leases-active-all"], queryFn: detailApi.leasesActive })
  const arrears = useQuery({ queryKey: ["property-arrears-all"], queryFn: propertyApi.arrears })
  const owners = useQuery({ queryKey: ["property-owners"], queryFn: ownersApi.list, retry: false })
  const links = useQuery({ queryKey: ["property-owner-props"], queryFn: ownersApi.properties, retry: false })
  const units: any[] = prop.data?.units ?? []
  const ownerId = (links.data ?? []).find(p => p.propertyId === propertyId)?.ownerId
  const owner = (owners.data ?? []).find(o => o.id === ownerId)
  const byUnit = new Map<string, any>(); for (const l of leases.data ?? []) if (l.unitId) byUnit.set(l.unitId, l)
  const owing = new Map<string, number>(); for (const a of arrears.data ?? []) owing.set(a.leaseId, a.overdue)
  const occupied = units.filter(u => byUnit.has(u.id))
  const rentRoll = occupied.reduce((s, u) => s + Number(byUnit.get(u.id).monthlyRent ?? 0), 0)
  const overdue = occupied.reduce((s, u) => s + (owing.get(byUnit.get(u.id).id) ?? 0), 0)
  return (
    <Modal title={name} onClose={onClose}>
      {owner && <p style={{ fontSize: 13, margin: "0 0 10px" }}>Owner: <b>{owner.name}</b> · commission {owner.commissionPercent}%{owner.commissionVat ? " + VAT" : ""}</p>}
      <div style={{ marginBottom: 10 }}><CoverBadge source="property" assetId={propertyId} /></div>
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", marginBottom: 12 }}>
        <Tile label="Occupied" value={`${occupied.length} of ${units.length}`} />
        <Tile label="Rent roll" value={money(rentRoll)} sub="a month" />
        <Tile label="Overdue" value={money(overdue)} tone={overdue > 0 ? "bad" : undefined} />
      </div>
      {leases.isError && <Banner tone="warn">Could not load the leases.</Banner>}
      {units.length === 0 ? <Empty>{prop.isLoading ? "Loading…" : "No units yet."}</Empty> : (
        <Table><thead><tr><th style={th}>Unit</th><th style={th}>Tenant</th><th style={{ ...th, textAlign: "right" }}>Rent</th><th style={{ ...th, textAlign: "right" }}>Overdue</th></tr></thead>
          <tbody>{units.map(u => { const l = byUnit.get(u.id); const o = l ? owing.get(l.id) ?? 0 : 0
            return <tr key={u.id}><td style={td}>{u.unitNumber}</td><td style={td}>{l ? l.lesseeName : <Pill tone="warn">Vacant</Pill>}</td>
              <td style={{ ...td, textAlign: "right" }}>{money(l ? l.monthlyRent : u.baseRent)}</td><td style={{ ...td, textAlign: "right", color: o > 0 ? "var(--hf-danger-text)" : undefined }}>{l ? money(o) : "—"}</td></tr> })}</tbody></Table>)}
    </Modal>
  )
}
