package za.co.handyflow.platform.privacy.application;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import za.co.handyflow.platform.privacy.application.TenantTables.Column;
import za.co.handyflow.platform.privacy.application.TenantTables.Table;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BinaryOperator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Writes the whole company into one ZIP: each table as CSV and as JSON, every file, and a list of what is in it and what is not. Reads row by row, so the size of a table does not matter. */
final class ExportWriter {

    /** @param read gives the bytes behind a storage key, and throws when there are none */
    interface Store { byte[] read(String storageKey) throws IOException; }

    /** @param omitted columns that were left out of a table that is in the export */
    record Line(String module, String table, long rows, String leftOut, List<String> omitted) {}

    record Report(long records, long files, long filesMissing, long unreadable, List<Line> tables) {}

    private static final ObjectMapper JSON = new ObjectMapper();

    private final JdbcTemplate jdbc;
    private final Store store;
    private final BinaryOperator<String> open;   // (column, stored value) → what the person typed
    private final Set<String> written = new HashSet<>();
    private long records, files, missing, unreadable;

    ExportWriter(JdbcTemplate jdbc, Store store, BinaryOperator<String> open) { this.jdbc = jdbc; this.store = store; this.open = open; }

    Report write(UUID tenant, String company, List<Table> tables, OutputStream to) throws IOException {
        List<Line> lines = new ArrayList<>();
        try (ZipOutputStream zip = new ZipOutputStream(to, StandardCharsets.UTF_8)) {
            for (Table t : tables) {
                if (t.leftOut() != null) { lines.add(new Line(t.module(), t.name(), 0, t.leftOut(), List.of())); continue; }
                List<Column> shown = t.columns().stream().filter(c -> !TenantTables.secret(c)).toList();
                List<String> omitted = t.columns().stream().filter(TenantTables::secret).map(Column::name).toList();
                lines.add(new Line(t.module(), t.name(), table(zip, tenant, t, shown), null, omitted));
            }
            Report report = new Report(records, files, missing, unreadable, lines);
            entry(zip, "contents.json", JSON.writerWithDefaultPrettyPrinter().writeValueAsBytes(report));
            entry(zip, "contents.csv", contents(lines).getBytes(StandardCharsets.UTF_8));
            entry(zip, "README.txt", readMe(company, report).getBytes(StandardCharsets.UTF_8));
            return report;
        }
    }

    /** CSV goes straight into the ZIP; JSON waits in a file, because a ZIP takes one entry at a time. */
    private long table(ZipOutputStream zip, UUID tenant, Table t, List<Column> columns) throws IOException {
        long[] rows = {0};
        Path json = Files.createTempFile("hf-export", ".json");
        List<String[]> keys = new ArrayList<>();
        try {
            try (JsonGenerator g = JSON.getFactory().createGenerator(new java.io.BufferedOutputStream(Files.newOutputStream(json)))) {
                g.writeStartArray();
                jdbc.query(c -> { var p = c.prepareStatement("SELECT " + TenantTables.list(columns) + " FROM " + TenantTables.quoted(t.name()) + " WHERE " + t.where(), ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY); p.setFetchSize(500); p.setObject(1, tenant); return p; },
                        rs -> {
                            try {
                                if (rows[0]++ == 0) { zip.putNextEntry(new ZipEntry("data/" + t.module() + "/" + t.name() + ".csv")); line(zip, columns.stream().map(Column::name).toList()); }
                                List<String> cells = new ArrayList<>(columns.size());
                                g.writeStartObject();
                                for (int i = 0; i < columns.size(); i++) {
                                    Column c = columns.get(i);
                                    String v = value(rs, i + 1, c, t, rows[0], keys);
                                    cells.add(v);
                                    json(g, c, v);
                                }
                                g.writeEndObject();
                                line(zip, cells);
                            } catch (IOException e) { throw new UncheckedIOException(e); }
                        });
                g.writeEndArray();
                if (rows[0] > 0) zip.closeEntry();
            } catch (UncheckedIOException e) { throw e.getCause(); }
            if (rows[0] > 0) {
                zip.putNextEntry(new ZipEntry("data/" + t.module() + "/" + t.name() + ".json"));
                Files.copy(json, zip);
                zip.closeEntry();
                for (String[] k : keys) file(zip, k[0], k[1]);
            }
        } finally { Files.deleteIfExists(json); }
        records += rows[0];
        return rows[0];
    }

