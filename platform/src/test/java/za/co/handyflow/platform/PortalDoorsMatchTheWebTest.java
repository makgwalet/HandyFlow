package za.co.handyflow.platform;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.PortalDoor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** "Forgot password" names a portal by a key that the web and the server both know. A key on one side only would be a dead link. */
class PortalDoorsMatchTheWebTest {

    private static final Pattern DOOR = Pattern.compile("key: '([a-z-]+)', title: '([^']+)'(?:, minPassword: (\\d+))?");

    @Test
    void theWebAndTheServerKnowTheSamePortals() throws IOException {
        Map<String, String> web = new TreeMap<>(), server = new TreeMap<>();
        Matcher m = DOOR.matcher(Files.readString(Path.of("../handyflow-web/src/pages/portal/doors.ts")));
        while (m.find()) web.put(m.group(1), m.group(2) + " / " + (m.group(3) == null ? "8" : m.group(3)));
        Arrays.stream(PortalDoor.values()).forEach(d -> server.put(d.key(), d.title() + " / " + d.minPassword()));
        assertEquals(server, web);
    }
}
