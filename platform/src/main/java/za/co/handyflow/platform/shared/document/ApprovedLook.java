package za.co.handyflow.platform.shared.document;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.Set;

/**
 * Which documents print in the new look. Every one keeps its old look until the owner has approved its sample and its key is added to
 * {@code app.documents.new-look} (comma separated, or {@code all}). A name that is not a document stops the start, so a typing mistake is
 * never silently ignored. Goes away, with the old drawing code, when the last document is approved.
 */
@Component
public class ApprovedLook {

    private final Set<PrintedDocument> approved;

    public ApprovedLook(@Value("${app.documents.new-look:}") String setting) {
        Set<PrintedDocument> found = EnumSet.noneOf(PrintedDocument.class);
        for (String raw : (setting == null ? "" : setting).split(",")) {
            String key = raw.trim();
            if (key.isEmpty()) continue;
            if (key.equals("all")) { found.addAll(EnumSet.allOf(PrintedDocument.class)); continue; }
            found.add(PrintedDocument.of(key).orElseThrow(() -> new IllegalStateException("app.documents.new-look: \"" + key + "\" is not a document. Use: all, "
                    + String.join(", ", java.util.Arrays.stream(PrintedDocument.values()).map(PrintedDocument::key).toList()))));
        }
        approved = found;
    }

    public boolean isNew(PrintedDocument document) { return approved.contains(document); }
}
