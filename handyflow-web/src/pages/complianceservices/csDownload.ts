import { apiClient } from "../../api/client"

/** Fetches a file from the server and saves it in the browser. Returns an error message to show, or null when it worked. */
export async function csDownload(path: string, fallbackName: string): Promise<string | null> {
  try {
    const res = await apiClient.get(path, { responseType: "blob" })
    const disposition = String((res as { headers?: Record<string, unknown> }).headers?.["content-disposition"] ?? "")
    const name = /filename="?([^";]+)"?/.exec(disposition)?.[1] ?? fallbackName
    const url = URL.createObjectURL(new Blob([res.data as BlobPart]))
    const a = document.createElement("a")
    a.href = url
    a.download = name
    document.body.appendChild(a)
    a.click()
    a.remove()
    URL.revokeObjectURL(url)
    return null
  } catch {
    return "Could not download this file. Please try again."
  }
}
