// The VAT rate added to new commission invoices. Admins only. Zero until set; the treatment is for the brokerage's own tax adviser to confirm.
import { useEffect, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, ErrorLine, card, muted } from "../projects/tabs/pmKit"
import { Input } from "../insurance/parts"
import { BASE } from "./lookups"
import { vatRateProblem } from "./commission.logic"
import { adviserScopeNote } from "./adviser.logic"
import { CREDIT_ON_CANCEL_NOTE } from "./commission.logic"
import { OwnVatNote } from "../../components/vat/VatNotes"

export default function VatSetting() {
  const qc = useQueryClient()
  const isAdmin = usePermissions(["INSURANCEBROKERAGE_ADMIN"])
  const { data } = useQuery({ queryKey: ["ib-settings"], enabled: isAdmin, queryFn: async () => (await apiClient.get(`${BASE}/settings`)).data as { vatRatePct: number; clientInvoiceOnActivation: boolean; adviserScopeOn: boolean; creditOnCancel: boolean; unassignedClients: number } })
  const [rate, setRate] = useState(""), [err, setErr] = useState(""), [invoiceOn, setInvoiceOn] = useState(true), [scopeOn, setScopeOn] = useState(false), [creditOn, setCreditOn] = useState(false)
  useEffect(() => { if (data) { setRate(String(data.vatRatePct)); setInvoiceOn(data.clientInvoiceOnActivation); setScopeOn(data.adviserScopeOn); setCreditOn(!!data.creditOnCancel) } }, [data])
  const save = useMutation({
    mutationFn: () => apiClient.put(`${BASE}/settings`, { vatRatePct: Number(rate), clientInvoiceOnActivation: invoiceOn, adviserScopeOn: scopeOn, creditOnCancel: creditOn }),
    onSuccess: () => { toast.success("Settings saved"); qc.invalidateQueries({ queryKey: ["ib-settings"] }) },
    onError: async e => setErr(await errorText(e, "Could not save the settings")),
  })
  if (!isAdmin) return null
  const problem = vatRateProblem(rate)
  return (
    <div style={{ ...card, marginBottom: 12 }}>
      <div style={{ fontWeight: 700, marginBottom: 4 }}>Commission invoice settings</div>
      <div style={{ ...muted, marginBottom: 10, lineHeight: 1.5 }}>Added to commission invoices raised from now on. Leave at 0 until your tax adviser has confirmed how VAT applies to your commission. Invoices already raised are not changed.</div>
      <OwnVatNote but="INSURANCE_COMMISSION" />
      <div style={{ display: "flex", gap: 10, alignItems: "flex-end", flexWrap: "wrap" }}>
        <Input label="VAT rate (%)" type="number" min="0" max="100" step="0.01" value={rate} onChange={v => { setRate(v); setErr("") }} />
        <Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Save"}</Btn>
      </div>
      <label style={{ display: "flex", gap: 8, alignItems: "flex-start", marginTop: 12, fontSize: 13 }}>
        <input type="checkbox" checked={invoiceOn} onChange={e => setInvoiceOn(e.target.checked)} style={{ marginTop: 3 }} />
        <span>Raise a commission invoice to the client when a policy is activated or renewed. Turn this off if the insurer pays your commission. Expected commission is recorded either way.</span>
      </label>
      <label style={{ display: "flex", gap: 8, alignItems: "flex-start", marginTop: 12, fontSize: 13 }}>
        <input type="checkbox" checked={scopeOn} onChange={e => setScopeOn(e.target.checked)} style={{ marginTop: 3 }} />
        <span>Limit advisers to the clients they look after. {adviserScopeNote(scopeOn, data?.unassignedClients ?? 0)} Set each client's adviser on the Clients tab first.</span>
      </label>
      <label style={{ display: "flex", gap: 8, alignItems: "flex-start", marginTop: 12, fontSize: 13 }}>
        <input type="checkbox" checked={creditOn} onChange={e => setCreditOn(e.target.checked)} style={{ marginTop: 3 }} aria-label="Credit on cancel" />
        <span>{CREDIT_ON_CANCEL_NOTE}</span>
      </label>
      {problem && rate !== "" && <div style={muted}>{problem}</div>}
      {err && <ErrorLine text={err} />}
    </div>
  )
}
