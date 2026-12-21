package za.co.handyflow.platform.hr.dto;

import java.util.List;
import java.util.UUID;

/** Roles that held the general user rights and so used to reach HR, and what each no longer can do. loses is "list" and/or "manage". */
public record HrUserRightsReviewResponse(int peopleAffected, List<Role> roles) {
    public record Role(UUID roleId, String roleName, int usersInRole, List<String> loses) {}
}
