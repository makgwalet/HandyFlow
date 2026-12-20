// Owner bank details: a new or changed account waits for a second person, then payouts wait 24 hours (PR-26).
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { ownerBankApi } from "../../api/propertyOwnerBank.api"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { Btn, Banner, Pill, Table, th, td } from "./ui"
import { day } from "./format"

export default function OwnerBankPanel() {
  const qc = useQueryClient()
  const canDecide = usePermission("PROPERTY_APPROVE") || usePermission("PROPERTY_ADMIN")
  const canSee = canDecide || usePermission("PROPERTY_FINANCE")
  const q = useQuery({ queryKey: ["owner-bank"], queryFn: ownerBankApi.status, enabled: canSee })
  const decide = useMutation({
    mutationFn: (v: { id: string; approve: boolean }) => ownerBankApi.decide(v.id, v.approve, ""),
    onSuccess: (_d, v) => { toast.success(v.approve ? "Approved. Payouts to this owner wait 24 hours if the account changed." : "Rejected."); qc.invalidateQueries({ queryKey: ["owner-bank"] }) },
    onError: e => toast.error(errorMessage(e, "That did not work.")),
  })
  const rows = (q.data ?? []).filter(r => r.pending || r.holdUntil)
  if (!canSee || rows.length === 0) return null
  return (
    <div style={{ marginBottom: 16 }}>
      <Banner tone="warn">Bank details for these owners are waiting for approval, or were changed recently. A second person must approve a new or changed account, and the owner cannot be paid until they do.</Banner>
      <Table>
        <thead><tr><th style={th}>Owner</th><th style={th}>On file</th><th style={th}>Asked for</th><th style={th}></th></tr></thead>
        <tbody>{rows.map(r => (
          <tr key={r.ownerId}>
            <td style={td}>{r.owner}</td>
            <td style={td}>{r.accountLast4 ? `${r.bankName ?? ""} ····${r.accountLast4}` : "No account yet"}{r.holdUntil && new Date(r.holdUntil) > new Date() && <div><Pill tone="warn">Payouts wait until {day(r.holdUntil)}</Pill></div>}</td>
            <td style={td}>{r.pending ? `${r.pending.bankName ?? r.bankName ?? ""} ${r.pending.branchCode ?? ""}${r.pending.accountLast4 ? ` ····${r.pending.accountLast4}` : " (same account number)"}` : ""}</td>
            <td style={td}>{r.pending && canDecide && <div style={{ display: "flex", gap: 6 }}>
              <Btn disabled={decide.isPending} onClick={() => decide.mutate({ id: r.pending!.id, approve: true })}>Approve</Btn>
              <Btn kind="ghost" disabled={decide.isPending} onClick={() => decide.mutate({ id: r.pending!.id, approve: false })}>Reject</Btn></div>}</td>
          </tr>))}</tbody>
      </Table>
    </div>
  )
}
