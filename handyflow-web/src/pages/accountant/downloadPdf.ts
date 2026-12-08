import { apiClient } from "../../api/client"

/**
 * The file name the server chose (Content-Disposition, RFC 5987 `filename*` first), or the fallback.
 * Accountant documents are named like "FN-2026-0042 Client name.pdf".
 */
export function fileNameFrom(header: string | undefined | null, fallback: string): string {
  if (header) {
    const star = /filename\*=UTF-8''([^;]+)/i.exec(header)
    if (star) {
      try { return decodeURIComponent(star[1].trim()) } catch { /* fall through to the plain name */ }
    }
    const plain = /filename="([^"]+)"/i.exec(header)
    if (plain) return plain[1]
  }
  return fallback
}

/**
 * Downloads a PDF from an authenticated endpoint. A plain link can't carry the Bearer header apiClient adds,
 * so the file is fetched as a blob and saved through a temporary link.
 */
export async function downloadPdf(url: string, fallbackName: string, params?: Record<string, unknown>): Promise<void> {
  const res = await apiClient.get(url, { responseType: "blob", params })
  const name = fileNameFrom(res.headers?.["content-disposition"], fallbackName)
  const blobUrl = URL.createObjectURL(new Blob([res.data], { type: "application/pdf" }))
  const a = document.createElement("a")
  a.href = blobUrl
  a.download = name
  document.body.appendChild(a)
  a.click()
  a.remove()
  URL.revokeObjectURL(blobUrl)
}
