/** The one address behind every record picker. Each module gives its own records through {@code shared.LookupProvider}. */
@ApplicationModule(allowedDependencies = {"shared", "billing"})
package za.co.handyflow.platform.lookups;

import org.springframework.modulith.ApplicationModule;
