import { useRef, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { Paperclip, Download, Trash2 } from "lucide-react"
import { apiClient } from "../../api/client"
import { ACCEPT, MAX_PER_JOURNAL, asList, canRemove, errorText, fileProblem, sizeText, typeFor } from "./journalAttachments.logic"

const base = (id: string) => `/api/v1/accounting/journal-entries/${id}/attachments`

/** The supporting documents on one journal: list, download, attach (any status) and remove (drafts only). */
export default function JournalAttachments({ journalId, status, canManage }: { journalId: string; status: string; canManage: boolean }) {
  const qc = useQueryClient()
  const input = useRef<HTMLInputElement>(null)
  const [error, setError] = useState("")

  const { data, isLoading, isError } = useQuery({
    queryKey: ["journal-attachments", journalId],
    queryFn: async () => asList((await apiClient.get(base(journalId))).data?.data),
  })
  const list = data ?? []
  const refresh = () => qc.invalidateQueries({ queryKey: ["journal-attachments", journalId] })

  const add = useMutation({
    mutationFn: async (file: File) => {
      const fd = new FormData()
      fd.append("file", new File([file], file.name, { type: typeFor(file) }))
      return apiClient.post(base(journalId), fd, { headers: { "Content-Type": "multipart/form-data" } })
    },
    onSuccess: () => { setError(""); refresh() },
    onError: (e: unknown) => setError(errorText(e, "The file could not be attached. Try again.")),
  })

  const remove = useMutation({
    mutationFn: (id: string) => apiClient.delete(`${base(journalId)}/${id}`),
    onSuccess: () => { setError(""); refresh() },
    onError: (e: unknown) => setError(errorText(e, "The attachment could not be removed.")),
  })

  async function download(id: string, name: string) {
    try {
      const res = await apiClient.get(`${base(journalId)}/${id}/download`, { responseType: "blob" })
      const url = URL.createObjectURL(new Blob([res.data]))
      const a = document.createElement("a")
      a.href = url; a.download = name
      document.body.appendChild(a); a.click(); a.remove()
      URL.revokeObjectURL(url)
    } catch {
      setError("The file could not be downloaded. Try again.")
    }
  }

  function chosen(files: FileList | null) {
    const file = files?.[0]
    if (input.current) input.current.value = ""
    if (!file) return
    const problem = fileProblem(file, list.length)
    if (problem) { setError(problem); return }
    setError("")
    add.mutate(file)
  }

  return (
    <div style={{ marginTop: 16 }}>
      <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between", marginBottom: 8 }}>
        <div style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-text-faint)", letterSpacing: "0.06em" }}>SUPPORTING DOCUMENTS</div>
        {canManage && list.length < MAX_PER_JOURNAL && (
          <>
            <input ref={input} type="file" accept={ACCEPT} aria-label="Attach a document" style={{ display: "none" }}
              onChange={e => chosen(e.target.files)} />
            <button type="button" onClick={() => input.current?.click()} disabled={add.isPending}
              style={{ display: "flex", alignItems: "center", gap: 5, background: "none", border: "1px solid var(--hf-border)", borderRadius: 7,
                padding: "4px 10px", fontSize: 12, fontWeight: 600, cursor: "pointer", color: "var(--hf-text-secondary)" }}>
              <Paperclip size={12} /> {add.isPending ? "Attaching…" : "Attach a document"}
            </button>
          </>
        )}
      </div>
      {error && <div role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)", marginBottom: 6 }}>{error}</div>}
      {isLoading ? <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>Loading…</div>
        : isError ? <div role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>The documents could not be loaded.</div>
        : list.length === 0 ? <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>No documents attached.</div>
        : (
          <ul style={{ listStyle: "none", margin: 0, padding: 0 }}>
            {list.map(a => (
              <li key={a.id} style={{ display: "flex", alignItems: "center", gap: 10, padding: "5px 0", fontSize: 13 }}>
                <span style={{ color: "var(--hf-text)", fontWeight: 600 }}>{a.fileName}</span>
                <span style={{ color: "var(--hf-text-faint)", fontSize: 12 }}>{sizeText(a.sizeBytes)}</span>
                <button type="button" aria-label={`Download ${a.fileName}`} onClick={() => download(a.id, a.fileName)}
                  style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-primary-text)" }}><Download size={14} /></button>
                {canRemove(status, canManage) && (
                  <button type="button" aria-label={`Remove ${a.fileName}`} disabled={remove.isPending} onClick={() => remove.mutate(a.id)}
                    style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-danger-text)" }}><Trash2 size={14} /></button>
                )}
              </li>
            ))}
          </ul>
        )}
      {status !== "DRAFT" && list.length > 0 && (
        <div style={{ fontSize: 11, color: "var(--hf-text-faint)", marginTop: 4 }}>Documents on a posted journal are kept as part of the record.</div>
      )}
    </div>
  )
}
