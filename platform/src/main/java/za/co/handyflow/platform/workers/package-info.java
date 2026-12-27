/** Field workers: their phones, PIN sign-in, sending of work done without signal, and the days they were active. Apps join through {@code shared.WorkerApp} and {@code shared.SyncHandler}. */
@ApplicationModule(allowedDependencies = {"shared", "identity", "hr", "hr::*", "billing"})
package za.co.handyflow.platform.workers;

import org.springframework.modulith.ApplicationModule;
