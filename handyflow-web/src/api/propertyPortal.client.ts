// A small client for the Property portals (PR-21). The staff apiClient only attaches the staff token; portal pages need the portal token
// held in usePortalAuthStore. This client does not unwrap responses and has no staff refresh logic.
import axios from "axios"
import { usePortalAuthStore } from "../store/portalAuth.store"

const BASE_URL = import.meta.env.VITE_API_URL || "http://localhost:8080"

export const propPortalClient = axios.create({ baseURL: BASE_URL, headers: { "Content-Type": "application/json" } })

propPortalClient.interceptors.request.use(config => {
  const token = usePortalAuthStore.getState().token
  if (token) config.headers.Authorization = `Bearer ${token}`
  return config
})

export const portalData = <T,>(r: { data?: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T

/** Saves a PDF (or any file) the portal user is allowed to download. */
export async function portalDownload(path: string, fallbackName: string): Promise<void> {
  const r = await propPortalClient.get(path, { responseType: "blob" })
  const url = URL.createObjectURL(r.data as Blob)
  const a = document.createElement("a")
  a.href = url; a.download = fallbackName
  document.body.appendChild(a); a.click(); a.remove()
  setTimeout(() => URL.revokeObjectURL(url), 10_000)
}
