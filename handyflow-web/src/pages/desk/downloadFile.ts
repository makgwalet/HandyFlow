// Fetches a file through the API client (so the login or portal rules apply) and hands it to the browser to save.
import { apiClient } from '../../api/client'

export async function downloadFile(url: string, fileName: string): Promise<void> {
  const r = await apiClient.get(url, { responseType: 'blob' })
  const href = URL.createObjectURL(r.data as Blob)
  try {
    const a = document.createElement('a')
    a.href = href
    a.download = fileName
    document.body.appendChild(a)
    a.click()
    a.remove()
  } finally {
    setTimeout(() => URL.revokeObjectURL(href), 10_000)
  }
}
