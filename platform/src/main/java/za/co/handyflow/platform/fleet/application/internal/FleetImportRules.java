package za.co.handyflow.platform.fleet.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Checks vehicle and driver rows read from a spreadsheet, before anything is created (audit section 7, first run). Pure.
 * Every value arrives as text so a bad one becomes a row message, never a crash. A registration, VIN, engine number or driver
 * ID already on file, or repeated in the file, is a DUPLICATE and is skipped, never overwritten. The first row for a key wins.
 */
public final class FleetImportRules {
    private FleetImportRules() {}

    public static final String OK = "OK", DUPLICATE = "DUPLICATE", ERROR = "ERROR";
    public static final int MAX_ROWS = 500;

    public static final List<String> VEHICLE_TYPES = List.of("SEDAN", "SUV", "BAKKIE", "TRUCK", "MINIBUS", "VAN", "MOTORCYCLE", "OTHER");
    public static final List<String> FUEL_TYPES = List.of("PETROL", "DIESEL", "ELECTRIC", "HYBRID", "LPG", "OTHER");
    public static final List<String> LICENCE_CODES = List.of("A1", "A", "B", "C1", "C", "EB", "EC1", "EC");
    public static final List<String> PRDP_CATEGORIES = List.of("G", "P", "D");

    private static final Map<String, String> TYPE_WORDS = new HashMap<>();
    static {
        for (String t : VEHICLE_TYPES) TYPE_WORDS.put(t, t);
        for (String w : new String[]{"LDV", "PICKUP", "PICK-UP", "PICK UP", "DOUBLE CAB", "SINGLE CAB"}) TYPE_WORDS.put(w, "BAKKIE");
        for (String w : new String[]{"CAR", "HATCHBACK", "HATCH", "STATION WAGON"}) TYPE_WORDS.put(w, "SEDAN");
        for (String w : new String[]{"HEAVY", "HORSE", "TRUCK TRACTOR", "RIGID", "TIPPER", "LORRY"}) TYPE_WORDS.put(w, "TRUCK");
        for (String w : new String[]{"BUS", "KOMBI", "QUANTUM", "TAXI"}) TYPE_WORDS.put(w, "MINIBUS");
        for (String w : new String[]{"MOTORBIKE", "BIKE", "QUAD"}) TYPE_WORDS.put(w, "MOTORCYCLE");
        for (String w : new String[]{"PANEL VAN", "DELIVERY VAN"}) TYPE_WORDS.put(w, "VAN");
    }

    private static final DateTimeFormatter[] DATE_FORMATS = {
            DateTimeFormatter.ofPattern("uuuu-M-d"), DateTimeFormatter.ofPattern("d/M/uuuu"),
            DateTimeFormatter.ofPattern("uuuu/M/d"), DateTimeFormatter.ofPattern("d-M-uuuu"), DateTimeFormatter.ofPattern("d.M.uuuu")};

    // ── Vehicles ─────────────────────────────────────────────────────────

    public record VehicleRow(String registration, String make, String model, String year, String vehicleType, String fuelType,
                             String colour, String vin, String engineNumber, String odometer, String licenceDiscExpiry,
                             String roadworthyExpiry, String insuranceExpiry, String serviceIntervalKm,
                             String tankCapacityLitres, String gvmKg, String notes) {}

    public record VehicleParsed(String registration, String make, String model, Integer year, String vehicleType, String fuelType,
                                String colour, String vin, String engineNumber, int odometer, LocalDate licenceDiscExpiry,
                                LocalDate roadworthyExpiry, LocalDate insuranceExpiry, int serviceIntervalKm,
                                BigDecimal tankCapacityLitres, Integer gvmKg, String notes) {}

    public record VehicleContext(Set<String> registrations, Set<String> vins, Set<String> engineNumbers, LocalDate today) {}

    public record VehicleResult(int line, String key, String status, String message, VehicleParsed parsed) {}

