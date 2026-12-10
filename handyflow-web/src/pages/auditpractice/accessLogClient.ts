import { apiClient } from "../../api/client"

/** Tells the server a report file was downloaded, so it is in the access log. Never blocks or fails the download. */
export function logDownload(entityType: "INSPECTION_REPORT" | "TIME_REPORT", engagementId?: string): void {
  try {
    const p: any = apiClient.post("/api/v1/audit-practice/access-log/exports", { entityType, engagementId: engagementId ?? null })
    if (p && typeof p.catch === "function") p.catch(() => undefined)
  } catch { /* the log must never stop a download */ }
}
