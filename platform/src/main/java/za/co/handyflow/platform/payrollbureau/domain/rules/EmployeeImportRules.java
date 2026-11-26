package za.co.handyflow.platform.payrollbureau.domain.rules;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.*;

/** Reading and checking an employee import file. Pure: no files, no database. */
public final class EmployeeImportRules {
    private EmployeeImportRules() {}

    public static final int MAX_ROWS = 2000;

    /** Field keys, in template order. */
    public static final List<String> FIELDS = List.of("firstName", "lastName", "idNumber", "dateOfBirth", "taxNumber", "email", "phone",
            "grossSalary", "travelAllowance", "pensionContribution", "medicalAidContribution", "bankName", "bankAccountNumber", "bankBranchCode",
            "startDate", "payGroup");
    public static final List<String> REQUIRED = List.of("firstName", "lastName", "grossSalary", "startDate");

    /** Template header line, matching {@link #FIELDS}. */
    public static final List<String> TEMPLATE_HEADERS = List.of("First name", "Surname", "ID number", "Date of birth", "Tax number", "Email", "Phone",
            "Gross salary", "Travel allowance", "Pension contribution", "Medical aid contribution", "Bank name", "Account number", "Branch code",
            "Start date", "Pay group");

    private static final Map<String, String> ALIASES = new HashMap<>();
    static {
        alias("firstName", "firstname", "name", "givenname", "givennames", "firstnames");
        alias("lastName", "lastname", "surname", "familyname");
        alias("idNumber", "idnumber", "id", "idno", "said", "saidnumber", "identitynumber");
        alias("dateOfBirth", "dateofbirth", "dob", "birthdate", "birthday");
        alias("taxNumber", "taxnumber", "taxreference", "incometaxnumber", "taxno", "taxreferencenumber");
        alias("email", "email", "emailaddress");
        alias("phone", "phone", "cell", "cellphone", "mobile", "telephone", "phonenumber");
        alias("grossSalary", "grosssalary", "salary", "monthlysalary", "gross", "basicsalary", "monthlygrosssalary");
        alias("travelAllowance", "travelallowance", "travel");
        alias("pensionContribution", "pensioncontribution", "pension", "retirementcontribution");
        alias("medicalAidContribution", "medicalaidcontribution", "medicalaid", "medical");
        alias("bankName", "bankname", "bank");
        alias("bankAccountNumber", "accountnumber", "bankaccountnumber", "account", "accountno");
        alias("bankBranchCode", "branchcode", "bankbranchcode", "branch", "universalbranchcode");
        alias("startDate", "startdate", "datestarted", "employmentdate", "datehired", "datejoined", "commencementdate");
        alias("payGroup", "paygroup", "group", "payroll");
    }
    private static void alias(String field, String... names) { for (String n : names) ALIASES.put(n, field); }

    /** Which field a header cell means, or null when it is not one of ours. */
    public static String fieldFor(String header) {
        if (header == null) return null;
        return ALIASES.get(header.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", ""));
    }

    public record Layout(Map<Integer, String> columns, List<String> missing, List<String> ignored) {}

    public static Layout layout(List<String> headerRow) {
        Map<Integer, String> cols = new LinkedHashMap<>();
        List<String> ignored = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < headerRow.size(); i++) {
            String h = headerRow.get(i) == null ? "" : headerRow.get(i).trim();
            if (h.isEmpty()) continue;
            String f = fieldFor(h);
            if (f == null || !seen.add(f)) ignored.add(h); else cols.put(i, f);
        }
        List<String> missing = REQUIRED.stream().filter(r -> !seen.contains(r)).toList();
        return new Layout(cols, missing, ignored);
    }

    /** A checked row. {@code problems} stop it being imported; {@code warnings} do not. */
    public record Parsed(String firstName, String lastName, String idNumber, LocalDate dateOfBirth, String taxNumber, String email, String phone,
                         BigDecimal grossSalary, BigDecimal travelAllowance, BigDecimal pensionContribution, BigDecimal medicalAidContribution,
                         String bankName, String bankAccountNumber, String bankBranchCode, LocalDate startDate, String payGroup,
                         List<String> problems, List<String> warnings) {}