    /** The header is line 1, so the first row is line 2. */
    public static List<VehicleResult> planVehicles(List<VehicleRow> rows, VehicleContext ctx) {
        List<VehicleResult> out = new ArrayList<>();
        Map<String, Integer> seenReg = new HashMap<>(), seenVin = new HashMap<>(), seenEngine = new HashMap<>();
        for (int i = 0; i < rows.size(); i++) {
            int line = i + 2;
            VehicleRow r = rows.get(i);
            String reg = registration(r.registration());
            if (reg == null) { out.add(new VehicleResult(line, clean(r.registration()), ERROR, "The registration is missing.", null)); continue; }
            String make = clean(r.make()), model = clean(r.model());
            if (make == null || model == null) { out.add(new VehicleResult(line, reg, ERROR, "Make and model are both needed.", null)); continue; }

            if (ctx.registrations().contains(reg)) { out.add(new VehicleResult(line, reg, DUPLICATE, "Already on file.", null)); continue; }
            if (seenReg.containsKey(reg)) { out.add(new VehicleResult(line, reg, DUPLICATE, "Repeated in the file (first on line " + seenReg.get(reg) + ").", null)); continue; }
            String vin = identifier(r.vin()), engine = identifier(r.engineNumber());
            if (vin != null && ctx.vins().contains(vin)) { out.add(new VehicleResult(line, reg, DUPLICATE, "The VIN " + vin + " is already on another vehicle.", null)); continue; }
            if (vin != null && seenVin.containsKey(vin)) { out.add(new VehicleResult(line, reg, DUPLICATE, "The VIN is repeated in the file (line " + seenVin.get(vin) + ").", null)); continue; }
            if (engine != null && ctx.engineNumbers().contains(engine)) { out.add(new VehicleResult(line, reg, DUPLICATE, "The engine number " + engine + " is already on another vehicle.", null)); continue; }
            if (engine != null && seenEngine.containsKey(engine)) { out.add(new VehicleResult(line, reg, DUPLICATE, "The engine number is repeated in the file (line " + seenEngine.get(engine) + ").", null)); continue; }

            String[] problem = new String[1];
            Integer year = wholeNumber(r.year(), 1950, ctx.today().getYear() + 1, "Year", problem);
            String type = r.vehicleType() == null || r.vehicleType().isBlank() ? "OTHER" : TYPE_WORDS.get(r.vehicleType().trim().toUpperCase(Locale.ROOT));
            if (type == null && problem[0] == null) problem[0] = "Vehicle type \"" + r.vehicleType().trim() + "\" is not one of " + String.join(", ", VEHICLE_TYPES) + ".";
            String fuel = r.fuelType() == null || r.fuelType().isBlank() ? "DIESEL" : r.fuelType().trim().toUpperCase(Locale.ROOT);
            if (!FUEL_TYPES.contains(fuel) && problem[0] == null) problem[0] = "Fuel type \"" + r.fuelType().trim() + "\" is not one of " + String.join(", ", FUEL_TYPES) + ".";
            Integer odo = problem[0] != null ? null : wholeNumber(r.odometer(), 0, 3_000_000, "Odometer", problem);
            LocalDate disc = problem[0] != null ? null : date(r.licenceDiscExpiry(), "Licence disc expiry", problem);
            LocalDate rw = problem[0] != null ? null : date(r.roadworthyExpiry(), "Roadworthy expiry", problem);
            LocalDate ins = problem[0] != null ? null : date(r.insuranceExpiry(), "Insurance expiry", problem);
            Integer interval = problem[0] != null ? null : wholeNumber(r.serviceIntervalKm(), 1_000, 100_000, "Service interval", problem);
            BigDecimal tank = problem[0] != null ? null : decimal(r.tankCapacityLitres(), 1, 2_000, "Tank capacity", problem);
            Integer gvm = problem[0] != null ? null : wholeNumber(r.gvmKg(), 1, 100_000, "GVM", problem);
            if (problem[0] != null) { out.add(new VehicleResult(line, reg, ERROR, problem[0], null)); continue; }

            seenReg.put(reg, line);
            if (vin != null) seenVin.put(vin, line);
            if (engine != null) seenEngine.put(engine, line);
            out.add(new VehicleResult(line, reg, OK, null, new VehicleParsed(reg, make, model, year, type, fuel, clean(r.colour()), vin, engine,
                    odo == null ? 0 : odo, disc, rw, ins, interval == null ? 10_000 : interval, tank, gvm, clean(r.notes()))));
        }
        return out;
    }

