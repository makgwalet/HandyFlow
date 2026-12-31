// src/api/collectionsPortal.client.ts
import { portalClient } from './portalClient'

export const collectionsPortalClient = portalClient('collections-agency')

/** The clients that this person may open. */
interface PortalClientSummary { clientId: string; tradingName: string }
export const collectionsClients = { queryKey: ['ca-portal-my-clients'], queryFn: async () => (await collectionsPortalClient.get('/api/v1/collections-agency/portal/clients')).data as PortalClientSummary[] }
