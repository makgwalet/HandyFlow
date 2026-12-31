// src/api/warehousingPortal.client.ts
import { portalClient } from './portalClient'

export const warehousingPortalClient = portalClient('warehousing')

/** The clients that this person may open. */
interface PortalClientSummary { clientId: string; tradingName: string }
export const whseClients = { queryKey: ['whse-portal-my-clients'], queryFn: async () => (await warehousingPortalClient.get('/api/v1/warehousing/portal/clients')).data as PortalClientSummary[] }