    // ── Drivers ──────────────────────────────────────────────────────────

    public record DriverRow(String firstName, String lastName, String phone, String email, String idNumber, String licenseNumber,
                            String licenseCode, String licenseExpiry, String prdpRequired, String prdpNumber, String prdpCategory,
                            String prdpExpiry, String department) {}

    public record DriverParsed(String firstName, String lastName, String phone, String email, String idNumber, String licenseNumber,
                               String licenseCode, LocalDate licenseExpiry, boolean prdpRequired, String prdpNumber,
                               String prdpCategory, LocalDate prdpExpiry, String department) {}

    public record DriverContext(Set<String> idNumbers, Set<String> licenseNumbers, LocalDate today) {}

    public record DriverResult(int line, String key, String status, String message, DriverParsed parsed) {}

    public static List<DriverResult> planDrivers(List<DriverRow> rows, DriverContext ctx) {
        List<DriverResult> out = new ArrayList<>();
        Map<String, Integer> seenId = new HashMap<>(), seenLicence = new HashMap<>();
        for (int i = 0; i < rows.size(); i++) {
            int line = i + 2;
            DriverRow r = rows.get(i);
            String first = clean(r.firstName()), last = clean(r.lastName());
            String name = ((first == null ? "" : first) + " " + (last == null ? "" : last)).trim();
            if (first == null || last == null) { out.add(new DriverResult(line, name, ERROR, "First name and last name are both needed.", null)); continue; }

            String id = identifier(r.idNumber()), licence = identifier(r.licenseNumber());
            if (id != null && ctx.idNumbers().contains(id)) { out.add(new DriverResult(line, name, DUPLICATE, "A driver with this ID number is already on file.", null)); continue; }
            if (id != null && seenId.containsKey(id)) { out.add(new DriverResult(line, name, DUPLICATE, "The ID number is repeated in the file (line " + seenId.get(id) + ").", null)); continue; }
            if (licence != null && ctx.licenseNumbers().contains(licence)) { out.add(new DriverResult(line, name, DUPLICATE, "A driver with this licence number is already on file.", null)); continue; }
            if (licence != null && seenLicence.containsKey(licence)) { out.add(new DriverResult(line, name, DUPLICATE, "The licence number is repeated in the file (line " + seenLicence.get(licence) + ").", null)); continue; }

            String[] problem = new String[1];
            if (id != null && id.matches("\\d{13}") && !luhnOk(id)) problem[0] = "The ID number " + id + " does not pass the ID check digit. Check for a typing slip.";
            String email = clean(r.email());
            if (problem[0] == null && email != null && !email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) problem[0] = "The email address \"" + email + "\" does not look right.";
            String code = clean(r.licenseCode());
            if (code != null) code = code.toUpperCase(Locale.ROOT).replace(" ", "");
            if (problem[0] == null && code != null && !LICENCE_CODES.contains(code)) problem[0] = "Licence code \"" + code + "\" is not one of " + String.join(", ", LICENCE_CODES) + ".";
            LocalDate licenceExpiry = problem[0] != null ? null : date(r.licenseExpiry(), "Licence expiry", problem);
            Boolean prdpRequired = problem[0] != null ? null : yesNo(r.prdpRequired(), "PrDP required", problem);
            String category = clean(r.prdpCategory());
            if (category != null) category = category.toUpperCase(Locale.ROOT);
            if (problem[0] == null && category != null && !PRDP_CATEGORIES.contains(category)) problem[0] = "PrDP category \"" + category + "\" is not one of " + String.join(", ", PRDP_CATEGORIES) + ".";
            LocalDate prdpExpiry = problem[0] != null ? null : date(r.prdpExpiry(), "PrDP expiry", problem);
            boolean needsPrdp = Boolean.TRUE.equals(prdpRequired) || category != null || prdpExpiry != null;
            if (problem[0] == null && needsPrdp && prdpExpiry == null) problem[0] = "A PrDP needs its expiry date, so the reminder can work.";
            if (problem[0] != null) { out.add(new DriverResult(line, name, ERROR, problem[0], null)); continue; }

            if (id != null) seenId.put(id, line);
            if (licence != null) seenLicence.put(licence, line);
            out.add(new DriverResult(line, name, OK, null, new DriverParsed(first, last, clean(r.phone()), email, id, licence, code, licenceExpiry,
                    needsPrdp, clean(r.prdpNumber()), category, prdpExpiry, clean(r.department()))));
        }
        return out;
    }

