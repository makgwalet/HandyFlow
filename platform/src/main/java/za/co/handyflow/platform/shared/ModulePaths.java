package za.co.handyflow.platform.shared;

import java.util.Optional;
import java.util.Set;

/** Which module an address belongs to. Billing supplies it, from the same table that it uses for access. */
public interface ModulePaths {

    Optional<String> moduleFor(String path);

    Set<String> modules();
}
