import { apiClient } from '../../api/client'

/** Fetches a CSV from the server and hands it to the browser as a download. Throws with the server's message if it answered with an error. */
export async function downloadCsv(url: string, params: Record<string, string | number | boolean>, filename: string): Promise<void> {
  const res = await apiClient.get(url, { params, responseType: 'blob' })
  if (String(res.headers['content-type'] ?? '').includes('application/json')) {
    const json = JSON.parse(await (res.data as Blob).text())
    throw new Error(json?.message ?? 'Export failed')
  }
  const href = URL.createObjectURL(new Blob([res.data], { type: 'text/csv;charset=utf-8;' }))
  const a = document.createElement('a')
  a.href = href; a.download = filename
  document.body.appendChild(a); a.click(); document.body.removeChild(a)
  URL.revokeObjectURL(href)
}
