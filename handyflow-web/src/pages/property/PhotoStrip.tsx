// A row of pictures with an "add a photo" button. The pictures are fetched with the sign-in (they are private), shown small and opened big on a click.
import { useEffect, useRef, useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { toast, errorMessage } from "../../store/toast.store"
import type { PhotoView } from "../../api/propertyInspections.api"
import { preparePhoto } from "./photoFile"

const unwrap = <T,>(r: { data?: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T

export function PhotoImg({ path, alt, size = 72, onOpen }: { path: string; alt: string; size?: number; onOpen?: (url: string) => void }) {
  const [url, setUrl] = useState<string | null>(null)
  useEffect(() => {
    let off = false, made: string | null = null
    apiClient.get(path, { responseType: "blob" }).then(r => { if (off) return; made = URL.createObjectURL(r.data as Blob); setUrl(made) }).catch(() => { /* leave the grey box */ })
    return () => { off = true; if (made) URL.revokeObjectURL(made) }
  }, [path])
  return url
    ? <img src={url} alt={alt} onClick={() => onOpen?.(url)} style={{ width: size, height: size, objectFit: "cover", borderRadius: 8, cursor: onOpen ? "zoom-in" : "default", border: "1px solid var(--hf-border)" }} />
    : <div aria-label={alt} style={{ width: size, height: size, borderRadius: 8, background: "var(--hf-surface-sunken)" }} />
}

export default function PhotoStrip({ listPath, canAdd, canDelete, max, extra, label = "Add a photo", onlyItem }: {
  listPath: string; canAdd: boolean; canDelete?: boolean; max: number; extra?: Record<string, string | undefined>; label?: string; onlyItem?: string
}) {
  const qc = useQueryClient(); const input = useRef<HTMLInputElement>(null)
  const [big, setBig] = useState<string | null>(null)
  const key = ["photos", listPath]
  const q = useQuery<PhotoView[]>({ queryKey: key, queryFn: async () => { const x = unwrap<PhotoView[]>(await apiClient.get(listPath)); return Array.isArray(x) ? x : [] } })
  const add = useMutation({
    mutationFn: async (picked: File) => {
      const file = await preparePhoto(picked)
      const f = new FormData(); f.append("file", file)
      for (const [k, v] of Object.entries(extra ?? {})) if (v) f.append(k, v)
      await apiClient.post(listPath, f)
    },
    onSuccess: () => { qc.invalidateQueries({ queryKey: key }); qc.invalidateQueries({ queryKey: ["inspection-report"] }) },
    onError: e => toast.error((e as { response?: unknown })?.response ? errorMessage(e, "The photo was not added.") : ((e as Error)?.message || "The photo was not added.")),
  })
  const del = useMutation({ mutationFn: (id: string) => apiClient.delete(`${listPath}/${id}`), onSuccess: () => qc.invalidateQueries({ queryKey: key }), onError: e => toast.error(errorMessage(e, "Could not remove it.")) })
  const all = q.data ?? []
  const photos = onlyItem ? all.filter(p => p.itemId === onlyItem) : all
  return (
    <div>
      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "flex-start" }}>
        {photos.map(p => (
          <div key={p.id} style={{ width: 72 }}>
            <PhotoImg path={`${listPath}/${p.id}`} alt={`${p.ref}${p.caption ? " " + p.caption : ""}`} onOpen={setBig} />
            <div style={{ fontSize: 11, color: "var(--hf-text-muted)" }}>{p.ref}{canDelete && <button aria-label={`Remove ${p.ref}`} onClick={() => del.mutate(p.id)} style={{ border: "none", background: "none", color: "var(--hf-danger-text)", cursor: "pointer", fontSize: 11 }}>remove</button>}</div>
          </div>))}
        {canAdd && all.length < max && (
          <>
            <input ref={input} type="file" accept="image/jpeg,image/png,image/heic,image/heif" capture="environment" style={{ display: "none" }} aria-label={label}
              onChange={e => { const f = e.target.files?.[0]; if (f) add.mutate(f); e.target.value = "" }} />
            <button type="button" disabled={add.isPending} onClick={() => input.current?.click()}
              style={{ width: 72, height: 72, borderRadius: 8, border: "1.5px dashed var(--hf-border)", background: "transparent", cursor: "pointer", fontSize: 11, color: "var(--hf-text-muted)" }}>{add.isPending ? "Adding…" : `+ ${label}`}</button>
          </>)}
      </div>
      {big && <div role="dialog" aria-label="Photo" onClick={() => setBig(null)} style={{ position: "fixed", inset: 0, background: "rgba(0,0,0,0.8)", zIndex: 1100, display: "flex", alignItems: "center", justifyContent: "center", cursor: "zoom-out" }}>
        <img src={big} alt="Large view" style={{ maxWidth: "94vw", maxHeight: "92vh", borderRadius: 8 }} /></div>}
    </div>
  )
}
