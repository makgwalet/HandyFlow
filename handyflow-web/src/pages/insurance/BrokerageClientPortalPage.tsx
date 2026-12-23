// Public page for a brokerage client's private link (no sign-in, look only). Route: /brokerage-client/:token
import { useParams } from "react-router-dom"
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { Empty, card, day, muted, th, td } from "../projects/tabs/pmKit"
import { money } from "./parts"
import { downloadPdf } from "./pdfDownload"
import { docTypeLabel, feeStatus, feesOutstanding, fileSize, owedNote, totalOwed, type PortalDoc, type PortalFee, type PortalInvoice, type PortalPolicy } from "../insurance-brokerage/clientlink.logic"

interface Overview { clientName: string; expiresAt: string; policies: PortalPolicy[]; invoices: PortalInvoice[]; documents: PortalDoc[]; fees?: PortalFee[] }
const shell: React.CSSProperties = { minHeight: "100vh", background: "var(--hf-surface-2, #f6f7f9)", fontFamily: "'Inter', sans-serif", padding: 16 }
const label = (s: string | null) => (s ?? "").replaceAll("_", " ").toLowerCase()

export function BrokerageClientPortalPage() {
  const { token } = useParams<{ token: string }>()
  const { data, isLoading, isError } = useQuery<Overview>({ queryKey: ["brokerage-client", token], enabled: !!token, retry: false,
    queryFn: async () => { const r = await apiClient.get(`/api/public/brokerage-client/${token}`); return ((r.data as any)?.data ?? r.data) as Overview } })
  if (isLoading) return <div style={shell}><Empty>Loading…</Empty></div>
  if (isError || !data) return <div style={shell}><div style={{ ...card, maxWidth: 480, margin: "80px auto", textAlign: "center" }}><b>This link is not available</b><div style={muted}>It may have expired or been switched off. Please ask your broker for a new one.</div></div></div>
  return (
    <div style={shell}>
      <div style={{ maxWidth: 1000, margin: "0 auto" }}>
        <div style={{ marginBottom: 12 }}>
          <div style={{ fontSize: 18, fontWeight: 700 }}>{data.clientName}</div>
          <div style={muted}>Your policies and invoices · view only · this link works until {day(data.expiresAt)}</div>
        </div>
        <div style={{ fontSize: 14, fontWeight: 700, margin: "8px 0" }}>Policies</div>
        {data.policies.length === 0 ? <Empty>No policies to show.</Empty> : (
          <div style={{ ...card, padding: 0, overflowX: "auto" }}>
            <table style={{ width: "100%", borderCollapse: "collapse" }}>
              <thead><tr><th style={th}>Policy</th><th style={th}>Cover</th><th style={th}>Term</th><th style={{ ...th, textAlign: "right" }}>Premium</th><th style={{ ...th, textAlign: "right" }}>Sum insured</th><th style={th}>Status</th></tr></thead>
              <tbody>{data.policies.map(p => (
                <tr key={p.id}>
                  <td style={td}><b>{p.policyNumber ?? "—"}</b><div style={muted}>{p.insurer ?? ""}</div></td>
                  <td style={td}>{label(p.lineOfBusiness)}<div style={muted}>{[label(p.assetType), p.assetReference].filter(Boolean).join(" · ")}</div></td>
                  <td style={td}>{p.startDate ? day(p.startDate) : "—"} to {p.expiryDate ? day(p.expiryDate) : "—"}</td>
                  <td style={{ ...td, textAlign: "right" }}>{money(p.premiumAmount)}<div style={muted}>{label(p.premiumFrequency)}</div></td>
                  <td style={{ ...td, textAlign: "right" }}>{money(p.sumInsured)}<div style={muted}>{p.excessAmount != null ? `Excess ${money(p.excessAmount)}` : ""}</div></td>
                  <td style={td}>{label(p.status)}</td>
                </tr>))}</tbody>
            </table>
          </div>)}
        <div style={{ fontSize: 14, fontWeight: 700, margin: "16px 0 8px" }}>Invoices <span style={{ ...muted, fontWeight: 400 }}>· {owedNote(data.invoices)}{totalOwed(data.invoices) > 0 ? `: ${money(totalOwed(data.invoices))}` : ""}</span></div>
        {data.invoices.length === 0 ? <Empty>No invoices to show.</Empty> : (
          <div style={{ ...card, padding: 0, overflowX: "auto" }}>
            <table style={{ width: "100%", borderCollapse: "collapse" }}>
              <thead><tr><th style={th}>Invoice</th><th style={th}>Date</th><th style={th}>Due</th><th style={{ ...th, textAlign: "right" }}>Total</th><th style={{ ...th, textAlign: "right" }}>Paid</th><th style={{ ...th, textAlign: "right" }}>Credited</th><th style={{ ...th, textAlign: "right" }}>Balance</th></tr></thead>
              <tbody>{data.invoices.map(i => (
                <tr key={i.id}>
                  <td style={td}><b>{i.invoiceNumber}</b><div style={muted}>{i.policyNumber ?? ""}</div></td>
                  <td style={td}>{day(i.invoiceDate)}</td><td style={td}>{day(i.dueDate)}</td>
                  <td style={{ ...td, textAlign: "right" }}>{money(i.total)}</td><td style={{ ...td, textAlign: "right" }}>{money(i.amountPaid)}</td>
                  <td style={{ ...td, textAlign: "right" }}>{money(i.creditedAmount)}</td><td style={{ ...td, textAlign: "right" }}><b>{money(i.balance)}</b></td>
                </tr>))}</tbody>
            </table>
          </div>)}
        {data.fees && (<>
          <div style={{ fontSize: 14, fontWeight: 700, margin: "16px 0 8px" }}>Fees{feesOutstanding(data.fees) > 0 && <span style={{ ...muted, fontWeight: 400 }}> · Charged and not yet paid: {money(feesOutstanding(data.fees))}</span>}</div>
          {data.fees.length === 0 ? <Empty>No fees to show.</Empty> : (
            <div style={{ ...card, padding: 0, overflowX: "auto" }}>
              <table style={{ width: "100%", borderCollapse: "collapse" }}>
                <thead><tr><th style={th}>Fee</th><th style={th}>Date</th><th style={th}>Reference</th><th style={{ ...th, textAlign: "right" }}>Amount</th><th style={th}>Status</th></tr></thead>
                <tbody>{data.fees.map(f => (
                  <tr key={f.id}><td style={td}>{f.feeType}</td><td style={td}>{day(f.chargedOn)}</td><td style={td}>{f.reference ?? ""}</td>
                    <td style={{ ...td, textAlign: "right" }}>{money(f.amount)}</td><td style={td}>{feeStatus(f.status)}{f.status === "PAID" && f.paidOn ? ` ${day(f.paidOn)}` : ""}</td></tr>))}</tbody>
              </table>
            </div>)}
        </>)}
        {data.documents.length > 0 && (<>
          <div style={{ fontSize: 14, fontWeight: 700, margin: "16px 0 8px" }}>Documents</div>
          <div style={{ ...card }}>
            {data.documents.map(d => (
              <div key={d.id} style={{ padding: "4px 0", fontSize: 13 }}>
                <a href="#" onClick={e => { e.preventDefault(); downloadPdf(`/api/public/brokerage-client/${token}/documents/${d.id}`, d.fileName) }}>{d.fileName}</a>
                <span style={muted}> · {docTypeLabel(d.docType)} · {fileSize(d.sizeBytes)}</span>
              </div>))}
          </div>
        </>)}
      </div>
    </div>
  )
}
