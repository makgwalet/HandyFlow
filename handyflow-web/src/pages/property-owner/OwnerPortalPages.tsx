// The owner portal (PR-21): statements, arrears and signed leases. View and download only.
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { portalError } from "../../api/portalClient"
import { EmptyState } from "../../components/ui/EmptyState"
import { ErrorState } from "../../components/ui/ErrorState"
import { Skeleton } from "../../components/ui/Skeleton"
import { PortalFrame } from "../portal/PortalFrame"
import { ownerPortal } from "../../api/propertyOwnerPortal.api"
import { portalDownload } from "../../api/propertyPortal.client"
import { toast, errorMessage } from "../../store/toast.store"
import { money, day } from "../property/format"

const MONTHS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]
const btn: React.CSSProperties = { padding: "10px 14px", borderRadius: 8, border: "none", background: "var(--hf-accent)", color: "var(--hf-text-on-solid)", fontSize: 14, fontWeight: 700, cursor: "pointer" }
const ghost: React.CSSProperties = { ...btn, background: "transparent", color: "var(--hf-accent-text)", border: "1px solid var(--hf-border)", fontWeight: 600 }
const card: React.CSSProperties = { background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: "14px 16px", marginBottom: 12 }
const h: React.CSSProperties = { fontSize: 12, fontWeight: 700, color: "var(--hf-text-secondary)", textTransform: "uppercase", letterSpacing: 0.4, margin: "24px 0 10px" }
const th: React.CSSProperties = { textAlign: "left", fontSize: 12, color: "var(--hf-text-muted)", padding: "6px 8px", borderBottom: "1px solid var(--hf-border)" }
const td: React.CSSProperties = { fontSize: 13, padding: "8px", borderBottom: "1px solid var(--hf-border)" }

export function OwnerPortalHomePage() {
  const [picked, setPicked] = useState<string | null>(null)
  const mine = useQuery({ queryKey: ["owner-portal-mine"], queryFn: ownerPortal.mine })
  const owners = Array.isArray(mine.data) ? mine.data : []
  const current = picked ?? (owners.length === 1 ? owners[0].ownerId : null)
  return (
    <PortalFrame width={960} back={current && owners.length > 1 ? { label: "All my accounts", onClick: () => setPicked(null) } : undefined}>
      {current ? <OwnerView ownerId={current} />
        : mine.isLoading ? <Skeleton shape="page" />
        : mine.isError ? <ErrorState title="Your account could not be loaded" text={portalError(mine.error)} onRetry={() => void mine.refetch()} />
        : owners.length === 0 ? <div className="hf-portal-card"><EmptyState title="Nothing to show yet" text="Open the link in your invitation email, or ask your letting agent for a new one." /></div>
        : <>
          <div className="hf-portal-head"><h1>Your accounts</h1><p>Choose one to see its statements and leases.</p></div>
          <ul className="hf-portal-pick">{owners.map(o => <li key={o.ownerId}><button type="button" onClick={() => setPicked(o.ownerId)}><span className="face" aria-hidden="true">{o.name.charAt(0).toUpperCase()}</span><span className="text"><strong>{o.name}</strong><span>{o.agency}</span></span></button></li>)}</ul>
        </>}
    </PortalFrame>
  )
}

