// Listings and rental applications with consent-based screening (PR-28).
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { applicationsApi, type Application, type Listing } from "../../api/propertyApplications.api"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { Btn, Banner, Empty, Field, Modal, Pill, Table, th, td, inp } from "./ui"
import { money, day } from "./format"

const tone = (o: string): "ok" | "warn" | "bad" => (o === "PASS" ? "ok" : o === "REVIEW" ? "warn" : "bad")

export default function ApplicationsPanel() {
  const qc = useQueryClient()
  const can = usePermission("PROPERTY_LEASE") || usePermission("PROPERTY_MANAGE") || usePermission("PROPERTY_ADMIN")
  const listings = useQuery({ queryKey: ["prop-listings"], queryFn: applicationsApi.listings })
  const apps = useQuery({ queryKey: ["prop-applications"], queryFn: () => applicationsApi.list() })
  const units = useQuery({ queryKey: ["prop-app-units"], queryFn: applicationsApi.units, enabled: can })
  const [adding, setAdding] = useState(false)
  const [open, setOpen] = useState<Application | null>(null)
  const [unitId, setUnitId] = useState(""), [title, setTitle] = useState(""), [desc, setDesc] = useState(""), [rent, setRent] = useState(""), [from, setFrom] = useState("")
  const refresh = () => { qc.invalidateQueries({ queryKey: ["prop-listings"] }); qc.invalidateQueries({ queryKey: ["prop-applications"] }) }
  const err = (e: unknown) => toast.error(errorMessage(e, "That did not work."))
  const add = useMutation({ mutationFn: () => applicationsApi.addListing({ unitId, title, description: desc, monthlyRent: Number(rent), availableFrom: from || null }), onSuccess: () => { toast.success("Listing saved as a draft."); setAdding(false); setTitle(""); setDesc(""); setRent(""); refresh() }, onError: err })
  const status = useMutation({ mutationFn: (v: { id: string; s: string }) => applicationsApi.setStatus(v.id, v.s), onSuccess: refresh, onError: err })
  const link = (l: Listing) => `${window.location.origin}/apply/${l.token}`
  const list = listings.data ?? [], rows = apps.data ?? []
  return (
    <div style={{ marginBottom: 28 }}>
      <h3 style={{ margin: "0 0 8px" }}>Listings and applications</h3>
      <Banner tone="info">Publish a unit to get a link anyone can use to apply. A credit or reference check can only be run after the applicant agrees to it on the form.</Banner>
      {can && <div style={{ margin: "12px 0" }}><Btn onClick={() => setAdding(true)}>New listing</Btn>{" "}
        <a href="/api/v1/property/properties/applications/listings/feed.csv" style={{ fontSize: 13 }}>Download listings (CSV)</a></div>}
      {list.length === 0 ? <Empty>No listings yet.</Empty> : (
        <Table><thead><tr><th style={th}>Place</th><th style={th}>Title</th><th style={th}>Rent</th><th style={th}>Status</th><th style={th}>Applications</th><th style={th}></th></tr></thead>
          <tbody>{list.map(l => (
            <tr key={l.id}><td style={td}>{l.property} / {l.unit}</td><td style={td}>{l.title}</td><td style={td}>{money(l.monthlyRent)}</td>
              <td style={td}><Pill tone={l.status === "PUBLISHED" ? "ok" : l.status === "DRAFT" ? "warn" : "info"}>{l.status === "PUBLISHED" ? "Published" : l.status === "DRAFT" ? "Draft" : "Closed"}</Pill></td>
              <td style={td}>{l.applications}</td>
              <td style={td}>{can && l.status === "DRAFT" && <Btn kind="ghost" onClick={() => status.mutate({ id: l.id, s: "PUBLISHED" })}>Publish</Btn>}
                {can && l.status === "PUBLISHED" && <><Btn kind="ghost" onClick={() => { navigator.clipboard?.writeText(link(l)); toast.success("Link copied.") }}>Copy link</Btn> <Btn kind="ghost" onClick={() => status.mutate({ id: l.id, s: "CLOSED" })}>Close</Btn></>}</td></tr>))}</tbody></Table>)}
      <h4 style={{ margin: "20px 0 8px" }}>Applications</h4>
      {rows.length === 0 ? <Empty>No applications yet.</Empty> : (
        <Table><thead><tr><th style={th}>Applicant</th><th style={th}>Place</th><th style={th}>Income</th><th style={th}>Checks</th><th style={th}>Status</th><th style={th}></th></tr></thead>
          <tbody>{rows.map(a => (
            <tr key={a.id}><td style={td}>{a.applicant}<br /><span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{a.email}</span></td><td style={td}>{a.unit}</td>
              <td style={td}>{a.monthlyIncome == null ? "-" : money(a.monthlyIncome)}</td>
              <td style={td}>{a.checks.length === 0 ? "-" : a.checks.slice(0, 3).map(c => <Pill key={c.id} tone={tone(c.outcome)}>{c.kind.toLowerCase()}</Pill>)}</td>
              <td style={td}>{a.status}</td><td style={td}><Btn kind="ghost" onClick={() => setOpen(a)}>Open</Btn></td></tr>))}</tbody></Table>)}
      {adding && (
        <Modal title="New listing" onClose={() => setAdding(false)}>
          <Field label="Unit"><select aria-label="Listing unit" style={inp} value={unitId} onChange={e => setUnitId(e.target.value)}><option value="">Choose a unit</option>{(units.data ?? []).map(u => <option key={u.id} value={u.id}>{u.unitNumber}</option>)}</select></Field>
          <Field label="Title"><input aria-label="Listing title" style={inp} value={title} onChange={e => setTitle(e.target.value)} /></Field>
          <Field label="Description"><input aria-label="Listing description" style={inp} value={desc} onChange={e => setDesc(e.target.value)} /></Field>
          <Field label="Monthly rent"><input aria-label="Listing rent" style={inp} inputMode="decimal" value={rent} onChange={e => setRent(e.target.value)} /></Field>
          <Field label="Available from"><input aria-label="Available from" type="date" style={inp} value={from} onChange={e => setFrom(e.target.value)} /></Field>
          <Btn disabled={add.isPending || !unitId || title.trim().length < 2 || !(Number(rent) > 0)} onClick={() => add.mutate()}>Save listing</Btn>
        </Modal>)}
      {open && <ApplicationDialog app={rows.find(r => r.id === open.id) ?? open} can={can} onClose={() => setOpen(null)} />}
    </div>
  )
}

