/**
 * Projects may use: shared, approvals, notifications, evidence (RFI / change-order / document files) and
 * documents (only its DocumentScanner hook, so one malware scanner covers project files too) and
 * invoicing (InvoicingFacade only: a draft invoice for an approved change order) and
 * secureaccess (the platform Secure Document Access Engine that issues and checks recipient links).
 */
@ApplicationModule(allowedDependencies = {"shared", "approvals", "approvals::*", "notifications", "notifications::*", "evidence", "evidence::*", "documents", "documents::*", "secureaccess", "secureaccess::*", "contracting", "contracting::*", "identity", "invoicing", "invoicing::*"})
package za.co.handyflow.platform.projects;

import org.springframework.modulith.ApplicationModule;