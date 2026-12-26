package za.co.handyflow.platform.shared;

import java.util.List;
import java.util.UUID;

/**
 * What a company has stored in one module. Every module that can be added or removed supplies its own as a Spring bean, because only the module
 * knows which of its tables hold what people typed in. Billing shows it before a removal.
 * <p>
 * An implementation throws when it cannot count. It never answers zero for "I do not know": the caller says that the number is not known.
 */
public interface ModuleRecords {

    /** RECORDS: what people entered. RECURRING: work that repeats by itself and stops with the module. FILES: uploaded files. */
    enum Group { RECORDS, RECURRING, FILES }

    /** @param label plural and lower case, as in "12 vehicles" */
    record Count(Group group, String label, long count) {}

    /** The key in module_catalogue. */
    String moduleKey();

    /** One entry for each kind, zero included. */
    List<Count> count(UUID tenantId);

    /** Whether the company has entered anything yet. Cheaper than counting. */
    boolean started(UUID tenantId);
}