function ApplicationDialog({ app, can, onClose }: { app: Application; can: boolean; onClose: () => void }) {
  const qc = useQueryClient()
  const [score, setScore] = useState(""), [ref, setRef] = useState(""), [note, setNote] = useState(""), [leaseId, setLeaseId] = useState("")
  const refresh = () => qc.invalidateQueries({ queryKey: ["prop-applications"] })
  const err = (e: unknown) => toast.error(errorMessage(e, "That did not work."))
  const check = useMutation({ mutationFn: (kind: string) => applicationsApi.check(app.id, { kind, score, reportRef: ref }), onSuccess: () => { toast.success("Check saved."); setScore(""); setRef(""); refresh() }, onError: err })
  const decide = useMutation({ mutationFn: (s: string) => applicationsApi.decide(app.id, s, note), onSuccess: () => { toast.success("Saved."); refresh() }, onError: err })
  const link = useMutation({ mutationFn: () => applicationsApi.linkLease(app.id, leaseId.trim()), onSuccess: () => { toast.success("Linked to the lease."); refresh() }, onError: err })
  const live = ["NEW", "SCREENING", "APPROVED"].includes(app.status)
  return (
    <Modal title={`Application: ${app.applicant}`} onClose={onClose}>
      <p style={{ fontSize: 13 }}>{app.email}{app.phone ? ` · ${app.phone}` : ""}{app.idMasked ? ` · ID ${app.idMasked}` : ""}{app.employer ? ` · ${app.employer}` : ""}<br />
        {app.monthlyIncome != null ? `Income ${money(app.monthlyIncome)} a month · ` : ""}Sent {day(app.createdAt)} · Status {app.status}</p>
      {!app.consent && <Banner tone="warn">This applicant has not agreed to a credit or reference check. Only the affordability check can be run.</Banner>}
      {app.checks.map(c => (
        <p key={c.id} style={{ fontSize: 13, margin: "4px 0" }}><Pill tone={tone(c.outcome)}>{c.outcome}</Pill> {c.kind.toLowerCase()}{c.score != null ? ` ${c.score}` : ""} · {c.provider}{c.reportRef ? ` (${c.reportRef})` : ""}{c.note ? ` · ${c.note}` : ""}</p>))}
      {can && live && (
        <div style={{ marginTop: 12 }}>
          <Btn kind="ghost" disabled={check.isPending} onClick={() => check.mutate("AFFORDABILITY")}>Run affordability check</Btn>
          {app.consent && <div style={{ marginTop: 8 }}>
            <Field label="Bureau score (0 to 1000)"><input aria-label="Bureau score" style={inp} inputMode="numeric" value={score} onChange={e => setScore(e.target.value)} /></Field>
            <Field label="Report number"><input aria-label="Report number" style={inp} value={ref} onChange={e => setRef(e.target.value)} /></Field>
            <Btn kind="ghost" disabled={check.isPending || score.trim() === ""} onClick={() => check.mutate("CREDIT")}>Save credit check</Btn></div>}
          <Field label="Note for the decision"><input aria-label="Decision note" style={inp} value={note} onChange={e => setNote(e.target.value)} /></Field>
          {app.status !== "APPROVED" && <><Btn disabled={decide.isPending} onClick={() => decide.mutate("APPROVED")}>Approve</Btn>{" "}</>}
          <Btn kind="danger" disabled={decide.isPending} onClick={() => decide.mutate("DECLINED")}>Decline</Btn>
          {app.status === "APPROVED" && <div style={{ marginTop: 10 }}>
            <Banner tone="info">Make the lease on the Leases screen, then paste its id here to link it. This closes the listing.</Banner>
            <Field label="Lease id"><input aria-label="Lease id" style={inp} value={leaseId} onChange={e => setLeaseId(e.target.value)} /></Field>
            <Btn disabled={link.isPending || leaseId.trim().length < 30} onClick={() => link.mutate()}>Link lease</Btn></div>}
        </div>)}
    </Modal>
  )
}
