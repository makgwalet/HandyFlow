import { apiClient } from "../../api/client"

/**
 * The file name the server chose (Content-Disposition, RFC 5987 `filename*` first), or the fallback.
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
 * With responseType "blob", an error body arrives as a Blob, so `e.response.data.message` is undefined and every
 * failure shows a generic message. This turns a JSON error blob back into an object in place, so the page's usual
 * error text (e.response.data.message) works.
 */
export async function readBlobError(e: unknown): Promise<unknown> {
  const data = (e as { response?: { data?: unknown } })?.response?.data
  if (typeof Blob !== "undefined" && data instanceof Blob) {
    try {
      const parsed = JSON.parse(await data.text())
      ;(e as { response: { data: unknown } }).response.data = parsed
    } catch { /* not JSON: leave it */ }
  }
  return e
}

/**
 * Downloads a Security PDF from an authenticated endpoint. A plain link can't carry the Bearer header apiClient adds,
 * so the file is fetched as a blob and saved through a temporary link. Unlike `window.open` after an `await`, this is
 * not stopped by popup blockers (Safari, Firefox), and the blob URL is released afterwards.
 */
export async function downloadPdf(url: string, fallbackName: string): Promise<void> {
  let res
  try {
    res = await apiClient.get(url, { responseType: "blob" })
  } catch (e) {
    throw await readBlobError(e)
  }
  const name = fileNameFrom(res.headers?.["content-disposition"], fallbackName)
  const blobUrl = URL.createObjectURL(new Blob([res.data], { type: "application/pdf" }))
  const a = document.createElement("a")
  a.href = blobUrl
  a.download = name
  document.body.appendChild(a)
  a.click()
  a.remove()
  setTimeout(() => URL.revokeObjectURL(blobUrl), 1000)
}
