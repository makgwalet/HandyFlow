// src/pages/accountant/UsageTab.tsx
// How much of the Accountant module the practice uses, today and by month. Counts only. Nothing is limited by this screen.
import { useQuery } from "@tanstack/react-query"
import { BarChart3 } from "lucide-react"
import { apiClient } from "../../api/client"
import StatTile from "../../components/ui/StatTile"
import { EmptyState } from "../../components/ui/EmptyState"
import { type UsageMonth, monthLabel, bytesText, changeText } from "./usage.logic"
import { card, th, td, thNum, tdNum, muted, Loading, Notice, TableWrap } from "./ui"

const unwrap = (r: any) => r.data?.data ?? r.data

function AllClientsSection() {
  const { data } = useQuery<any>({ queryKey: ["acc-all-clients-holders"], queryFn: async () => unwrap(await apiClient.get("/api/v1/accountant/usage/all-clients")) })
  if (!data) return null
  const people: any[] = data.people ?? []
  return (
    <section style={card} aria-labelledby="usage-all-clients">
      <h3 className="hf-acc-h" id="usage-all-clients" style={{ margin: "0 0 2px", fontSize: 15 }}>Who can see every client</h3>
      <p style={{ ...muted, margin: "0 0 10px" }}>
        {people.length} of {data.activeStaffWithAccountantAccess} staff with access to this module can see all {data.activeClients} clients. Everyone else sees only the clients they are assigned to.
        To narrow this, take the permission "See every client of the practice" off the role.
      </p>
      {people.length === 0 ? <div style={muted}>Nobody holds it. Every person sees only their assigned clients.</div> : (
        <TableWrap><table>
          <thead><tr><th style={th}>Person</th><th style={th}>Email</th><th style={th}>Through role</th></tr></thead>
          <tbody>{people.map((p: any) => <tr key={p.userId}><td style={td}>{p.name}</td><td style={td}>{p.email}</td><td style={td}>{(p.roles ?? []).join(", ")}</td></tr>)}</tbody>
        </table></TableWrap>)}
    </section>
  )
}

export default function UsageTab() {
  const { data, isLoading, isError } = useQuery<any>({ queryKey: ["acc-usage"], queryFn: async () => unwrap(await apiClient.get("/api/v1/accountant/usage?months=12")) })
  if (isLoading) return <Loading what="usage" />
  if (isError || !data) return <Notice tone="bad">Usage could not be loaded. You need permission to manage the practice to see it.</Notice>
  const t = data.today
  const months: UsageMonth[] = [...(data.months ?? [])].reverse()
  const tiles: [string, string][] = [
    ["Active clients", String(t.activeClients)], ["Staff using the module", String(t.staffUsers)], ["Client portal users", String(t.portalUsers)],
    ["Branches", String(t.branches)], ["Fee notes this month", String(t.feeNotesMonth)], ["Tax documents this month", String(t.taxDocumentsMonth)],
    ["Document requests this month", String(t.docRequestsMonth)], ["Documents stored", String(t.documentsStored)], ["Storage used", bytesText(t.storageBytes)],
  ]
  return (
    <div>
      <section style={card} aria-labelledby="usage-today">
        <h3 className="hf-acc-h" id="usage-today" style={{ margin: "0 0 2px", fontSize: 15 }}>Usage today</h3>
        <p style={{ ...muted, margin: "0 0 12px" }}>Counts only, recorded daily. Nothing is limited or blocked by these numbers.</p>
        <div style={{ display: "flex", flexWrap: "wrap", gap: 10 }}>
          {tiles.map(([k, v]) => <StatTile key={k} label={k} value={v} />)}
        </div>
      </section>
      <AllClientsSection />
      <section style={card} aria-labelledby="usage-months">
        <h3 className="hf-acc-h" id="usage-months" style={{ margin: "0 0 8px", fontSize: 15 }}>By month</h3>
        {months.length === 0 ? (
          <EmptyState icon={<BarChart3 size={18} />} title="No history yet" text="Counts are recorded once a day. The first month appears after tonight's count." />
        ) : (
          <TableWrap>
            <table>
              <caption style={{ textAlign: "left", ...muted, paddingBottom: 6 }}>Highest count in the month for clients, staff, portal users, documents and storage. Last figure for fee notes, tax documents and requests.</caption>
              <thead><tr>
                <th scope="col" style={th}>Month</th>
                <th scope="col" style={thNum}>Clients</th><th scope="col" style={thNum}>Staff</th><th scope="col" style={thNum}>Portal users</th>
                <th scope="col" style={thNum}>Fee notes</th><th scope="col" style={thNum}>Tax documents</th><th scope="col" style={thNum}>Requests</th>
                <th scope="col" style={thNum}>Documents</th><th scope="col" style={thNum}>Storage</th>
              </tr></thead>
              <tbody>
                {months.map((m, i) => {
                  const prev = months[i + 1]
                  const change = changeText(m.peakActiveClients, prev?.peakActiveClients)
                  return (
                    <tr key={m.month}>
                      <th scope="row" style={{ ...td, textAlign: "left", fontWeight: 600 }}>{monthLabel(m.month)}<div style={{ ...muted, fontWeight: 400, fontSize: 11 }}>{m.days} day{m.days === 1 ? "" : "s"} counted</div></th>
                      <td style={tdNum}>{m.peakActiveClients}{change && <div style={{ ...muted, fontSize: 11 }}>{change}</div>}</td>
                      <td style={tdNum}>{m.peakStaffUsers}</td><td style={tdNum}>{m.peakPortalUsers}</td><td style={tdNum}>{m.feeNotes}</td>
                      <td style={tdNum}>{m.taxDocuments}</td><td style={tdNum}>{m.docRequests}</td><td style={tdNum}>{m.peakDocumentsStored}</td>
                      <td style={tdNum}>{bytesText(m.peakStorageBytes)}</td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          </TableWrap>
        )}
      </section>
    </div>
  )
}
