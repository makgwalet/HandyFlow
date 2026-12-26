package za.co.handyflow.platform.admin;

import java.util.Map;
import java.util.UUID;

/** For modules that work on HandyFlow's own behalf (billing): tell the staff something, and write to the staff audit trail. */
public interface PlatformStaffFacade {

    /** The row in admin_users that scheduled work is signed with (V1524). It cannot sign in. */
    UUID SYSTEM_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    String SYSTEM_EMAIL = "billing-scheduler@handyflow.co.za";

    /** A message in the platform inbox. {@code tenantId} may be null when it is about more than one company. */
    void tell(String type, String title, String body, UUID tenantId);

    void audit(UUID adminId, String adminEmail, String action, String targetType, String targetId, String targetName, Map<String, Object> details);

    /** How many people can approve money matters. With one, that person may approve their own request, and it is marked. */
    int peopleWhoMayApproveMoney();
}