    // ── Shared ───────────────────────────────────────────────────────────

    public static void requireRowCount(int rows) {
        if (rows < 1) throw new IllegalArgumentException("The file has no rows to import.");
        if (rows > MAX_ROWS) throw new IllegalArgumentException("Import at most " + MAX_ROWS + " rows at a time. Split the file and import it in parts.");
    }

    public static long count(List<? extends Object> results, String status) {
        long n = 0;
        for (Object o : results) {
            String s = o instanceof VehicleResult v ? v.status() : o instanceof DriverResult d ? d.status() : null;
            if (status.equals(s)) n++;
        }
        return n;
    }

    /** Upper-case, spaces trimmed and runs of spaces made one; null when blank. */
    static String registration(String s) {
        String c = clean(s);
        return c == null ? null : c.toUpperCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    /** Upper-case with no spaces, for VINs, engine numbers, ID and licence numbers; null when blank. */
    static String identifier(String s) {
        String c = clean(s);
        return c == null ? null : c.toUpperCase(Locale.ROOT).replaceAll("\\s+", "");
    }

    static String clean(String s) {
        if (s == null) return null;
        String t = s.replace(" ", " ").trim();
        return t.isEmpty() ? null : t;
    }

    static Integer wholeNumber(String s, int min, int max, String what, String[] problem) {
        String c = clean(s);
        if (c == null) return null;
        String digits = c.replace(" ", "").replace(",", "");
        if (digits.matches("\\d+\\.0+")) digits = digits.substring(0, digits.indexOf('.'));
        try {
            long v = Long.parseLong(digits);
            if (v < min || v > max) { problem[0] = what + " must be between " + min + " and " + max + "."; return null; }
            return (int) v;
        } catch (NumberFormatException e) {
            problem[0] = what + " \"" + c + "\" is not a whole number.";
            return null;
        }
    }

    static BigDecimal decimal(String s, int min, int max, String what, String[] problem) {
        String c = clean(s);
        if (c == null) return null;
        try {
            BigDecimal v = new BigDecimal(c.replace(" ", "").replace(',', '.'));
            if (v.compareTo(BigDecimal.valueOf(min)) < 0 || v.compareTo(BigDecimal.valueOf(max)) > 0) { problem[0] = what + " must be between " + min + " and " + max + "."; return null; }
            return v;
        } catch (NumberFormatException e) {
            problem[0] = what + " \"" + c + "\" is not a number.";
            return null;
        }
    }

    /** Year-first or day-first, with / - or . between the parts. Null when blank; a message in {@code problem} when unreadable. */
    static LocalDate date(String s, String what, String[] problem) {
        String c = clean(s);
        if (c == null) return null;
        for (DateTimeFormatter f : DATE_FORMATS) {
            try { return LocalDate.parse(c, f); } catch (DateTimeParseException ignored) { /* try the next */ }
        }
        problem[0] = what + " \"" + c + "\" is not a date. Use 2027-03-31 or 31/03/2027.";
        return null;
    }

    static Boolean yesNo(String s, String what, String[] problem) {
        String c = clean(s);
        if (c == null) return null;
        return switch (c.toLowerCase(Locale.ROOT)) {
            case "yes", "y", "true", "1", "required" -> Boolean.TRUE;
            case "no", "n", "false", "0" -> Boolean.FALSE;
            default -> { problem[0] = what + " must be Yes or No."; yield null; }
        };
    }

    /** The check digit of a 13-digit South African ID number. */
    static boolean luhnOk(String id) {
        int sum = 0;
        for (int i = 0; i < id.length(); i++) {
            int d = id.charAt(i) - '0';
            if ((id.length() - i) % 2 == 0) { d *= 2; if (d > 9) d -= 9; }
            sum += d;
        }
        return sum % 10 == 0;
    }
}
