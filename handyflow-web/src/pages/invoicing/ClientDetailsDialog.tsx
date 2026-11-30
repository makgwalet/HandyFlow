// src/pages/invoicing/ClientDetailsDialog.tsx
//
// Add or correct a walk-in customer's address and VAT number on an invoice, also after it is issued.
import { useState } from "react"
import { useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { Btn, Dialog, Field, Notice, fieldStyle } from "./ui"
import { detailsError, detailsPayload, MAX_ADDRESS, type ClientDetails } from "./clientDetails.logic"

const apiMsg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? fallback

export default function ClientDetailsDialog({ invoiceId, invoiceNumber, current, onClose }: { invoiceId: string; invoiceNumber: string; current: ClientDetails | null; onClose: () => void }) {
  const qc = useQueryClient()
  const [address, setAddress] = useState(current?.address ?? "")
  const [vat, setVat] = useState(current?.vatNumber ?? "")
  const [err, setErr] = useState("")
  const save = useMutation({
    mutationFn: () => apiClient.put(`/api/v1/invoicing/invoices/${invoiceId}/client-details`, detailsPayload(address, vat)),
    onSuccess: () => {
      for (const k of [["invoice", invoiceId], ["client-details", invoiceId], ["tax-document-check", invoiceId], ["invoices"]]) qc.invalidateQueries({ queryKey: k })
      onClose()
    },
    onError: e => setErr(apiMsg(e, "Could not save the details")),
  })
  const submit = () => { const m = detailsError(address, vat); if (m) setErr(m); else { setErr(""); save.mutate() } }
  return (
    <Dialog title="Customer details" subtitle={invoiceNumber} onClose={onClose}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn variant="primary" disabled={save.isPending} onClick={submit}>{save.isPending ? "Saving..." : "Save details"}</Btn></>}>
      <div style={{ display: "grid", gap: 12 }}>
        <Notice tone="info">The invoice amounts do not change. Download or email the invoice again to send the customer the new details.</Notice>
        <Field label="Address" hint="One line per row. A tax invoice above R 5,000 must show the customer's address.">
          {fid => <textarea id={fid} rows={3} maxLength={MAX_ADDRESS} value={address} onChange={e => setAddress(e.target.value)} style={{ ...fieldStyle, resize: "vertical", fontFamily: "inherit" }} />}
        </Field>
        <Field label="VAT number (optional)" hint="10 digits, starting with 4. Leave empty if the customer is not a VAT vendor.">
          {fid => <input id={fid} value={vat} maxLength={20} onChange={e => setVat(e.target.value)} style={fieldStyle} />}
        </Field>
        {err && <Notice tone="bad">{err}</Notice>}
      </div>
    </Dialog>
  )
}
