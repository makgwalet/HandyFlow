package za.co.handyflow.platform.crm.application.internal;

import java.util.UUID;
import za.co.handyflow.platform.crm.domain.model.LeadStage;
import za.co.handyflow.platform.crm.domain.model.WorkflowTrigger;
import za.co.handyflow.platform.shared.TenantId;

/** "This happened to this lead." Carries ids only: the workflow run reloads the lead after the caller has committed. */
public record WorkflowEvent(TenantId tenantId, WorkflowTrigger trigger, UUID leadId, LeadStage stageMovedTo) {}
