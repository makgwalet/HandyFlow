package za.co.handyflow.platform.recruiter.application.internal;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * The folder on the disk of one server where CVs were written until V1544. It is still read, so that a CV opens until it has been moved,
 * and written to only with recruiter.cv-storage.provider=local, on a developer's computer.
 */
@Component
public class LocalCvStorage {

    static final String PREFIX = "local://";

    private final Path folder;

    public LocalCvStorage(@Value("${recruiter.cv-storage.local-path:./data/cv-storage}") String folder) { this.folder = Path.of(folder); }

    static boolean owns(String reference) { return reference != null && reference.startsWith(PREFIX); }

    /** The name on disk is made here: nothing that a person typed goes into the path. */
    String write(byte[] bytes) throws IOException {
        String name = UUID.randomUUID() + ".pdf";
        Files.createDirectories(folder);
        Files.write(folder.resolve(name), bytes);
        return PREFIX + name;
    }

    /** Null when this server does not have the file. */
    byte[] read(String reference) throws IOException {
        Path p = path(reference);
        return Files.isRegularFile(p) ? Files.readAllBytes(p) : null;
    }

    void delete(String reference) throws IOException { Files.deleteIfExists(path(reference)); }

    /** A reference for every file in the folder. */
    List<String> all() throws IOException {
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> files = Files.list(folder)) { return files.filter(Files::isRegularFile).map(p -> PREFIX + p.getFileName()).sorted().toList(); }
    }

    Path folder() { return folder.toAbsolutePath().normalize(); }

    private Path path(String reference) throws IOException {
        Path p = folder.resolve(reference.substring(PREFIX.length())).normalize();
        if (!folder.normalize().equals(p.getParent())) throw new IOException("Not a file of the CV folder");
        return p;
    }
}
