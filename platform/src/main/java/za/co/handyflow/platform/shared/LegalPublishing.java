package za.co.handyflow.platform.shared;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** For the staff portal: the versions of HandyFlow's own legal documents. Kept by identity, which records who accepted them. */
public interface LegalPublishing {

    /** @param accepted how many people accepted this version */
    record Version(String type, int version, String title, String body, boolean placeholder, Instant publishedAt, long accepted) {}

    /** Newest first. */
    List<Version> versions();

    /** Publishes the next version at once. It cannot be changed or taken back; everyone is asked to accept it. */
    Version publish(String type, String title, String body, UUID adminId);
}
