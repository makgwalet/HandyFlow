// Downloads an Insurance PDF. A refusal from the server (for example "no renewal yet") is shown as its own message.
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { filenameFrom, saveBlob } from "../../api/recipientAccess.client"
import { toast } from "../../store/toast.store"

export async function downloadPdf(url: string, fallbackName: string): Promise<void> {
  try {
    const r = await apiClient.get(url, { responseType: "blob" })
    saveBlob(r.data as Blob, filenameFrom(r.headers?.["content-disposition"]) || fallbackName)
  } catch (e) {
    let msg = await errorText(e, "Could not create the PDF")
    // an error body that came back as a blob is not parsed by errorText: read it here
    const data = (e as { response?: { data?: unknown } })?.response?.data
    if (data instanceof Blob) { try { const j = JSON.parse(await data.text()); msg = j?.message ?? msg } catch { /* keep the generic text */ } }
    toast.error(msg)
  }
}