    private String value(ResultSet rs, int i, Column c, Table t, long row, List<String[]> keys) throws SQLException, IOException {
        if (c.bytes()) {
            byte[] b = rs.getBytes(i);
            if (b == null) return null;
            // Bytes inside a table are few and small (logos, invoices); they are kept in a file until the ZIP is free.
            Path held = Files.createTempFile("hf-export", ".bin");
            Files.write(held, b);
            String name = "files/" + t.name() + "/" + row + "-" + c.name() + ending(b);
            keys.add(new String[]{name, "held:" + held});
            return name;
        }
        String v = rs.getString(i);
        if (v == null) return null;
        if (TenantTables.fileKey(c)) {
            String last = v.substring(v.lastIndexOf('/') + 1).replaceAll("[^A-Za-z0-9._-]", "_"), name = "files/" + t.name() + "/" + row + "-" + (last.length() > 80 ? last.substring(last.length() - 80) : last);
            keys.add(new String[]{name, v});
            return name;
        }
        if (!c.text() && !c.type().equals("jsonb")) return v;
        String plain = open.apply(c.name(), v);
        if (plain == null) { unreadable++; return "[could not be decrypted]"; }
        return plain;
    }

    private void file(ZipOutputStream zip, String name, String key) throws IOException {
        byte[] b;
        if (key.startsWith("held:")) { Path held = Path.of(key.substring(5)); b = Files.readAllBytes(held); Files.delete(held); }
        else try { b = store.read(key); } catch (IOException | RuntimeException e) { missing++; return; }
        if (!written.add(name)) return;
        entry(zip, name, b);
        files++;
    }

    private static void json(JsonGenerator g, Column c, String v) throws IOException {
        g.writeFieldName(c.name());
        if (v == null) { g.writeNull(); return; }
        switch (c.type()) {
            case "boolean" -> g.writeBoolean(v.equals("t") || v.equals("true"));
            case "integer", "bigint", "smallint", "numeric" -> { if (v.matches("-?\\d+(\\.\\d+)?")) g.writeNumber(v); else g.writeString(v); }
            case "jsonb", "json" -> { try { g.writeTree(JSON.readTree(v)); } catch (IOException e) { g.writeString(v); } }
            default -> g.writeString(v);
        }
    }

    /** A cell that begins like a formula gets an apostrophe, or a spreadsheet would run it. The JSON file has it as it is. */
    static String cell(String v) {
        if (v == null) return "";
        String s = !v.isEmpty() && "=+@\t\r".indexOf(v.charAt(0)) >= 0 || v.startsWith("-") && !v.matches("-[\\d.,]+") ? "'" + v : v;
        return s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r") ? '"' + s.replace("\"", "\"\"") + '"' : s;
    }

    private static void line(OutputStream out, List<String> cells) throws IOException { out.write((String.join(",", cells.stream().map(ExportWriter::cell).toList()) + "\r\n").getBytes(StandardCharsets.UTF_8)); }

    private static void entry(ZipOutputStream zip, String name, byte[] b) throws IOException { zip.putNextEntry(new ZipEntry(name)); zip.write(b); zip.closeEntry(); }

    private static String ending(byte[] b) {
        if (b.length > 4 && b[0] == '%' && b[1] == 'P') return ".pdf";
        if (b.length > 4 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return ".png";
        if (b.length > 2 && (b[0] & 0xff) == 0xff && (b[1] & 0xff) == 0xd8) return ".jpg";
        return ".bin";
    }

    private static String contents(List<Line> lines) {
        StringBuilder s = new StringBuilder("module,table,rows,left out because,columns left out\r\n");
        for (Line l : lines) s.append(String.join(",", List.of(l.module(), l.table(), String.valueOf(l.rows()), cell(l.leftOut()), cell(String.join(" ", l.omitted()))))).append("\r\n");
        return s.toString();
    }

    private static String readMe(String company, Report r) {
        Map<String, Long> why = new LinkedHashMap<>();
        for (Line l : r.tables()) if (l.leftOut() != null) why.merge(l.leftOut(), 1L, Long::sum);
        StringBuilder s = new StringBuilder("All data of " + company + " in HandyFlow\r\n\r\n");
        s.append(r.records()).append(" records and ").append(r.files()).append(" files.\r\n\r\n");
        s.append("data/<module>/<table>.csv and .json   the same records twice. The JSON file has every value exactly as it is stored.\r\nfiles/<table>/                        uploaded files. The record says which file belongs to it.\r\ncontents.csv                          every table of HandyFlow: how many records are here, or why it is left out.\r\n\r\n");
        s.append("Left out:\r\n");
        why.forEach((reason, n) -> s.append("  ").append(n).append(n == 1 ? " table: " : " tables: ").append(reason).append("\r\n"));
        s.append("  Passwords, codes and keys, in every table that has them (see contents.csv, last column).\r\n");
        if (r.filesMissing() > 0) s.append("\r\n").append(r.filesMissing()).append(" files are named in a record but could not be found in the store.\r\n");
        if (r.unreadable() > 0) s.append("\r\n").append(r.unreadable()).append(" encrypted values could not be opened. They say so in their place.\r\n");
        return s.append("\r\nThis file holds personal information. Keep it as safe as HandyFlow does, and delete it when you no longer need it.\r\n").toString();
    }
}
