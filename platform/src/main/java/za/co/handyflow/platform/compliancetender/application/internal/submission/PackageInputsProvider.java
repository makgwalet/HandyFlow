package za.co.handyflow.platform.compliancetender.application.internal.submission;

import za.co.handyflow.platform.compliancetender.domain.model.Tender;
import za.co.handyflow.platform.shared.TenantId;

/** What the tender looks like right now, as a fingerprint. An interface so the service can be tested without repositories. */
public interface PackageInputsProvider {
    PackageInputs current(TenantId tenantId, Tender tender);

    /** How many mandatory or disqualifying requirements are still Missing or unreviewed. A package is not submission-ready while any are. */
    default int openMandatoryRequirements(TenantId tenantId, java.util.UUID tenderId) { return 0; }
}
