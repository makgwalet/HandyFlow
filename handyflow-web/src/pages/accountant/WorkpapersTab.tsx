// src/pages/accountant/WorkpapersTab.tsx
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { FolderOpen, FileText, Plus, Upload, Trash2, History, X, ChevronRight } from "lucide-react"
import { fetchAllClients } from "./allClients"

const unwrap = (r: any) => { const p = r.data?.data ?? r.data; return Array.isArray(p) ? p : p?.content ?? [] }
const fmtD   = (d: any) => d ? new Date(d).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" }) : "—"
const fmtDT  = (d: any) => d ? new Date(d).toLocaleString("en-ZA") : "—"
const fmtKB  = (b: any) => b ? `${(Number(b) / 1024).toFixed(1)} KB` : "—"

const STATUS_CFG: Record<string, { label: string; color: string; bg: string }> = {
  DRAFT:      { label: "Draft",      color: "var(--hf-text-muted)", bg: "var(--hf-surface-sunken)" },
  PREPARED:   { label: "Prepared",   color: "var(--hf-info-text)", bg: "var(--hf-info-soft)" },
  REVIEWED:   { label: "Reviewed",   color: "var(--hf-violet-text)", bg: "var(--hf-violet-soft)" },
  SIGNED_OFF: { label: "Signed Off", color: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)" },
}
const NEXT_STATUS: Record<string, string> = { DRAFT: "PREPARED", PREPARED: "REVIEWED", REVIEWED: "SIGNED_OFF" }
const FOLDER_TYPES = ["TB", "RECONS", "TAX", "FS", "FICA", "GENERAL"]
const FOLDER_TYPE_LABELS: Record<string, string> = {
  TB: "Trial Balance", RECONS: "Reconciliations", TAX: "Tax", FS: "Financial Statements", FICA: "FICA", GENERAL: "General",
}
// Matches AccWorkpaperService's own ALLOWED_WORKPAPER_TYPES exactly.
const ALLOWED_TYPES = ["application/pdf", "image/jpeg", "image/jpg", "image/png",
  "application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
  "application/vnd.ms-excel", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"]
const MAX_BYTES = 10 * 1024 * 1024

/**
 * Closes the accountant module audit's "larger workpaper system" gap —
 * the frontend for AccWorkpaperController. Deliberately its own tab,
 * not folded into ClientsTab's Client Workspace modal — the
 * interactivity needed here (folder navigation, versioned upload, a
 * 4-state review workflow, audit log) is a different category from
 * that modal's simple read-only list sections.
 */
export default function WorkpapersTab() {
  const qc = useQueryClient()
  const [selClient, setSelClient] = useState("")
  const [selFolder, setSelFolder] = useState<any>(null)
  const [showNewFolder, setShowNewFolder] = useState(false)
  const [showUpload, setShowUpload] = useState(false)
  const [auditFile, setAuditFile] = useState<any>(null)
  const [error, setError] = useState("")

  const { data: clients = [] } = useQuery<any[]>({
    queryKey: ["acc-clients"],
    queryFn: async () => await fetchAllClients(),
  })

  const { data: folders = [], isLoading: foldersLoading } = useQuery<any[]>({
    queryKey: ["acc-wp-folders", selClient],
    queryFn: async () => selClient ? unwrap(await apiClient.get(`/api/v1/accountant/clients/${selClient}/workpaper-folders`)) : [],
    enabled: !!selClient,
  })

  const { data: files = [], isLoading: filesLoading } = useQuery<any[]>({
    queryKey: ["acc-wp-files", selClient, selFolder?.id],
    queryFn: async () => unwrap(await apiClient.get(`/api/v1/accountant/clients/${selClient}/workpaper-folders/${selFolder.id}/files`)),
    enabled: !!selClient && !!selFolder,
  })

  // FIX (P1 backlog): restoreFile() has always existed server-side to
  // undo a soft-delete, but this tab never showed deleted files at all
  // — there was no way to discover one to restore. showDeleted toggles
  // a separate fetch (only runs when actually opened, not on every
  // folder view) rather than always fetching both lists.
  const [showDeleted, setShowDeleted] = useState(false)
  const { data: deletedFiles = [], isLoading: deletedLoading } = useQuery<any[]>({
    queryKey: ["acc-wp-deleted-files", selClient, selFolder?.id],
    queryFn: async () => unwrap(await apiClient.get(`/api/v1/accountant/clients/${selClient}/workpaper-folders/${selFolder.id}/files/deleted`)),
    enabled: !!selClient && !!selFolder && showDeleted,
  })

  const restoreMut = useMutation({
    mutationFn: (fileId: string) => apiClient.post(`/api/v1/accountant/clients/${selClient}/workpaper-files/${fileId}/restore`),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["acc-wp-files", selClient, selFolder?.id] })
      qc.invalidateQueries({ queryKey: ["acc-wp-deleted-files", selClient, selFolder?.id] })
    },
    onError: (e: any) => setError(e.response?.data?.message ?? "Failed to restore file"),
  })

  const { data: auditLog = [], isLoading: auditLoading } = useQuery<any[]>({
    queryKey: ["acc-wp-audit", selClient, auditFile?.id],
    queryFn: async () => unwrap(await apiClient.get(`/api/v1/accountant/clients/${selClient}/workpaper-files/${auditFile.id}/audit`)),
    enabled: !!selClient && !!auditFile,
  })

  const NEW_FOLDER_INIT = () => ({ name: "", engagementYear: new Date().getFullYear(), folderType: "GENERAL" })
  const [folderForm, setFolderForm] = useState(NEW_FOLDER_INIT())

  const createFolderMut = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/accountant/clients/${selClient}/workpaper-folders`, {
      name: folderForm.name, parentId: null, engagementYear: folderForm.engagementYear, folderType: folderForm.folderType,
    }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["acc-wp-folders", selClient] })
      setShowNewFolder(false); setFolderForm(NEW_FOLDER_INIT()); setError("")
    },
    onError: (e: any) => setError(e.response?.data?.message ?? "Failed to create folder"),
  })

  const uploadFileMut = useMutation({
    mutationFn: (body: any) => apiClient.post(`/api/v1/accountant/clients/${selClient}/workpaper-files`, body),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["acc-wp-files", selClient, selFolder?.id] })
      setShowUpload(false); setError("")
    },
    onError: (e: any) => setError(e.response?.data?.message ?? "Failed to upload file"),
  })

  // A reviewed or signed-off file can only be sent back with a reason, and one person doing two steps in a one-person
  // practice has to say why. The server decides; when it answers 400 this asks for the reason and sends again.
  const [reasonAsk, setReasonAsk] = useState<{ fileId: string; status: string; text: string } | null>(null)
  const [reasonText, setReasonText] = useState("")
  const statusMut = useMutation({
    mutationFn: ({ fileId, status, reason }: any) =>
      apiClient.post(`/api/v1/accountant/clients/${selClient}/workpaper-files/${fileId}/status`, { status, reason }),
    onSuccess: () => {
      setReasonAsk(null); setReasonText(""); setError("")
      qc.invalidateQueries({ queryKey: ["acc-wp-files", selClient, selFolder?.id] })
    },
    onError: (e: any, vars: any) => {
      const msg = e.response?.data?.message ?? "Failed to update status"
      // The server answers 400 only when a reason is missing (the screen never sends an unknown status).
      if (e.response?.status === 400) { setReasonAsk({ fileId: vars.fileId, status: vars.status, text: msg }); return }
      setReasonAsk(null); setError(msg)
    },
  })
  const askReopen = (f: any) => {
    // Reviewed and signed-off files always need a reason, so ask before the first request.
    if (f.reviewStatus === "REVIEWED" || f.reviewStatus === "SIGNED_OFF")
      setReasonAsk({ fileId: f.id, status: "DRAFT", text: "Say why this file is being sent back (at least 10 characters). It is kept in the audit log." })
    else statusMut.mutate({ fileId: f.id, status: "DRAFT" })
  }

  const deleteMut = useMutation({
    mutationFn: (fileId: string) => apiClient.delete(`/api/v1/accountant/clients/${selClient}/workpaper-files/${fileId}`),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["acc-wp-files", selClient, selFolder?.id] }),
  })

  const handleDownload = async (file: any) => {
    const res = await apiClient.get(`/api/v1/accountant/clients/${selClient}/workpaper-files/${file.id}`, { responseType: "blob" })
    const url = window.URL.createObjectURL(res.data as Blob)
    const a = document.createElement("a")
    a.href = url; a.download = file.fileName
    document.body.appendChild(a); a.click(); a.remove()
    window.URL.revokeObjectURL(url)
  }

  const [uploadFileName, setUploadFileName] = useState("")
  const handleUpload = (file: File) => {
    setError("")
    if (!ALLOWED_TYPES.includes(file.type)) { setError("Unsupported file type — please upload a PDF, JPG, PNG, Word, or Excel document"); return }
    if (file.size > MAX_BYTES) { setError(`File is too large — maximum is ${MAX_BYTES / (1024 * 1024)}MB`); return }
    setUploadFileName(file.name)
    const reader = new FileReader()
    reader.onload = () => {
      const base64 = ((reader.result as string) || "").split(",")[1] ?? ""
      uploadFileMut.mutate({
        folderId: selFolder.id, fileName: file.name, mimeType: file.type || "application/octet-stream",
        fileSizeBytes: file.size, fileContentBase64: base64,
      })
    }
    reader.readAsDataURL(file)
  }

  const foldersByYear = (folders as any[]).reduce((acc: any, f: any) => {
    if (!acc[f.engagementYear]) acc[f.engagementYear] = []
    acc[f.engagementYear].push(f)
    return acc
  }, {})

  return (
    <div>
      <div style={{ display: "flex", gap: 10, marginBottom: 20, alignItems: "center" }}>
        <select value={selClient} onChange={e => { setSelClient(e.target.value); setSelFolder(null); setError("") }}
          style={{ padding: "8px 12px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 14, outline: "none", background: "var(--hf-surface)", minWidth: 220 }}>
          <option value="">Select a client...</option>
          {(clients as any[]).map((c: any) => <option key={c.id} value={c.id}>{c.tradingName}</option>)}
        </select>
      </div>

      {!selClient ? (
        <div style={{ textAlign: "center", padding: "60px 20px", color: "var(--hf-text-faint)" }}>
          <FolderOpen size={40} style={{ marginBottom: 12, opacity: 0.3 }} />
          <div>Select a client to view their workpapers.</div>
        </div>
      ) : (
        <div style={{ display: "grid", gridTemplateColumns: "280px 1fr", gap: 20 }}>
          <div>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 10 }}>
              <div style={{ fontSize: 12, fontWeight: 700, color: "var(--hf-text-muted)", textTransform: "uppercase" as const }}>Folders</div>
              <button onClick={() => { setShowNewFolder(true); setError("") }}
                style={{ display: "flex", alignItems: "center", gap: 4, padding: "5px 10px", background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 7, fontSize: 12, fontWeight: 600, cursor: "pointer" }}>
                <Plus size={12} /> New
              </button>
            </div>
            {foldersLoading ? (
              <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>Loading...</div>
            ) : folders.length === 0 ? (
              <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>No folders yet.</div>
            ) : (
              Object.entries(foldersByYear).sort((a, b) => Number(b[0]) - Number(a[0])).map(([year, yearFolders]: any) => (
                <div key={year} style={{ marginBottom: 14 }}>
                  <div style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-text-faint)", marginBottom: 6 }}>{year}</div>
                  {yearFolders.map((f: any) => (
                    <button key={f.id} onClick={() => setSelFolder(f)}
                      style={{ display: "flex", alignItems: "center", gap: 8, width: "100%", textAlign: "left" as const, padding: "8px 10px", marginBottom: 4, background: selFolder?.id === f.id ? "var(--hf-indigo-soft)" : "var(--hf-surface)", border: `1px solid ${selFolder?.id === f.id ? "var(--hf-primary)" : "var(--hf-border)"}`, borderRadius: 7, fontSize: 13, fontWeight: selFolder?.id === f.id ? 600 : 400, color: selFolder?.id === f.id ? "var(--hf-primary-text)" : "var(--hf-text-secondary)", cursor: "pointer" }}>
                      <FolderOpen size={14} />
                      <span style={{ flex: 1 }}>{f.name}</span>
                      {f.folderType && <span style={{ fontSize: 10, color: "var(--hf-text-faint)" }}>{f.folderType}</span>}
                    </button>
                  ))}
                </div>
              ))
            )}
          </div>

          <div>
            {!selFolder ? (
              <div style={{ textAlign: "center", padding: "60px 20px", color: "var(--hf-text-faint)" }}>
                <ChevronRight size={30} style={{ marginBottom: 10, opacity: 0.3 }} />
                <div>Select a folder to view its files.</div>
              </div>
            ) : (
              <div>
                <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 14 }}>
                  <div style={{ fontWeight: 700, fontSize: 15, color: "var(--hf-text)" }}>{selFolder.name}</div>
                  <div style={{ display: "flex", gap: 8 }}>
                    {/* FIX (P1 backlog) — see the restoreMut mutation's own comment. */}
                    <button onClick={() => setShowDeleted(v => !v)}
                      style={{ display: "flex", alignItems: "center", gap: 6, padding: "8px 14px", background: showDeleted ? "var(--hf-surface-sunken)" : "var(--hf-surface)", color: "var(--hf-text-muted)", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, fontWeight: 600, cursor: "pointer" }}>
                      <History size={14} /> {showDeleted ? "Hide" : "Show"} Deleted
                    </button>
                    <button onClick={() => { setShowUpload(true); setError("") }}
                      style={{ display: "flex", alignItems: "center", gap: 6, padding: "8px 16px", background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 8, fontSize: 13, fontWeight: 600, cursor: "pointer" }}>
                      <Upload size={14} /> Upload File
                    </button>
                  </div>
                </div>

                {filesLoading ? (
                  <div style={{ textAlign: "center", padding: 30, color: "var(--hf-text-faint)" }}>Loading...</div>
                ) : files.length === 0 ? (
                  <div style={{ textAlign: "center", padding: "40px 20px", color: "var(--hf-text-faint)" }}>
                    <FileText size={32} style={{ marginBottom: 10, opacity: 0.3 }} />
                    <div>No files in this folder yet.</div>
                  </div>
                ) : (
                  <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
                    {files.map((f: any) => {
                      const sc = STATUS_CFG[f.reviewStatus] ?? STATUS_CFG.DRAFT
                      const superseded = !!f.supersededBy
                      return (
                        <div key={f.id} style={{ padding: "12px 16px", background: superseded ? "var(--hf-surface-muted)" : "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 10, opacity: superseded ? 0.65 : 1 }}>
                          <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-start", gap: 10 }}>
                            <div>
                              <div style={{ display: "flex", alignItems: "center", gap: 8, marginBottom: 4, flexWrap: "wrap" as const }}>
                                <span style={{ fontWeight: 600, fontSize: 13, color: "var(--hf-text)" }}>{f.fileName}</span>
                                <span style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>v{f.versionNumber}</span>
                                {superseded && <span style={{ background: "var(--hf-surface-sunken)", color: "var(--hf-text-muted)", padding: "1px 8px", borderRadius: 20, fontSize: 10, fontWeight: 700 }}>SUPERSEDED</span>}
                                <span style={{ background: sc.bg, color: sc.color, padding: "1px 8px", borderRadius: 20, fontSize: 10, fontWeight: 700 }}>{sc.label}</span>
                              </div>
                              <div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>{fmtKB(f.fileSizeBytes)} · Uploaded {fmtD(f.createdAt)}</div>
                            </div>
                            <div style={{ display: "flex", gap: 6, flexShrink: 0 }}>
                              <button onClick={() => handleDownload(f)} title="Download"
                                style={{ padding: "6px 10px", background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 7, fontSize: 11, cursor: "pointer", color: "var(--hf-text-secondary)" }}>
                                Download
                              </button>
                              <button onClick={() => setAuditFile(f)} title="Audit log"
                                style={{ padding: "6px 8px", background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 7, cursor: "pointer", color: "var(--hf-text-muted)" }}>
                                <History size={13} />
                              </button>
                              {!superseded && (
                                NEXT_STATUS[f.reviewStatus] ? (
                                  <button onClick={() => statusMut.mutate({ fileId: f.id, status: NEXT_STATUS[f.reviewStatus] })}
                                    style={{ padding: "6px 12px", background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 7, fontSize: 11, fontWeight: 600, cursor: "pointer" }}>
                                    Mark {STATUS_CFG[NEXT_STATUS[f.reviewStatus]].label}
                                  </button>
                                ) : (
                                  <button onClick={() => askReopen(f)}
                                    style={{ padding: "6px 10px", background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 7, fontSize: 11, cursor: "pointer", color: "var(--hf-text-muted)" }}>
                                    Reopen
                                  </button>
                                )
                              )}
                              <button onClick={() => deleteMut.mutate(f.id)} title="Delete"
                                style={{ padding: "6px 8px", background: "var(--hf-surface)", border: "1px solid var(--hf-danger-border)", borderRadius: 7, cursor: "pointer", color: "var(--hf-danger-text)" }}>
                                <Trash2 size={13} />
                              </button>
                            </div>
                          </div>
                        </div>
                      )
                    })}
                  </div>
                )}

                {showDeleted && (
                  <div style={{ marginTop: 20, paddingTop: 16, borderTop: "1px solid var(--hf-border)" }}>
                    <div style={{ fontSize: 12, fontWeight: 700, color: "var(--hf-text-faint)", marginBottom: 10, textTransform: "uppercase" as const, letterSpacing: 0.4 }}>
                      Deleted Files
                    </div>
                    {deletedLoading ? (
                      <div style={{ textAlign: "center", padding: 20, color: "var(--hf-text-faint)" }}>Loading…</div>
                    ) : deletedFiles.length === 0 ? (
                      <div style={{ textAlign: "center", padding: 20, color: "var(--hf-text-faint)", fontSize: 13 }}>No deleted files in this folder.</div>
                    ) : (
                      <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
                        {deletedFiles.map((f: any) => (
                          <div key={f.id} style={{ display: "flex", justifyContent: "space-between", alignItems: "center", padding: "10px 14px", background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)", borderRadius: 8 }}>
                            <div style={{ display: "flex", alignItems: "center", gap: 10 }}>
                              <FileText size={16} style={{ color: "var(--hf-text-faint)" }} />
                              <div>
                                <div style={{ fontSize: 13, fontWeight: 600, color: "var(--hf-text-secondary)" }}>{f.fileName}</div>
                                <div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>v{f.versionNumber}</div>
                              </div>
                            </div>
                            <button onClick={() => restoreMut.mutate(f.id)} disabled={restoreMut.isPending} title="Restore"
                              style={{ display: "flex", alignItems: "center", gap: 6, padding: "6px 12px", background: "var(--hf-success-soft)", border: "1px solid var(--hf-success-border)", borderRadius: 7, cursor: "pointer", color: "var(--hf-success-text-strong)", fontSize: 12, fontWeight: 600 }}>
                              <History size={13} /> Restore
                            </button>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>
                )}
              </div>
            )}
          </div>
        </div>
      )}

      {error && (
        <div style={{ marginTop: 16, padding: "10px 14px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 8, fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</div>
      )}

      {showNewFolder && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000, backdropFilter: "blur(2px)" }}>
          <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 28, width: 400, boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }}>
            <h3 style={{ margin: "0 0 20px", fontSize: 16, fontWeight: 700 }}>New Folder</h3>
            <div style={{ marginBottom: 14 }}>
              <label style={{ display: "block", fontSize: 13, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 5 }}>Name *</label>
              <input autoFocus value={folderForm.name} onChange={e => setFolderForm(p => ({ ...p, name: e.target.value }))} placeholder="e.g. Bank Reconciliations"
                style={{ width: "100%", padding: "9px 12px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 14, boxSizing: "border-box" as const }} />
            </div>
            <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 10, marginBottom: 6 }}>
              <div>
                <label style={{ display: "block", fontSize: 13, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 5 }}>Engagement year</label>
                <input type="number" value={folderForm.engagementYear} onChange={e => setFolderForm(p => ({ ...p, engagementYear: parseInt(e.target.value) || new Date().getFullYear() }))}
                  style={{ width: "100%", padding: "9px 12px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 14, boxSizing: "border-box" as const }} />
              </div>
              <div>
                <label style={{ display: "block", fontSize: 13, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 5 }}>Type</label>
                <select value={folderForm.folderType} onChange={e => setFolderForm(p => ({ ...p, folderType: e.target.value }))}
                  style={{ width: "100%", padding: "9px 12px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 14, background: "var(--hf-surface)" }}>
                  {FOLDER_TYPES.map(t => <option key={t} value={t}>{FOLDER_TYPE_LABELS[t]}</option>)}
                </select>
              </div>
            </div>
            {error && <div style={{ marginTop: 12, padding: "8px 12px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 8, fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</div>}
            <div style={{ display: "flex", gap: 10, justifyContent: "flex-end", marginTop: 20 }}>
              <button onClick={() => setShowNewFolder(false)} style={{ padding: "9px 18px", border: "1px solid var(--hf-border)", borderRadius: 9, background: "var(--hf-surface)", fontSize: 14, cursor: "pointer" }}>Cancel</button>
              <button disabled={!folderForm.name || createFolderMut.isPending} onClick={() => createFolderMut.mutate()}
                style={{ padding: "9px 22px", background: !folderForm.name ? "var(--hf-text-faint)" : "var(--hf-primary)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 9, fontSize: 14, fontWeight: 700, cursor: "pointer" }}>
                {createFolderMut.isPending ? "Creating..." : "Create Folder"}
              </button>
            </div>
          </div>
        </div>
      )}

      {showUpload && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000, backdropFilter: "blur(2px)" }}>
          <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 28, width: 420, boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }}>
            <h3 style={{ margin: "0 0 6px", fontSize: 16, fontWeight: 700 }}>Upload File</h3>
            <p style={{ margin: "0 0 20px", fontSize: 13, color: "var(--hf-text-muted)" }}>
              Into <strong>{selFolder?.name}</strong>. Re-uploading the same file name creates a new version.
            </p>
            <input type="file" accept="application/pdf,image/jpeg,image/png,.doc,.docx,.xls,.xlsx"
              onChange={e => { const f = e.target.files?.[0]; if (f) handleUpload(f) }}
              disabled={uploadFileMut.isPending}
              style={{ width: "100%", fontSize: 13, marginBottom: 6 }} />
            {uploadFileMut.isPending && <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginTop: 6 }}>Uploading {uploadFileName}...</div>}
            {error && <div style={{ marginTop: 12, padding: "8px 12px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 8, fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</div>}
            <div style={{ display: "flex", justifyContent: "flex-end", marginTop: 18 }}>
              <button onClick={() => setShowUpload(false)} style={{ padding: "9px 18px", border: "1px solid var(--hf-border)", borderRadius: 9, background: "var(--hf-surface)", fontSize: 14, cursor: "pointer" }}>Close</button>
            </div>
          </div>
        </div>
      )}

      {reasonAsk && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1100, backdropFilter: "blur(2px)" }}>
          <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 24, width: 420, boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }}>
            <h3 style={{ margin: "0 0 10px", fontSize: 16, fontWeight: 700 }}>Reason needed</h3>
            <p style={{ margin: "0 0 12px", fontSize: 13, color: "var(--hf-text-secondary)" }}>{reasonAsk.text}</p>
            <textarea value={reasonText} onChange={e => setReasonText(e.target.value)} maxLength={300} rows={3}
              style={{ width: "100%", boxSizing: "border-box", padding: 10, border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, fontFamily: "inherit" }} />
            <div style={{ display: "flex", justifyContent: "flex-end", gap: 8, marginTop: 14 }}>
              <button onClick={() => { setReasonAsk(null); setReasonText("") }}
                style={{ padding: "8px 16px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", fontSize: 13, cursor: "pointer" }}>Cancel</button>
              <button disabled={reasonText.trim().length < 10 || statusMut.isPending}
                onClick={() => statusMut.mutate({ fileId: reasonAsk.fileId, status: reasonAsk.status, reason: reasonText.trim() })}
                style={{ padding: "8px 16px", border: "none", borderRadius: 8, background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", fontSize: 13, fontWeight: 600, cursor: "pointer", opacity: reasonText.trim().length < 10 ? 0.5 : 1 }}>Continue</button>
            </div>
          </div>
        </div>
      )}

      {auditFile && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000, backdropFilter: "blur(2px)" }}>
          <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 28, width: 460, maxHeight: "80vh", overflowY: "auto", boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }}>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 18 }}>
              <h3 style={{ margin: 0, fontSize: 16, fontWeight: 700 }}>Audit Log — {auditFile.fileName}</h3>
              <button onClick={() => setAuditFile(null)} style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-text-faint)" }}><X size={18} /></button>
            </div>
            {auditLoading ? (
              <div style={{ textAlign: "center", padding: 30, color: "var(--hf-text-faint)" }}>Loading...</div>
            ) : auditLog.length === 0 ? (
              <div style={{ textAlign: "center", padding: 30, color: "var(--hf-text-faint)" }}>No audit events recorded.</div>
            ) : (
              <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>
                {auditLog.map((a: any) => (
                  <div key={a.id} style={{ display: "flex", justifyContent: "space-between", padding: "8px 12px", background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)", borderRadius: 7, fontSize: 12 }}>
                    <span style={{ display: "flex", flexDirection: "column", gap: 2 }}>
                      <span style={{ fontWeight: 600 }}>{a.eventType}</span>
                      {a.note && <span style={{ color: "var(--hf-text-muted)", fontSize: 11 }}>{a.note}</span>}
                    </span>
                    <span style={{ color: "var(--hf-text-faint)" }}>{fmtDT(a.performedAt)}</span>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>
      )}
    </div>
  )
}
