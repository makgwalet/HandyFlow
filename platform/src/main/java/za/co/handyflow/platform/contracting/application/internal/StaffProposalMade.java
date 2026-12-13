package za.co.handyflow.platform.contracting.application.internal;

import java.util.UUID;

/** Staff proposed (or countered) wording to one counterparty party. Published inside the transaction, delivered to that party after it commits. */
record StaffProposalMade(UUID tenantId, UUID contractId, UUID partyId, UUID by) {}
