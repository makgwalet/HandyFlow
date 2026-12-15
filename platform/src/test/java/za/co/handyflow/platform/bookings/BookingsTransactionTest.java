package za.co.handyflow.platform.bookings;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Anything in BookingsService that takes the person's or room's lock (through chooseResource or chooseRoom) must run inside a transaction,
 * or the lock query fails. A comment or a new method put between the annotation and its method once left reschedule without one.
 * Source scan, like the authority test.
 */
class BookingsTransactionTest {

    static final Path SERVICE = Path.of("src/main/java/za/co/handyflow/platform/bookings/application/internal/BookingsService.java");

    @Test
    void everyPublicMethodThatLocksIsTransactional() throws IOException {
        List<String> lines = Files.readAllLines(SERVICE);
        Pattern method = Pattern.compile("^\\s+public\\s+[^=]*?\\b(\\w+)\\(.*");
        List<Integer> starts = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) if (method.matcher(lines.get(i)).matches()) starts.add(i);
        int checked = 0;
        for (int k = 0; k < starts.size(); k++) {
            int from = starts.get(k), to = from + 1;
            // the body ends at the next member of the class: a line indented exactly four spaces that is not the closing brace
            while (to < lines.size() && !(lines.get(to).matches("^    \\S.*") && !lines.get(to).startsWith("    }"))) to++;
            StringBuilder body = new StringBuilder();
            for (int i = from; i < to; i++) body.append(lines.get(i)).append('\n');
            if (!body.toString().contains("chooseResource(") && !body.toString().contains("chooseRoom(")) continue;
            Matcher name = method.matcher(lines.get(from));
            name.matches();
            StringBuilder above = new StringBuilder();
            for (int i = Math.max(0, from - 3); i < from; i++) above.append(lines.get(i)).append('\n');
            assertTrue(above.toString().contains("@Transactional"), name.group(1) + " takes a lock but is not @Transactional (the annotation must sit directly above the method)");
            checked++;
        }
        assertTrue(checked >= 3, "expected to find create, online create and reschedule; found " + checked);
    }
}
