// Which accounts owner statements post to (PR-20). Off until chosen. Sits in the Property settings.
import { useEffect, useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { ownerGlApi } from "../../api/propertyOwnerGl.api"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { Btn, Banner, Field, inp } from "./ui"

export default function OwnerGlSettings() {
  const qc = useQueryClient()
  const can = usePermission("PROPERTY_SETUP") || usePermission("PROPERTY_ADMIN")
  const q = useQuery({ queryKey: ["property-owner-gl"], queryFn: ownerGlApi.settings })
  const [v, setV] = useState({ enabled: false, payableCode: "", commissionCode: "", expenseCode: "", reclassCode: "" })
  useEffect(() => {
    const s = q.data
    if (s) setV({ enabled: s.enabled, payableCode: s.payableCode ?? "", commissionCode: s.commissionCode ?? "", expenseCode: s.expenseCode ?? "", reclassCode: s.reclassCode ?? "" })
  }, [q.data])
  const save = useMutation({
    mutationFn: () => ownerGlApi.save(v),
    onSuccess: () => { toast.success("Saved."); qc.invalidateQueries({ queryKey: ["property-owner-gl"] }) },
    onError: e => toast.error(errorMessage(e, "That was not saved.")),
  })
  const s = q.data
  if (!s) return null
  const set = (k: keyof typeof v) => (e: React.ChangeEvent<HTMLInputElement>) => setV({ ...v, [k]: e.target.value })
  return (
    <div style={{ marginTop: 24 }}>
      <h4 style={{ margin: "0 0 8px" }}>Owner statements in the ledger</h4>
      <Banner tone="info">When on, an issued statement moves the owner's rent out of rent income into "owners payable", takes your commission and its VAT to income, and recovers the costs you paid for the owner.
        Marking it paid moves the payout from owners payable to the bank. Each journal posts once and can be tried again if it fails.</Banner>
      <label style={{ display: "flex", gap: 8, alignItems: "center", margin: "10px 0", fontSize: 13 }}>
        <input type="checkbox" aria-label="Post owner statements" checked={v.enabled} disabled={!can} onChange={e => setV({ ...v, enabled: e.target.checked })} /> Post owner statements to the ledger</label>
      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(220px, 1fr))", gap: 10 }}>
        <Field label="Owners payable account" hint="A liability account, for money held for owners."><input aria-label="Owners payable account" style={inp} value={v.payableCode} disabled={!can} onChange={set("payableCode")} /></Field>
        <Field label="Commission income account"><input aria-label="Commission income account" style={inp} value={v.commissionCode} disabled={!can} onChange={set("commissionCode")} /></Field>
        <Field label="Costs recovered account" hint="Where costs you paid for owners are recovered."><input aria-label="Costs recovered account" style={inp} value={v.expenseCode} disabled={!can} onChange={set("expenseCode")} /></Field>
        <Field label="Rent income account to reduce" hint={`Leave empty to use ${s.rentCode ?? "the rent income account"}.`}><input aria-label="Rent income account to reduce" style={inp} value={v.reclassCode} disabled={!can} onChange={set("reclassCode")} /></Field>
      </div>
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>VAT on commission goes to {s.vatCode ?? "the VAT account"} (from the Property settings).</p>
      {can && <Btn disabled={save.isPending} onClick={() => save.mutate()}>Save</Btn>}
    </div>
  )
}