    public static Parsed check(Map<String, String> raw, LocalDate today) {
        List<String> problems = new ArrayList<>(), warnings = new ArrayList<>();
        String first = text(raw, "firstName"), last = text(raw, "lastName");
        if (first == null) problems.add("First name is missing.");
        if (last == null) problems.add("Surname is missing.");

        String id = digitsOnly(text(raw, "idNumber"));
        if (id != null && id.length() == 12) { id = "0" + id; warnings.add("ID number had 12 digits; a leading zero was added."); }
        if (id != null) { String p = idProblem(id); if (p != null) { problems.add(p); } }
        else warnings.add("No ID number, so duplicates cannot be checked.");

        String tax = digitsOnly(text(raw, "taxNumber"));
        if (tax != null && tax.length() == 9) { tax = "0" + tax; warnings.add("Tax number had 9 digits; a leading zero was added."); }
        if (tax != null && !tax.matches("\\d{10}")) { problems.add("A tax number has 10 digits."); }

        String email = text(raw, "email");
        if (email != null && !email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) problems.add("The email address is not valid.");

        BigDecimal gross = amount(raw, "grossSalary", problems);
        if (text(raw, "grossSalary") != null && gross != null && gross.signum() <= 0) problems.add("Gross salary must be above zero.");
        if (text(raw, "grossSalary") == null) problems.add("Gross salary is missing.");
        BigDecimal travel = amount(raw, "travelAllowance", problems), pension = amount(raw, "pensionContribution", problems), medical = amount(raw, "medicalAidContribution", problems);

        LocalDate dob = date(raw, "dateOfBirth", problems);
        LocalDate start = date(raw, "startDate", problems);
        if (text(raw, "startDate") == null) problems.add("Start date is missing.");
        if (start != null && (start.isBefore(LocalDate.of(1960, 1, 1)) || start.isAfter(today.plusDays(366)))) problems.add("The start date looks wrong.");
        if (dob != null && (dob.isBefore(LocalDate.of(1900, 1, 1)) || !dob.isBefore(today))) problems.add("The date of birth looks wrong.");

        String bank = text(raw, "bankName"), account = digitsOnly(text(raw, "bankAccountNumber")), branch = digitsOnly(text(raw, "bankBranchCode"));
        boolean anyBank = bank != null || account != null || branch != null;
        if (anyBank) {
            if (bank == null || account == null || branch == null) problems.add("Enter the bank, account number and branch code together.");
            else {
                if (branch.length() == 5) { branch = "0" + branch; warnings.add("Branch code had 5 digits; a leading zero was added."); }
                if (!branch.matches("\\d{6}")) problems.add("A branch code has 6 digits.");
                if (!account.matches("\\d{4,18}")) problems.add("An account number has 4 to 18 digits.");
            }
        }
        return new Parsed(first, last, id, dob, tax, email, text(raw, "phone"), gross, travel, pension, medical, bank, account, branch, start, text(raw, "payGroup"), problems, warnings);
    }

    /** Null when a 13-digit South African ID number is well formed (date and check digit). */
    public static String idProblem(String id) {
        if (!id.matches("\\d{13}")) return "A South African ID number has 13 digits.";
        int month = Integer.parseInt(id.substring(2, 4)), day = Integer.parseInt(id.substring(4, 6));
        if (month < 1 || month > 12 || day < 1 || day > 31) return "The ID number does not contain a valid birth date.";
        int sum = 0;
        for (int i = 0; i < 13; i++) {
            int d = id.charAt(12 - i) - '0';
            if (i % 2 == 1) { d *= 2; if (d > 9) d -= 9; }
            sum += d;
        }
        return sum % 10 == 0 ? null : "The ID number's check digit is wrong.";
    }

