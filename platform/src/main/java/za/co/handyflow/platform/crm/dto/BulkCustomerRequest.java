package za.co.handyflow.platform.crm.dto;

import java.util.List;
import java.util.UUID;

/** One change applied to several customers at once: add a tag, take a tag off, give them an owner (a null owner clears it), set their status, or move leads to a pipeline stage (a lost reason goes with Lost). */
public record BulkCustomerRequest(List<UUID> ids, Action action, String tag, UUID ownerId, za.co.handyflow.platform.crm.domain.model.CustomerStatus status,
                                  za.co.handyflow.platform.crm.domain.model.LeadStage stage, za.co.handyflow.platform.crm.domain.model.LostReason lostReason, String lostNote) {
    public enum Action { ADD_TAG, REMOVE_TAG, ASSIGN_OWNER, SET_STATUS, SET_STAGE }
}
