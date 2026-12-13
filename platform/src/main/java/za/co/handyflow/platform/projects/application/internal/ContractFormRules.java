package za.co.handyflow.platform.projects.application.internal;

/** How the form of contract is written on documents. Only names: no contract wording or notice periods are built in. */
public final class ContractFormRules {
    private ContractFormRules() {}

    /** JBCC_PBA -> "JBCC PBA", NEC3 -> "NEC3", LUMP_SUM -> "Lump sum". Blank when none. */
    public static String name(String type) {
        if (type == null || type.isBlank()) return "";
        String t = type.trim().toUpperCase();
        return switch (t) {
            case "JBCC_PBA" -> "JBCC PBA";
            case "JBCC_MWA" -> "JBCC MWA";
            case "NEC3", "NEC4", "FIDIC", "GCC" -> t;
            case "LUMP_SUM" -> "Lump sum";
            case "REMEASUREMENT" -> "Remeasurement";
            case "COST_PLUS" -> "Cost plus";
            case "OTHER" -> "";
            default -> type.trim().replace('_', ' ');
        };
    }

    /** "JBCC PBA · ABC-123", or just one of them, or null when neither is known. */
    public static String line(String type, String ref) {
        String n = name(type);
        String r = ref == null ? "" : ref.trim();
        if (n.isEmpty() && r.isEmpty()) return null;
        if (n.isEmpty()) return r;
        if (r.isEmpty()) return n;
        return n + " · " + r;
    }
}
