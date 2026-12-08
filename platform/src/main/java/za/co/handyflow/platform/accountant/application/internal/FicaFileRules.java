package za.co.handyflow.platform.accountant.application.internal;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;

/** What an uploaded FICA file may be, and how its name is sent back in a download header. */
public final class FicaFileRules {

    private FicaFileRules() {}

    /** Null when the first bytes fit the declared type; otherwise a message for the user. */
    public static String contentProblem(String contentType, String base64) {
        byte[] head;
        try {
            String head64 = base64.substring(0, Math.min(base64.length(), 24)).replaceAll("\\s", "");
            head64 = head64.substring(0, head64.length() - head64.length() % 4);
            head = Base64.getDecoder().decode(head64);
        } catch (RuntimeException e) {
            return "The file could not be read — please upload it again";
        }
        String type = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
        boolean ok = switch (type) {
            case "application/pdf" -> starts(head, '%', 'P', 'D', 'F');
            case "image/jpeg", "image/jpg" -> starts(head, 0xFF, 0xD8, 0xFF);
            case "image/png" -> starts(head, 0x89, 'P', 'N', 'G');
            case "application/msword" -> starts(head, 0xD0, 0xCF, 0x11, 0xE0);
            case "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> starts(head, 'P', 'K', 3, 4);
            default -> false;
        };
        return ok ? null : "The file does not look like the type it says it is — please upload a real PDF, JPG, PNG or Word file";
    }

    private static boolean starts(byte[] b, int... want) {
        if (b.length < want.length) return false;
        for (int i = 0; i < want.length; i++) if ((b[i] & 0xFF) != want[i]) return false;
        return true;
    }

    /** A Content-Disposition value that cannot be broken out of by quotes, line breaks or odd characters in the file name. */
    public static String contentDisposition(String fileName) {
        String name = fileName == null || fileName.isBlank() ? "document" : fileName.replaceAll("[\\r\\n]", " ").trim();
        if (name.length() > 150) name = name.substring(0, 150);
        StringBuilder ascii = new StringBuilder();
        for (char c : name.toCharArray()) ascii.append(c >= 0x20 && c < 0x7F && c != '"' && c != '\\' && c != '/' && c != '%' && c != ';' ? c : '_');
        StringBuilder enc = new StringBuilder();
        for (byte b : name.getBytes(StandardCharsets.UTF_8)) {
            int v = b & 0xFF;
            if ((v >= 'a' && v <= 'z') || (v >= 'A' && v <= 'Z') || (v >= '0' && v <= '9') || v == '.' || v == '-' || v == '_') enc.append((char) v);
            else enc.append('%').append(String.format("%02X", v));
        }
        return "attachment; filename=\"" + ascii + "\"; filename*=UTF-8''" + enc;
    }
}
