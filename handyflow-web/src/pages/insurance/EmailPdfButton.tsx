// "Email it": sends one of the Insurance PDFs to one address, from the business's own name.
import { useState } from "react"
import { useMutation } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, ErrorLine, muted } from "../projects/tabs/pmKit"
import { mailProblem, mailRequest } from "./insurance.logic"
import { Input, Pick } from "./parts"

export interface MailDoc { path: string; label: string }

/** `docs`: the PDFs that can be sent, each with the address path to post to (after the base). Hidden from people who may not export. */
export function EmailPdfButton({ base, docs, label = "Email a PDF…" }: { base: string; docs: MailDoc[]; label?: string }) {
  const allowed = usePermissions(["INSURANCE_EXPORT", "INSURANCE_MANAGE", "INSURANCE_ADMIN"])
  const [open, setOpen] = useState(false)
  const [path, setPath] = useState(docs[0]?.path ?? "")
  const [to, setTo] = useState(""), [message, setMessage] = useState(""), [err, setErr] = useState("")
  const problem = mailProblem(to, message)
  const send = useMutation({
    mutationFn: () => apiClient.post(`${base}${path}`, mailRequest(to, message)),
    onSuccess: () => { toast.success(`Sent to ${to.trim()}`); setOpen(false); setTo(""); setMessage("") },
    onError: async e => setErr(await errorText(e, "Could not send the email")),
  })
  if (!allowed || docs.length === 0) return null
  const chosen = docs.some(d => d.path === path) ? path : docs[0].path
  return (
    <>
      <Btn onClick={() => { setPath(chosen); setErr(""); setOpen(true) }}>{label}</Btn>
      {open && (
        <Dialog title="Email a PDF" onClose={() => setOpen(false)} width={520}
          footer={<><Btn onClick={() => setOpen(false)}>Cancel</Btn><Btn kind="primary" disabled={!!problem || send.isPending} onClick={() => { setErr(""); send.mutate() }}>{send.isPending ? "Sending…" : "Send"}</Btn></>}>
          {docs.length > 1 && <Pick label="Which document" value={chosen} onChange={setPath} options={docs.map(d => [d.path, d.label] as const)} />}
          <Input label="Send to" type="email" value={to} onChange={setTo} autoFocus maxLength={254} hint="One email address" />
          <Input label="Message (optional)" value={message} onChange={setMessage} maxLength={1000} />
          <div style={muted}>It is sent from your business's name with the PDF attached, and noted in the history.</div>
          {problem && to !== "" && <div style={muted}>{problem}</div>}
          {err && <ErrorLine text={err} />}
        </Dialog>)}
    </>
  )
}
