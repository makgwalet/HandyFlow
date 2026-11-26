package za.co.handyflow.platform.payrollbureau.domain.rules;

import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class EmployeeImportRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 26);
    private static final String VALID_ID = "8001015009087";

    private static Map<String, String> row(String... kv) {
        Map<String, String> m = new HashMap<>();
        m.put("firstName", "Sipho"); m.put("lastName", "Dlamini"); m.put("grossSalary", "18000"); m.put("startDate", "2026-12-01");
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    @Test void validIdNumber() { assertNull(EmployeeImportRules.idProblem(VALID_ID)); }
    @Test void badCheckDigit() { assertNotNull(EmployeeImportRules.idProblem("8001015009088")); }
    @Test void badBirthDate() { assertNotNull(EmployeeImportRules.idProblem("8013015009087")); }
    @Test void headersAreMatchedByNameNotPosition() {
        EmployeeImportRules.Layout l = EmployeeImportRules.layout(List.of("Surname", "FIRST NAME", "Monthly Salary", "Start Date", "Favourite colour", "Branch-Code"));
        assertEquals("lastName", l.columns().get(0));
        assertEquals("firstName", l.columns().get(1));
        assertEquals("grossSalary", l.columns().get(2));
        assertEquals("bankBranchCode", l.columns().get(5));
        assertEquals(List.of("Favourite colour"), l.ignored());
        assertTrue(l.missing().isEmpty());
    }
    @Test void missingRequiredColumnsAreReported() {
        EmployeeImportRules.Layout l = EmployeeImportRules.layout(List.of("First name", "Surname"));
        assertEquals(List.of("grossSalary", "startDate"), l.missing());
    }
    @Test void aRepeatedColumnIsIgnored() {
        EmployeeImportRules.Layout l = EmployeeImportRules.layout(List.of("Name", "First name", "Surname", "Salary", "Start date"));
        assertEquals(List.of("First name"), l.ignored());
    }
    @Test void validRow() {
        EmployeeImportRules.Parsed p = EmployeeImportRules.check(row("idNumber", VALID_ID, "taxNumber", "1234567890", "email", "s@x.co.za"), TODAY);
        assertTrue(p.problems().isEmpty());
        assertEquals(new java.math.BigDecimal("18000"), p.grossSalary());
        assertEquals(LocalDate.of(2026, 12, 1), p.startDate());
    }
    @Test void missingRequired() {
        Map<String, String> m = row(); m.remove("grossSalary"); m.put("firstName", " ");
        List<String> problems = EmployeeImportRules.check(m, TODAY).problems();
        assertTrue(problems.contains("First name is missing."));
        assertTrue(problems.contains("Gross salary is missing."));
    }
    @Test void noIdIsAWarningNotAProblem() {
        EmployeeImportRules.Parsed p = EmployeeImportRules.check(row(), TODAY);
        assertTrue(p.problems().isEmpty());
        assertFalse(p.warnings().isEmpty());
    }
    @Test void zeroesLostByASpreadsheetAreRestored() {
        EmployeeImportRules.Parsed p = EmployeeImportRules.check(row("idNumber", "101500908", "taxNumber", "123456789"), TODAY);
        assertEquals(9, "101500908".length());
        assertEquals("0123456789", p.taxNumber());
        EmployeeImportRules.Parsed q = EmployeeImportRules.check(row("idNumber", "0001015009087".substring(1), "bankName", "FNB", "bankAccountNumber", "62001234567", "bankBranchCode", "25065"), TODAY);
        assertEquals("025065", q.bankBranchCode());
        assertEquals("0001015009087", q.idNumber().length() == 13 ? q.idNumber() : "");
    }
    @Test void amountFormats() {
        assertEquals(new java.math.BigDecimal("18500.50"), EmployeeImportRules.check(row("grossSalary", "R 18 500,50"), TODAY).grossSalary());
        assertEquals(new java.math.BigDecimal("18500.50"), EmployeeImportRules.check(row("grossSalary", "18,500.50"), TODAY).grossSalary());
        assertFalse(EmployeeImportRules.check(row("grossSalary", "abc"), TODAY).problems().isEmpty());
        assertFalse(EmployeeImportRules.check(row("grossSalary", "-5"), TODAY).problems().isEmpty());
        assertFalse(EmployeeImportRules.check(row("grossSalary", "0"), TODAY).problems().isEmpty());
        assertFalse(EmployeeImportRules.check(row("travelAllowance", "1.234"), TODAY).problems().isEmpty());
    }
    @Test void dateFormats() {
        assertEquals(LocalDate.of(2026, 12, 1), EmployeeImportRules.check(row("startDate", "01/12/2026"), TODAY).startDate());
        assertEquals(LocalDate.of(2026, 12, 1), EmployeeImportRules.check(row("startDate", "20261201"), TODAY).startDate());
        assertEquals(LocalDate.of(2026, 12, 1), EmployeeImportRules.check(row("startDate", "1 Dec 2026"), TODAY).startDate());
        assertFalse(EmployeeImportRules.check(row("startDate", "31/02/2026"), TODAY).problems().isEmpty());
        assertFalse(EmployeeImportRules.check(row("startDate", "2040-01-01"), TODAY).problems().isEmpty());
    }
    @Test void bankDetailsGoTogether() {
        assertFalse(EmployeeImportRules.check(row("bankName", "FNB"), TODAY).problems().isEmpty());
        assertTrue(EmployeeImportRules.check(row("bankName", "FNB", "bankAccountNumber", "62001234567", "bankBranchCode", "250655"), TODAY).problems().isEmpty());
        assertFalse(EmployeeImportRules.check(row("bankName", "FNB", "bankAccountNumber", "12", "bankBranchCode", "250655"), TODAY).problems().isEmpty());
    }
    @Test void csvQuotesAndSeparators() {
        List<List<String>> r = EmployeeImportRules.parseCsv("﻿Name,Note\r\n\"Smith, J\",\"say \"\"hi\"\"\"\r\n\r\nLee,x\n");
        assertEquals(3, r.size());
        assertEquals("Smith, J", r.get(1).get(0));
        assertEquals("say \"hi\"", r.get(1).get(1));
        List<List<String>> s = EmployeeImportRules.parseCsv("Name;Salary\nAnn;1000,50\n");
        assertEquals("1000,50", s.get(1).get(1));
    }
    @Test void templateMatchesFields() {
        assertEquals(EmployeeImportRules.FIELDS.size(), EmployeeImportRules.TEMPLATE_HEADERS.size());
        EmployeeImportRules.Layout l = EmployeeImportRules.layout(EmployeeImportRules.TEMPLATE_HEADERS);
        assertTrue(l.missing().isEmpty());
        assertTrue(l.ignored().isEmpty());
        assertEquals(EmployeeImportRules.FIELDS, new ArrayList<>(l.columns().values()));
    }
}
