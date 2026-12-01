package za.co.handyflow.platform.crm.application.internal;

import java.util.Locale;

/** What kind of file an import is. Pure, no database and no spreadsheet library. */
public final class ImportFile {
    private ImportFile() {}

    /** An .xlsx file is a zip, so it starts with "PK" and the local-header marker 03 04. A CSV never does. */
    public static boolean isXlsx(byte[] bytes) {
        return bytes != null && bytes.length >= 4 && bytes[0] == 0x50 && bytes[1] == 0x4B && bytes[2] == 0x03 && bytes[3] == 0x04;
    }

    /** The file types the import accepts, judged by the name the browser sent. */
    public static boolean allowedName(String name) {
        if (name == null) return false;
        String n = name.toLowerCase(Locale.ROOT);
        return n.endsWith(".csv") || n.endsWith(".xlsx");
    }

    /** Said when the name is not allowed. */
    public static final String NAME_PROBLEM = "Only .csv and .xlsx files are supported";
}
