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

export default function VatSetting() {
  const qc = useQueryClient()
  const isAdmin = usePermissions(["INSURANCEBROKERAGE_ADMIN"])
  const { data } = useQuery({ queryKey: ["ib-settings"], enabled: isAdmin, queryFn: async () => (await apiClient.get(`${BASE}/settings`)).data as { vatRatePct: number } })
  const [rate, setRate] = useState(""), [err, setErr] = useState("")
  useEffect(() => { if (data) setRate(String(data.vatRatePct)) }, [data])
  const save = useMutation({
    mutationFn: () => apiClient.put(`${BASE}/settings`, { vatRatePct: Number(rate) }),
    onSuccess: () => { toast.success("VAT rate saved"); qc.invalidateQueries({ queryKey: ["ib-settings"] }) },
    onError: async e => setErr(await errorText(e, "Could not save the VAT rate")),
  })
  if (!isAdmin) return null
  const problem = vatRateProblem(rate)
  return (
    <div style={{ ...card, marginBottom: 12 }}>
      <div style={{ fontWeight: 700, marginBottom: 4 }}>VAT on commission invoices</div>
      <div style={{ ...muted, marginBottom: 10, lineHeight: 1.5 }}>Added to commission invoices raised from now on. Leave at 0 until your tax adviser has confirmed how VAT applies to your commission. Invoices already raised are not changed.</div>
      <div style={{ display: "flex", gap: 10, alignItems: "flex-end", flexWrap: "wrap" }}>
        <Input label="VAT rate (%)" type="number" min="0" max="100" step="0.01" value={rate} onChange={v => { setRate(v); setErr("") }} />
        <Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Save"}</Btn>
      </div>
      {problem && rate !== "" && <div style={muted}>{problem}</div>}
      {err && <ErrorLine text={err} />}
    </div>
  )
}
