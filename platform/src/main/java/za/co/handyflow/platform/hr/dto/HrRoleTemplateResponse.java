package za.co.handyflow.platform.hr.dto;

import java.util.List;
import java.util.UUID;

public record HrRoleTemplateResponse(List<Template> templates, List<Conflict> conflicts) {
    /** alreadyAdded: the company already has a role with this name, so adding is refused. */
    public record Template(String key, String name, String description, List<String> permissions, boolean alreadyAdded) {}
    public record Conflict(String a, String b, String why) {}
    /** The role that was created. missing lists permissions this system does not have, which were left out. */
    public record Added(UUID roleId, String name, List<String> permissions, List<String> missing) {}
}
