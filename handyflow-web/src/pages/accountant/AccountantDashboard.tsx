// src/pages/accountant/AccountantDashboard.tsx
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { AlertTriangle, Calendar, ArrowRight, TrendingUp, FileText } from "lucide-react"

const fmtR = (n: any) => `R ${Number(n ?? 0).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}`
const fmtD = (d: any) => d ? new Date(d).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" }) : "—"

const DEADLINE_COLOR: Record<string, string> = {
  VAT201: "var(--hf-accent-text)", ITR14: "var(--hf-info-text)", ITR12: "var(--hf-violet-text)", ITR12T: "var(--hf-violet-text)",
  EMP201: "var(--hf-warning-text)", EMP501: "var(--hf-orange-text)", IRP6_P1: "var(--hf-success-text-strong)",
  IRP6_P2: "var(--hf-success-text-strong)", CIPC_RETURN: "var(--hf-text-muted)", OTHER: "var(--hf-text-faint)",
}

export default function AccountantDashboard({ onNavigate }: { onNavigate: (section: string) => void }) {
  const { data: dash } = useQuery<any>({
    queryKey: ["accountant-dashboard"],
    queryFn: async () => { const r = await apiClient.get("/api/v1/accountant/dashboard"); return r.data?.data ?? r.data },
  })

  if (!dash) return <div style={{ textAlign: "center", padding: 40, color: "var(--hf-text-faint)" }}>Loading...</div>

  const urgent    = (dash.urgentDeadlines ?? []) as any[]
  const invoices  = (dash.outstandingInvoices ?? []) as any[]

  return (
    <div>
      {/* Alert banner */}
      {dash.overdueFilings > 0 && (
        <div style={{ marginBottom: 20, padding: "14px 18px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 10, display: "flex", alignItems: "center", gap: 10 }}>
          <AlertTriangle size={16} style={{ color: 'var(--hf-danger-text)' }} />
          <span style={{ fontWeight: 700, fontSize: 14, color: "var(--hf-danger-text)" }}>{dash.overdueFilings} overdue SARS filing{dash.overdueFilings !== 1 ? "s" : ""} — immediate action required</span>
          <button onClick={() => onNavigate("deadlines")} style={{ marginLeft: "auto", display: "flex", alignItems: "center", gap: 4, fontSize: 12, color: "var(--hf-danger-text)", background: "none", border: "none", cursor: "pointer", fontWeight: 700 }}>
            View <ArrowRight size={13} />
          </button>
        </div>
      )}

      <div style={{ display: "grid", gridTemplateColumns: "1fr 300px", gap: 20 }}>
        <div>
          {/* Urgent deadlines — next 7 days */}
          <div style={{ marginBottom: 24 }}>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 14 }}>
              <div style={{ display: "flex", alignItems: "center", gap: 7 }}>
                <Calendar size={14} style={{ color: 'var(--hf-danger-text)' }} />
                <span style={{ fontWeight: 700, fontSize: 14, color: "var(--hf-text)" }}>Due within 7 days</span>
              </div>
              <button onClick={() => onNavigate("deadlines")}
                style={{ display: "flex", alignItems: "center", gap: 4, fontSize: 12, color: "var(--hf-primary-text)", background: "none", border: "none", cursor: "pointer", fontWeight: 600 }}>
                All deadlines <ArrowRight size={13} />
              </button>
            </div>
            {urgent.length === 0 ? (
              <div style={{ padding: "20px", border: "1px dashed var(--hf-border)", borderRadius: 10, color: "var(--hf-text-faint)", fontSize: 13, textAlign: "center" as const }}>
                No filings due in the next 7 days
              </div>
            ) : (
              <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
                {urgent.map((d: any) => {
                  const color = DEADLINE_COLOR[d.deadlineType] ?? "var(--hf-text-muted)"
                  const overdue = d.daysUntilDue < 0
                  return (
                    <div key={d.id} style={{ display: "flex", alignItems: "center", justifyContent: "space-between", padding: "11px 16px", border: `1px solid ${overdue ? "var(--hf-danger-border)" : "var(--hf-border)"}`, borderLeft: `3px solid ${overdue ? "var(--hf-danger)" : color}`, borderRadius: 8, background: overdue ? "var(--hf-danger-soft)" : "var(--hf-surface)" }}>
                      <div>
                        <div style={{ display: "flex", alignItems: "center", gap: 7, marginBottom: 3 }}>
                          <span style={{ background: `color-mix(in srgb, ${color} 9%, transparent)`, color, padding: "1px 8px", borderRadius: 20, fontSize: 11, fontWeight: 700 }}>{d.deadlineType}</span>
                          <span style={{ fontWeight: 600, fontSize: 13, color: "var(--hf-text)" }}>{d.clientName}</span>
                        </div>
                        <div style={{ fontSize: 11, color: "var(--hf-text-muted)" }}>
                          {d.periodMonth ? `${d.periodMonth}/${d.periodYear}` : d.periodYear} · Due {fmtD(d.adjustedDueDate)}
                        </div>
                      </div>
                      <div style={{ textAlign: "right" as const, flexShrink: 0, marginLeft: 12 }}>
                        <div style={{ fontWeight: 700, fontSize: 14, color: overdue ? "var(--hf-danger-text)" : "var(--hf-warning-text)" }}>
                          {overdue ? `${Math.abs(d.daysUntilDue)}d overdue` : `${d.daysUntilDue}d`}
                        </div>
                      </div>
                    </div>
                  )
                })}
              </div>
            )}
          </div>

          {/* Outstanding invoices */}
          {invoices.length > 0 && (
            <div>
              <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 14 }}>
                <div style={{ display: "flex", alignItems: "center", gap: 7 }}>
                  <FileText size={14} style={{ color: 'var(--hf-info-text)' }} />
                  <span style={{ fontWeight: 700, fontSize: 14, color: "var(--hf-text)" }}>Outstanding invoices</span>
                </div>
                <button onClick={() => onNavigate("billing")}
                  style={{ display: "flex", alignItems: "center", gap: 4, fontSize: 12, color: "var(--hf-primary-text)", background: "none", border: "none", cursor: "pointer", fontWeight: 600 }}>
                  View all <ArrowRight size={13} />
                </button>
              </div>
              <div style={{ display: "flex", flexDirection: "column", gap: 7 }}>
                {invoices.slice(0, 5).map((f: any) => (
                  <div key={f.id} style={{ display: "flex", justifyContent: "space-between", alignItems: "center", padding: "10px 14px", border: "1px solid var(--hf-info-border)", borderLeft: "3px solid var(--hf-info)", borderRadius: 8, background: "var(--hf-surface-muted)" }}>
                    <div>
                      <div style={{ fontWeight: 600, fontSize: 13, color: "var(--hf-text)" }}>{f.clientName}</div>
                      <div style={{ fontSize: 11, color: "var(--hf-text-muted)" }}>{f.invoiceNumber} · Due {fmtD(f.dueDate)}{f.daysOverdue > 0 && ` · ${f.daysOverdue}d overdue`}</div>
                    </div>
                    <div style={{ fontWeight: 700, fontSize: 13, color: f.daysOverdue > 0 ? "var(--hf-danger-text)" : "var(--hf-info-text)" }}>{fmtR(f.total)}</div>
                  </div>
                ))}
              </div>
            </div>
          )}
        </div>

        {/* Sidebar */}
        <div style={{ display: "flex", flexDirection: "column", gap: 14 }}>
          <div style={{ background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 18 }}>
            <div style={{ fontWeight: 700, fontSize: 13, color: "var(--hf-text)", marginBottom: 14, display: "flex", alignItems: "center", gap: 7 }}>
              <TrendingUp size={14} style={{ color: 'var(--hf-primary-text)' }} /> Practice summary
            </div>
            {[
              { l: "Total clients",          v: dash.totalClients },
              { l: "High-risk clients",      v: dash.highRiskClients,     color: dash.highRiskClients > 0 ? "var(--hf-danger-text)" : "var(--hf-success-text-strong)" },
              { l: "FICA incomplete",        v: dash.ficaIncompleteClients, color: dash.ficaIncompleteClients > 0 ? "var(--hf-warning-text)" : "var(--hf-success-text-strong)" },
              { l: "Filings this month",     v: dash.deadlinesThisMonth },
              { l: "Pending (30 days)",      v: dash.pendingFilingsNext30Days },
            ].map(r => (
              <div key={r.l} style={{ display: "flex", justifyContent: "space-between", marginBottom: 10, fontSize: 13 }}>
                <span style={{ color: "var(--hf-text-muted)" }}>{r.l}</span>
                <span style={{ fontWeight: 700, color: (r as any).color ?? "var(--hf-text)" }}>{r.v}</span>
              </div>
            ))}
          </div>

          <div>
            <div style={{ fontSize: 12, fontWeight: 700, color: "var(--hf-text-muted)", textTransform: "uppercase" as const, letterSpacing: "0.06em", marginBottom: 10 }}>Quick actions</div>
            {[
              { label: "Add client",       tab: "clients"   },
              { label: "Log time",         tab: "time"      },
              { label: "View deadlines",   tab: "deadlines" },
              { label: "Create fee note",  tab: "billing"   },
            ].map(a => (
              <button key={a.label} onClick={() => onNavigate(a.tab)}
                style={{ width: "100%", marginBottom: 8, padding: "10px 14px", background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 9, fontSize: 13, fontWeight: 600, color: "var(--hf-primary-text)", cursor: "pointer", textAlign: "left" as const, display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                {a.label} <ArrowRight size={13} />
              </button>
            ))}
          </div>

          {/* SARS compliance note */}
          <div style={{ padding: "14px 16px", background: "var(--hf-info-soft)", border: "1px solid var(--hf-info-border)", borderRadius: 10 }}>
            <div style={{ fontWeight: 700, fontSize: 12, color: "var(--hf-info-text)", marginBottom: 6 }}>SARS penalty rates 2026</div>
            <div style={{ fontSize: 12, color: "var(--hf-info-text-strong)", lineHeight: 1.7 }}>
              VAT201 late: 10% + interest at repo + 6.5%<br/>
              EMP201 late: 10% + up to 200% on PAYE<br/>
              ITR14 late: R250/month + 20% on tax due
            </div>
          </div>
        </div>
      </div>
    </div>
  )
}