function OwnerView({ ownerId }: { ownerId: string }) {
  const sum = useQuery({ queryKey: ["owner-portal-summary", ownerId], queryFn: () => ownerPortal.summary(ownerId) })
  const st = useQuery({ queryKey: ["owner-portal-statements", ownerId], queryFn: () => ownerPortal.statements(ownerId) })
  const ls = useQuery({ queryKey: ["owner-portal-leases", ownerId], queryFn: () => ownerPortal.leases(ownerId) })
  const get = (path: string, name: string) => portalDownload(path, name).catch(e => toast.error(errorMessage(e, "The file could not be downloaded.")))
  const s = sum.data, statements = Array.isArray(st.data) ? st.data : [], leases = Array.isArray(ls.data) ? ls.data : []
  if (sum.isError) return <ErrorState title="This account could not be loaded" text={portalError(sum.error)} onRetry={() => void sum.refetch()} />
  if (!s) return <Skeleton shape="page" />
  return (
    <>
      <div className="hf-portal-head"><h1>{s.name}</h1><p>{s.agency}</p></div>
      <div style={{ display: "flex", gap: 12, flexWrap: "wrap" }}>
        <div style={{ ...card, flex: 1, minWidth: 180 }}><div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Rent owing by tenants</div><div style={{ fontSize: 22, fontWeight: 800 }}>{money(s.arrearsTotal)}</div></div>
        <div style={{ ...card, flex: 1, minWidth: 180 }}><div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Held back for you</div><div style={{ fontSize: 22, fontWeight: 800 }}>{money(s.reserveHeld)}</div></div>
      </div>

      <div style={h}>Your properties</div>
      <div style={card}>{s.properties.length === 0 ? <p style={{ margin: 0, fontSize: 13 }}>No properties yet.</p> : s.properties.map(p => <div key={p.name} style={{ display: "flex", justifyContent: "space-between", fontSize: 13, padding: "4px 0" }}><span>{p.name}</span><span>{p.occupied} of {p.units} units let</span></div>)}</div>

      <div style={h}>Rent owing</div>
      {s.arrears.length === 0 ? <div style={card}><p style={{ margin: 0, fontSize: 13 }}>Nothing is owing right now.</p></div> : (
        <div style={card}><table style={{ width: "100%", borderCollapse: "collapse" }}><thead><tr><th style={th}>Property</th><th style={th}>Unit</th><th style={th}>Tenant</th><th style={{ ...th, textAlign: "right" }}>Owing</th></tr></thead>
          <tbody>{s.arrears.map((a, i) => <tr key={i}><td style={td}>{a.property}</td><td style={td}>{a.unit}</td><td style={td}>{a.lessee}</td><td style={{ ...td, textAlign: "right" }}>{money(a.owing)}</td></tr>)}</tbody></table></div>)}

      <div style={h}>Statements</div>
      {statements.length === 0 ? <div style={card}><p style={{ margin: 0, fontSize: 13 }}>No statements yet.</p></div> : (
        <div style={card}><table style={{ width: "100%", borderCollapse: "collapse" }}><thead><tr><th style={th}>Month</th><th style={{ ...th, textAlign: "right" }}>Collected</th><th style={{ ...th, textAlign: "right" }}>Paid to you</th><th style={th}>Status</th><th style={th} /></tr></thead>
          <tbody>{statements.map(x => <tr key={x.id}><td style={td}>{MONTHS[x.month - 1]} {x.year}{x.number ? ` · ${x.number}` : ""}</td><td style={{ ...td, textAlign: "right" }}>{money(x.collected)}</td><td style={{ ...td, textAlign: "right" }}>{money(x.payout)}</td>
            <td style={td}>{x.status === "PAID" ? `Paid ${day(x.paidOn)}` : "Issued"}</td><td style={td}><button style={{ ...ghost, padding: "4px 10px" }} onClick={() => get(ownerPortal.statementPath(ownerId, x.id), "Owner statement.pdf")}>PDF</button></td></tr>)}</tbody></table></div>)}

      <div style={h}>Signed leases</div>
      {leases.length === 0 ? <div style={card}><p style={{ margin: 0, fontSize: 13 }}>No signed leases yet.</p></div> : (
        <div style={card}>{leases.map(l => <div key={l.leaseId} style={{ display: "flex", justifyContent: "space-between", alignItems: "center", padding: "6px 0", fontSize: 13 }}>
          <span>{l.property}, unit {l.unit} · {l.lessee} · signed {day(l.executedAt)}</span>
          <button style={{ ...ghost, padding: "4px 10px" }} onClick={() => get(ownerPortal.leasePath(ownerId, l.leaseId), "Signed lease.pdf")}>Download</button></div>)}</div>)}
    </>
  )
}
