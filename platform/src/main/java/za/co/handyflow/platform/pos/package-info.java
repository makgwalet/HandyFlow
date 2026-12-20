@ApplicationModule(allowedDependencies = {"shared", "catalogue", "notifications", "notifications::*", "accounting", "accounting::*", "audittrail", "audittrail::*", "supplychain", "supplychain::*", "crm", "invoicing", "invoicing::*", "identity"})
package za.co.handyflow.platform.pos;

import org.springframework.modulith.ApplicationModule;
