/**
 * Audit Practice: the audit FIRM's own workspace (as opposed to {@code auditor}, which is the audited business's side of an external
 * audit). A firm is a HandyFlow tenant that has the Auditor Practice module (module key auditpractice) and the AUDITPRACTICE_* permissions. This first slice holds the firm profile, offices, staff with their firm
 * roles, and the client register (clients, their legal entities and group structure, and contacts). Engagements, planning, evidence,
 * workpapers and the rest build on it in later patches. Nothing here links to a business's own HandyFlow tenant yet; that needs the
 * business's consent through the existing auditor access grant and comes later.
 */
@org.springframework.modulith.ApplicationModule(allowedDependencies = {"shared", "billing", "billing::*"})
package za.co.handyflow.platform.auditpractice;
