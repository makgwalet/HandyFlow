/**
 * What companies measure: the home page, the list behind each figure, reports that are made in the background and reports that come by themselves.
 * What is measured belongs to the modules; they give it through {@code shared.MeasureSource}, and this module does not know their Java types.
 */
@ApplicationModule(allowedDependencies = {"shared", "billing", "notifications", "notifications::*"})
package za.co.handyflow.platform.measures;

import org.springframework.modulith.ApplicationModule;
