/** The settings registry: finds the {@code shared.SettingsContributor} of every module, and adds rights, values of single branches, history and the screen's endpoints. */
@ApplicationModule(allowedDependencies = {"shared", "billing"})
package za.co.handyflow.platform.settings;

import org.springframework.modulith.ApplicationModule;
