// src/pages/trainingprovider-portal/TrainProvPortalHomePage.tsx — what an employer sees of the training of its people. The server finds the client from the
// login, so there is no list of clients to choose from.
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { trainProvPortalClient as api } from "../../api/trainProvPortal.client"
import Chip from "../../components/ui/Chip"
import { PortalFrame } from "../portal/PortalFrame"
import { PortalTable } from "../portal/PortalTable"
import { day, rand, words } from "../portal/format"
import TrainProvEmployerLearners from "./TrainProvEmployerLearners"

interface DelegateResponse { id: string; delegateNumber: string; fullName: string; jobTitle: string | null; email: string | null; status: string }
interface EnrollmentResponse { id: string; delegateNameSnapshot: string; status: string; enrolledAt: string; completedAt: string | null; score: number | null; passed: boolean | null }
interface CertificateResponse { id: string; delegateNameSnapshot: string; courseTitleSnapshot: string; certificateNumber: string; issueDate: string; expiryDate: string | null; status: string }
interface InvoiceResponse { id: string; invoiceNumber: string; periodStart: string; periodEnd: string; dueDate: string; total: number; amountPaid: number; balance: number; status: string }

type Part = "delegates" | "enrollments" | "certificates" | "programmes" | "invoices"
const PARTS: [Part, string][] = [["delegates", "Your people"], ["enrollments", "Courses"], ["certificates", "Certificates"], ["programmes", "Programmes"], ["invoices", "Invoices"]]

export function TrainProvPortalHomePage() {
  const [part, setPart] = useState<Part>("delegates")
  return (
    <PortalFrame tabs={PARTS.map(([id, label]) => ({ id, label, on: part === id, onClick: () => setPart(id) }))}>
      <div className="hf-portal-head"><h1>{PARTS.find(p => p[0] === part)?.[1]}</h1></div>
      {part === "delegates" && <Delegates />}
      {part === "enrollments" && <Enrollments />}
      {part === "certificates" && <Certificates />}
      {part === "programmes" && <TrainProvEmployerLearners />}
      {part === "invoices" && <Invoices />}
    </PortalFrame>
  )
}

/** Courses and certificates come in pages, the others whole. */
function useMine<T>(part: Part) {
  return useQuery<T[]>({ queryKey: ["trainprov-portal", part], queryFn: async () => {
    const d = (await api.get(`/api/v1/training-provider/portal/me/${part}`, { params: { size: 100 } })).data
    return Array.isArray(d) ? d : d?.content ?? []
  } })
}

function Delegates() {
  const q = useMine<DelegateResponse>("delegates")
  return <PortalTable query={q} rows={q.data} what="Your people" empty="Nobody is on file yet" id={d => d.id} head={["Name", "Job", "Status"]}
    cells={d => [<><strong>{d.fullName}</strong><span className="sub">{d.delegateNumber}</span></>, d.jobTitle ?? "—", <Chip tone={d.status === "INACTIVE" ? "neutral" : "ok"}>{words(d.status)}</Chip>]} />
}

function Enrollments() {
  const q = useMine<EnrollmentResponse>("enrollments")
  return <PortalTable query={q} rows={q.data} what="The courses" empty="Nobody is enrolled yet" id={e => e.id} head={["Name", "Enrolled", "Finished", "Score", "Status"]} numbers={[3]}
    cells={e => [<strong>{e.delegateNameSnapshot}</strong>, day(e.enrolledAt), day(e.completedAt), e.score ?? "—", <Chip tone={e.passed === true ? "ok" : e.passed === false ? "bad" : "info"}>{e.passed === true ? "Passed" : e.passed === false ? "Not passed" : words(e.status)}</Chip>]} />
}

function Certificates() {
  const q = useMine<CertificateResponse>("certificates")
  return <PortalTable query={q} rows={q.data} what="The certificates" empty="No certificates yet" id={c => c.id} head={["Name", "Course", "Issued", "Valid until", "Status"]}
    cells={c => [<><strong>{c.delegateNameSnapshot}</strong><span className="sub">{c.certificateNumber}</span></>, c.courseTitleSnapshot, day(c.issueDate), c.expiryDate ? day(c.expiryDate) : "No end date", <Chip tone={c.status === "VALID" ? "ok" : "neutral"}>{words(c.status)}</Chip>]} />
}

function Invoices() {
  const q = useMine<InvoiceResponse>("invoices")
  return <PortalTable query={q} rows={q.data} what="Your invoices" empty="No invoices yet" id={i => i.id} head={["Invoice", "Period", "Due", "Total", "Still to pay"]} numbers={[3, 4]}
    cells={i => [<strong>{i.invoiceNumber}</strong>, `${day(i.periodStart)} to ${day(i.periodEnd)}`, day(i.dueDate), rand(i.total), i.balance > 0 ? <strong>{rand(i.balance)}</strong> : <Chip tone="ok">Paid</Chip>]} />
}
