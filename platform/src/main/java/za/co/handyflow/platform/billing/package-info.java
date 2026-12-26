// billing/package-info.java
@ApplicationModule(allowedDependencies = {"shared", "identity", "notifications", "notifications::*", "admin", "payments"})
package za.co.handyflow.platform.billing;

import org.springframework.modulith.ApplicationModule;