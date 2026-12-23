// Files kept against a policy. Private until staff share them with the client's link.
import { useRef, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, ErrorLine, Pill, inp, muted } from "../projects/tabs/pmKit"
import { downloadPdf } from "../insurance/pdfDownload"
import { BASE } from "./lookups"
import { DOC_TYPES, SHARE_NOTE, docTypeLabel, fileProblem, fileSize, shareLabel, type PolicyDoc } from "./clientlink.logic"

const unwrap = <T,>(r: any) => ((r.data as any)?.data ?? r.data) as T

export default function PolicyDocsPanel({ policyId }: { policyId: string }) {
  const canWrite = usePermissions(["INSURANCEBROKERAGE_MANAGE", "INSURANCEBROKERAGE_ADMIN"])
  const qc = useQueryClient()
  const url = `${BASE}/policies/${policyId}/documents`, key = ["ib-policy-docs", policyId]
  const [file, setFile] = useState<File | null>(null), [type, setType] = useState("OTHER"), [err, setErr] = useState("")
  const input = useRef<HTMLInputElement>(null)
  const docs = useQuery({ queryKey: key, retry: false, queryFn: async () => unwrap<PolicyDoc[]>(await apiClient.get(url)) ?? [] })
  const refresh = () => qc.invalidateQueries({ queryKey: key })
  const onError = async (e: unknown) => toast.error(await errorText(e, "That did not work"))
  const up = useMutation({
    mutationFn: () => { const fd = new FormData(); fd.append("file", file as File); fd.append("docType", type); return apiClient.post(url, fd) },
    onSuccess: () => { toast.success("File added"); setFile(null); setErr(""); if (input.current) input.current.value = ""; refresh() },
    onError: async e => setErr(await errorText(e, "Could not upload the file")),
  })
  const share = useMutation({ mutationFn: (v: { id: string; shared: boolean }) => apiClient.put(`${url}/${v.id}/shared`, { shared: v.shared }), onSuccess: refresh, onError })
  const del = useMutation({ mutationFn: (id: string) => apiClient.delete(`${url}/${id}`), onSuccess: () => { toast.success("File removed"); refresh() }, onError })
  const problem = file ? fileProblem(file.name, file.size) : ""
  return (
    <div style={{ margin: "14px 0 4px" }}>
      <div style={{ fontSize: 13, fontWeight: 700 }}>Files</div>
      {docs.isError ? <ErrorLine text="Could not load the files." />
        : (docs.data ?? []).length === 0 ? <div style={{ ...muted, padding: "5px 0" }}>{docs.isLoading ? "Loading…" : "No files yet."}</div>
        : (docs.data ?? []).map(d => (
          <div key={d.id} style={{ display: "flex", gap: 8, alignItems: "center", padding: "4px 0", fontSize: 13, flexWrap: "wrap" }}>
            <Pill tone={d.sharedWithClient ? "info" : "neutral"}>{shareLabel(d)}</Pill>
            <a href="#" onClick={e => { e.preventDefault(); downloadPdf(`${url}/${d.id}`, d.fileName) }}>{d.fileName}</a>
            <span style={muted}>{docTypeLabel(d.docType)} · {fileSize(d.sizeBytes)}</span>
            {canWrite && <Btn small disabled={share.isPending} onClick={() => share.mutate({ id: d.id, shared: !d.sharedWithClient })}>{d.sharedWithClient ? "Stop sharing" : "Share with client"}</Btn>}
            {canWrite && <Btn small disabled={del.isPending} onClick={() => { if (window.confirm("Remove this file?")) del.mutate(d.id) }}>Remove</Btn>}
          </div>))}
      {canWrite && (
        <div style={{ marginTop: 6 }}>
          <div style={{ display: "flex", gap: 6, alignItems: "center", flexWrap: "wrap" }}>
            <select value={type} onChange={e => setType(e.target.value)} style={{ ...inp, width: 170 }} aria-label="File type">{DOC_TYPES.map(t => <option key={t} value={t}>{docTypeLabel(t)}</option>)}</select>
            <input ref={input} type="file" aria-label="Choose a file" onChange={e => { setFile(e.target.files?.[0] ?? null); setErr("") }} />
            <Btn small disabled={!file || !!problem || up.isPending} onClick={() => { setErr(""); up.mutate() }}>{up.isPending ? "Adding…" : "Add"}</Btn>
          </div>
          <div style={{ ...muted, marginTop: 4 }}>{SHARE_NOTE}</div>
          {problem && <ErrorLine text={problem} />}
          {err && <ErrorLine text={err} />}
        </div>)}
    </div>
  )
}