    // ── CSV ──

    /** Splits CSV text into rows of cells. Handles quotes, doubled quotes, a byte-order mark, and comma or semicolon separators. */
    public static List<List<String>> parseCsv(String text) {
        if (text == null) return List.of();
        if (text.startsWith("﻿")) text = text.substring(1);
        char sep = detectSeparator(text);
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"') { if (i + 1 < text.length() && text.charAt(i + 1) == '"') { cell.append('"'); i++; } else quoted = false; }
                else cell.append(c);
            } else if (c == '"') quoted = true;
            else if (c == sep) { row.add(cell.toString()); cell.setLength(0); }
            else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                row.add(cell.toString()); cell.setLength(0);
                if (!isBlank(row)) rows.add(row);
                row = new ArrayList<>();
            } else cell.append(c);
        }
        row.add(cell.toString());
        if (!isBlank(row)) rows.add(row);
        return rows;
    }

    private static char detectSeparator(String text) {
        int end = text.indexOf('\n');
        String first = end < 0 ? text : text.substring(0, end);
        long commas = first.chars().filter(c -> c == ',').count(), semis = first.chars().filter(c -> c == ';').count();
        return semis > commas ? ';' : ',';
    }

    private static boolean isBlank(List<String> row) { return row.stream().allMatch(s -> s == null || s.isBlank()); }

    // ── cells ──

    private static String text(Map<String, String> raw, String key) {
        String v = raw.get(key);
        return v == null || v.trim().isEmpty() ? null : v.trim();
    }

    private static String digitsOnly(String s) {
        if (s == null) return null;
        String d = s.replaceAll("[\\s\\-]", "");
        return d.isEmpty() ? null : d;
    }

    private static BigDecimal amount(Map<String, String> raw, String key, List<String> problems) {
        String v = text(raw, key);
        if (v == null) return null;
        String s = v.replaceAll("(?i)^R\\s*", "").replaceAll("[\\s ]", "");
        if (s.contains(",") && !s.contains(".")) s = s.replace(',', '.'); else s = s.replace(",", "");
        try {
            BigDecimal b = new BigDecimal(s);
            if (b.signum() < 0) { problems.add(label(key) + " cannot be negative."); return null; }
            if (b.compareTo(new BigDecimal("10000000")) > 0) { problems.add(label(key) + " is too large."); return null; }
            if (b.scale() > 2) { problems.add(label(key) + " has more than two decimals."); return null; }
            return b;
        } catch (NumberFormatException e) {
            problems.add(label(key) + " is not a number.");
            return null;
        }
    }

    private static final List<DateTimeFormatter> DATE_FORMATS = List.of(
            strict("uuuu-MM-dd"), strict("dd/MM/uuuu"), strict("d/M/uuuu"), strict("dd-MM-uuuu"), strict("uuuu/MM/dd"), strict("uuuuMMdd"), strict("d MMM uuuu"), strict("dd MMMM uuuu"));
    private static DateTimeFormatter strict(String p) { return DateTimeFormatter.ofPattern(p, Locale.ENGLISH).withResolverStyle(ResolverStyle.STRICT); }

    private static LocalDate date(Map<String, String> raw, String key, List<String> problems) {
        String v = text(raw, key);
        if (v == null) return null;
        for (DateTimeFormatter f : DATE_FORMATS) {
            try { return LocalDate.parse(v, f); } catch (RuntimeException ignored) { /* try the next format */ }
        }
        problems.add(label(key) + " is not a date I can read. Use yyyy-mm-dd.");
        return null;
    }

    private static String label(String key) {
        return switch (key) {
            case "grossSalary" -> "Gross salary"; case "travelAllowance" -> "Travel allowance"; case "pensionContribution" -> "Pension contribution";
            case "medicalAidContribution" -> "Medical aid contribution"; case "startDate" -> "Start date"; case "dateOfBirth" -> "Date of birth";
            default -> key;
        };
    }
}
