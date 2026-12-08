/**
 * The shared entity model: organisations, legal entities, business units, the relationships between entities and who is assigned to which.
 * A platform foundation, not part of any one module. Other modules point at these records; they do not keep their own copy.
 */
@org.springframework.modulith.ApplicationModule(allowedDependencies = {"shared", "audittrail", "audittrail::*"})
package za.co.handyflow.platform.organisation;
