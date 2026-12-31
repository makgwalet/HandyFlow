// src/api/propertyPortal.client.ts — the tenants' portal and the owners' portal.
import { portalClient, portalSave } from './portalClient'

export const propPortalClient = portalClient(url => url.includes('/portal/owner/') ? 'property-owner' : 'property-tenant')

export const portalData = <T,>(r: { data?: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T

/** Saves a PDF (or any file) the portal user is allowed to download. */
export const portalDownload = (path: string, fallbackName: string) => portalSave(propPortalClient, path, fallbackName)
