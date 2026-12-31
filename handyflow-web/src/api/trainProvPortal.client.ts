// src/api/trainProvPortal.client.ts — the learners' portal and the employers' portal.
import { portalClient } from './portalClient'

export const trainProvPortalClient = portalClient(url => url.includes('/portal/learner/') ? 'learner' : 'training')
