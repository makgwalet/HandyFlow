import { apiClient } from "../../api/client"

/** The date today where the person is (their browser's day), as yyyy-mm-dd. Not UTC: between midnight and 02:00 SAST UTC is still yesterday. */
export function todayLocal(now: Date = new Date()): string {
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}-${String(now.getDate()).padStart(2, "0")}`
}

export const PDF_FAILED = "The PDF could not be created. Check the date range and try again."

/** Downloads a PDF report. Returns null when it worked, otherwise what to tell the person (never fails silently). */
export async function downloadPdf(url: string, filename: string): Promise<string | null> {
  try {
    const res = await apiClient.get(url, { responseType: "blob" })
    const blob = new Blob([res.data], { type: "application/pdf" })
    const link = document.createElement("a")
    link.href = URL.createObjectURL(blob)
    link.download = filename
    document.body.appendChild(link)
    link.click()
    link.remove()
    URL.revokeObjectURL(link.href)
    return null
  } catch {
    return PDF_FAILED
  }
}
