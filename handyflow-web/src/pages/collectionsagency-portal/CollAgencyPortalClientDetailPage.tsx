// src/pages/collectionsagency-portal/CollAgencyPortalClientDetailPage.tsx — the accounts a client handed over, what was collected, and the trust statement. Read only.
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { useParams } from "react-router-dom"
import { collectionsClients, collectionsPortalClient as api } from "../../api/collectionsPortal.client"
import Chip, { type ChipTone } from "../../components/ui/Chip"
import StatTile from "../../components/ui/StatTile"
import { PortalFrame } from "../portal/PortalFrame"
import { useBack } from "../portal/session"
import { PortalTable } from "../portal/PortalTable"
import { day, rand, words } from "../portal/format"
import CollAgencyPortalStatement from "./CollAgencyPortalStatement"
import { lineLabel } from "./statement.logic"


interface DebtorAccount {
  id: string; accountReference: string | null; debtorName: string; originalCreditorName: string
  originalDebtAmount: number; currentBalance: number; status: string; placedDate: string; closedDate: string | null
}
interface TrustTransaction { id: string; transactionType: string; amount: number; transactionDate: string; reference: string | null }

const TONE: Record<string, ChipTone> = { IN_PROGRESS: "info", PAYMENT_PLAN_ACTIVE: "warn", DISPUTED: "bad", RECOVERED: "ok" }
type Part = "accounts" | "statement" | "movements"
const PARTS: [Part, string][] = [["accounts", "Placed accounts"], ["statement", "Trust statement"], ["movements", "All trust movements"]]

export function CollAgencyPortalClientDetailPage() {
  const { clientId = "" } = useParams<{ clientId: string }>()
  const [part, setPart] = useState<Part>("accounts")
  const back = useBack("/collections-agency/portal")
  const name = useQuery(collectionsClients).data?.find(c => c.clientId === clientId)?.tradingName
  return (
    <PortalFrame back={back} tabs={PARTS.map(([id, label]) => ({ id, label, on: part === id, onClick: () => setPart(id) }))}>
      <div className="hf-portal-head"><h1>{name ?? "Your account"}</h1></div>
      {part === "accounts" && <Accounts clientId={clientId} />}
      {part === "statement" && clientId && <CollAgencyPortalStatement clientId={clientId} />}
      {part === "movements" && <Movements clientId={clientId} />}
    </PortalFrame>
  )
}

function Accounts({ clientId }: { clientId: string }) {
  const q = useQuery<DebtorAccount[]>({ queryKey: ["ca-portal-debtor-accounts", clientId], enabled: !!clientId,
    queryFn: async () => (await api.get(`/api/v1/collections-agency/portal/clients/${clientId}/debtor-accounts`)).data ?? [] })
  const list = q.data ?? []
  return (
    <>
      {list.length > 0 && <div className="hf-portal-tiles">
        <StatTile label="Still outstanding" value={rand(list.reduce((s, a) => s + (a.currentBalance || 0), 0))} hint={`${list.length} ${list.length === 1 ? "account" : "accounts"} placed`} />
        <StatTile label="On accounts recovered in full" value={rand(list.filter(a => a.status === "RECOVERED").reduce((s, a) => s + (a.originalDebtAmount || 0), 0))} tone="ok" />
      </div>}
      <PortalTable query={q} rows={list} what="Your accounts" empty="No accounts are placed yet" emptyText="Accounts that you hand over to the agency appear here." id={a => a.id}
        head={["Debtor", "Placed", "Status", "Handed over", "Balance now"]} numbers={[3, 4]}
        cells={a => [<><strong>{a.debtorName}</strong>{a.accountReference && <span className="sub">{a.accountReference}</span>}</>, day(a.placedDate), <Chip tone={TONE[a.status] ?? "neutral"}>{words(a.status)}</Chip>,
          rand(a.originalDebtAmount), <strong>{rand(a.currentBalance)}</strong>]} />
    </>
  )
}

function Movements({ clientId }: { clientId: string }) {
  const q = useQuery<TrustTransaction[]>({ queryKey: ["ca-portal-trust", clientId], enabled: !!clientId,
    queryFn: async () => (await api.get(`/api/v1/collections-agency/portal/clients/${clientId}/trust-statement`)).data ?? [] })
  return <PortalTable query={q} rows={q.data} what="The movements" empty="No trust movements yet" id={t => t.id} head={["Date", "What", "Reference", "Amount"]} numbers={[3]}
    cells={t => [day(t.transactionDate), lineLabel(t.transactionType), t.reference ?? "—", `${t.transactionType === "RECEIPT" ? "+" : "−"}${rand(t.amount)}`]} />
}
