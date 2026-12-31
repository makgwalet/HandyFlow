package za.co.handyflow.platform.recruiter.application.internal;

import za.co.handyflow.platform.shared.TenantId;

/**
 * Where CVs are kept. The rest of the module knows only this interface; {@link StoredCvStorage} is the one behind it.
 * What {@link #store} returns goes into rec_applicants.cv_url and comes back unchanged. Such a reference always contains "://", which a CV
 * from the oldest days (the PDF itself, as base64 text in cv_url) never does.
 */
public interface CvStorage {

    /**
     * Checks the file for malware and stores it.
     *
     * @throws za.co.handyflow.platform.shared.HandyFlowException when the scan refuses it or it cannot be written
     */
    String store(TenantId tenantId, byte[] bytes);

    /**
     * The bytes behind a reference of this company.
     *
     * @throws IllegalArgumentException when it is not a reference at all (see RecruiterService.getCvBytes)
     * @throws za.co.handyflow.platform.shared.HandyFlowException when the file is missing, damaged or of another company
     */
    byte[] retrieve(TenantId tenantId, String reference);

    /** Deletes the file. Nothing happens for a file that is already gone, so removing an applicant's details can be repeated safely. */
    void delete(TenantId tenantId, String reference, String reason);

    /** The applicant has sent a newer CV: the old one goes, but only if the change is kept. */
    void replaced(TenantId tenantId, String oldReference);
}
