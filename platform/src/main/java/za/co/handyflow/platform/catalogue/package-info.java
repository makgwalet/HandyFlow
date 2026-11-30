// catalogue/package-info.java
@ApplicationModule(allowedDependencies = {"shared", "notifications", "notifications::*", "identity", "admin"})
package za.co.handyflow.platform.catalogue;

import org.springframework.modulith.ApplicationModule;