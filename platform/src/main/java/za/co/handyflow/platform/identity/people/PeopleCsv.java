package za.co.handyflow.platform.identity.people;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Reads the people file and writes the list of errors. Pure. Commas or semicolons, because Excel in South Africa writes semicolons. */
public final class PeopleCsv {

    static final List<String> COLUMNS = List.of("email", "first_name", "last_name", "job_title", "department", "role");
    static final String EXAMPLE = "thandi@example.com";
    public static final String TEMPLATE = String.join(",", COLUMNS) + "\r\n" + EXAMPLE + ",Thandi,Mokoena,Site manager,Operations,EMPLOYEE\r\n";

    /** What people call the columns. */
    private static final Map<String, String> NAMES = new HashMap<>();
    static {
        COLUMNS.forEach(c -> NAMES.put(plain(c), c));
        List.of("emailaddress", "mail").forEach(n -> NAMES.put(n, "email"));
        List.of("name", "firstnames", "givenname").forEach(n -> NAMES.put(n, "first_name"));
        List.of("surname", "familyname").forEach(n -> NAMES.put(n, "last_name"));
        List.of("title", "position", "jobtitle").forEach(n -> NAMES.put(n, "job_title"));
        NAMES.put("dept", "department");
        NAMES.put("rolename", "role");
    }

    /** @param line as a spreadsheet numbers it; the headings are line 1 */
    public record Row(int line, String email, String firstName, String lastName, String jobTitle, String department, String role) {}

    /** The file as a whole cannot be read. The message is for the person who sent it. */
    public static class Unreadable extends RuntimeException { public Unreadable(String message) { super(message); } }

    private PeopleCsv() {}

    public static List<Row> read(byte[] file) {
        String text = text(file);
        List<List<String>> lines = split(text, separator(text));
        if (lines.isEmpty() || lines.get(0).stream().allMatch(String::isBlank)) throw new Unreadable("The file is empty.");
        Map<String, Integer> at = new HashMap<>();
        for (int i = 0; i < lines.get(0).size(); i++) {
            String column = NAMES.get(plain(lines.get(0).get(i)));
            if (column != null && at.putIfAbsent(column, i) != null) throw new Unreadable("The heading " + column + " is there twice.");
        }
        List<String> missing = List.of("email", "first_name", "last_name").stream().filter(c -> !at.containsKey(c)).toList();
        if (!missing.isEmpty()) throw new Unreadable("The first line must have the headings of the template. Missing: " + String.join(", ", missing) + ".");
        List<Row> out = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) {
            List<String> l = lines.get(i);
            if (l.stream().allMatch(String::isBlank)) continue;
            out.add(new Row(i + 1, cell(l, at, "email").toLowerCase(Locale.ROOT), cell(l, at, "first_name"), cell(l, at, "last_name"), cell(l, at, "job_title"), cell(l, at, "department"), cell(l, at, "role")));
        }
        if (out.isEmpty()) throw new Unreadable("The file has headings but no people.");
        return out;
    }

    /** One line for a file that a spreadsheet opens. A cell that would run as a formula is kept as text. */
    public static String line(Object... cells) {
        List<String> out = new ArrayList<>();
        for (Object c : cells) {
            String v = c == null ? "" : c.toString();
            if (!v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0) v = "'" + v;
            out.add(v.matches("(?s).*[\",;\\r\\n].*") ? '"' + v.replace("\"", "\"\"") + '"' : v);
        }
        return String.join(",", out) + "\r\n";
    }

    private static String cell(List<String> line, Map<String, Integer> at, String column) {
        Integer i = at.get(column);
        return i == null || i >= line.size() ? "" : line.get(i).replaceAll("[\\p{Cntrl}\\u00A0\\s]+", " ").trim();
    }

    private static String plain(String heading) { return heading.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", ""); }

    /** UTF-8 when it is valid, otherwise what Excel on Windows writes. */
    private static String text(byte[] file) {
        String s;
        try { s = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(file)).toString(); }
        catch (CharacterCodingException e) { s = new String(file, Charset.forName("windows-1252")); }
        if (s.startsWith("PK") || s.indexOf('\0') >= 0) throw new Unreadable("This is not a CSV file. In Excel, choose Save as and then CSV.");
        return s.startsWith("\uFEFF") ? s.substring(1) : s;
    }

    private static char separator(String text) {
        String first = text.lines().findFirst().orElse("");
        return first.chars().filter(c -> c == ';').count() > first.chars().filter(c -> c == ',').count() ? ';' : ',';
    }

    /** Every line, blank ones too, so that the numbers stay those of the spreadsheet. A quoted cell may hold separators and line breaks. */
    private static List<List<String>> split(String text, char separator) {
        List<List<String>> out = new ArrayList<>();
        List<String> line = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c != '"') cell.append(c);
                else if (i + 1 < text.length() && text.charAt(i + 1) == '"') { cell.append('"'); i++; }
                else quoted = false;
            } else if (c == '"' && cell.toString().isBlank()) { cell.setLength(0); quoted = true; }
            else if (c == separator) { line.add(cell.toString()); cell.setLength(0); }
            else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                line.add(cell.toString()); cell.setLength(0);
                out.add(line); line = new ArrayList<>();
            } else cell.append(c);
        }
        if (quoted) throw new Unreadable("A quotation mark in the file is never closed.");
        if (!cell.isEmpty() || !line.isEmpty()) { line.add(cell.toString()); out.add(line); }
        return out;
    }
}
