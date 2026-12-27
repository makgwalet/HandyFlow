/**
 * The data rights of a company (audit tab 9): what HandyFlow staff looked at, export of everything, closing the company, retention, breaches and AI.
 * It reads other modules' tables through the database catalogue and never their Java types.
 */
@ApplicationModule(allowedDependencies = {"shared", "admin"})
package za.co.handyflow.platform.privacy;

import org.springframework.modulith.ApplicationModule;
