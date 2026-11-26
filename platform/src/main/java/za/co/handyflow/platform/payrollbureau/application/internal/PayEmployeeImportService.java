package za.co.handyflow.platform.payrollbureau.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.payrollbureau.domain.model.PayEmployee;
import za.co.handyflow.platform.payrollbureau.domain.model.PayGroup;
import za.co.handyflow.platform.payrollbureau.domain.repository.PayClientRepository;
import za.co.handyflow.platform.payrollbureau.domain.repository.PayEmployeeRepository;
import za.co.handyflow.platform.payrollbureau.domain.repository.PayGroupRepository;
import za.co.handyflow.platform.payrollbureau.domain.rules.EmployeeImportRules;
import za.co.handyflow.platform.payrollbureau.domain.rules.EmployeeImportRules.Parsed;
import za.co.handyflow.platform.payrollbureau.dto.CreatePayEmployeeRequest;
import za.co.handyflow.platform.payrollbureau.dto.PayImportDtos.Preview;
import za.co.handyflow.platform.payrollbureau.dto.PayImportDtos.Row;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/**
 * Bulk employee import from CSV or Excel. The same call previews (nothing saved) or commits: committing re-reads the file and
 * re-checks every row, so what is saved is exactly what was valid at that moment. Existing employees (same ID number) are skipped.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayEmployeeImportService {

    private static final long MAX_BYTES = 1024L * 1024;

    private final PayClientRepository clientRepo;
    private final PayEmployeeRepository employeeRepo;
    private final PayGroupRepository groupRepo;
    private final PayrollBureauService bureauService;

    @Transactional
    public Preview run(TenantId tenantId, UUID clientId, MultipartFile file, boolean commit) {
        UUID tid = tenantId.getValue();
        clientRepo.findActiveById(tid, clientId).orElseThrow(() -> new ResourceNotFoundException("PayClient", clientId.toString()));
        List<List<String>> table = read(file);
        if (table.isEmpty()) throw bad("The file is empty.", "EMPTY_FILE");
        EmployeeImportRules.Layout layout = EmployeeImportRules.layout(table.get(0));
        String fileName = file.getOriginalFilename() == null ? "import" : file.getOriginalFilename();
        if (!layout.missing().isEmpty()) {
            return new Preview(fileName, false, layout.missing(), layout.ignored(), 0, 0, 0, 0, 0, List.of());
        }
        if (table.size() - 1 > EmployeeImportRules.MAX_ROWS) {
            throw bad("The file has more than " + EmployeeImportRules.MAX_ROWS + " rows. Split it and import in parts.", "TOO_MANY_ROWS");
        }

        Set<String> existingIds = new HashSet<>();
        for (PayEmployee e : employeeRepo.findActiveByClient(clientId)) if (e.getIdNumber() != null) existingIds.add(e.getIdNumber());
        Map<String, PayGroup> groups = new HashMap<>();
        for (PayGroup g : groupRepo.findByClient(tid, clientId)) if (g.isActive()) groups.put(g.getName().trim().toLowerCase(Locale.ROOT), g);

        LocalDate today = LocalDate.now(ZoneId.of("Africa/Johannesburg"));
        Set<String> seenInFile = new HashSet<>();
        List<Row> rows = new ArrayList<>();
        int valid = 0, duplicates = 0, errors = 0, imported = 0;
        for (int i = 1; i < table.size(); i++) {
            List<String> cells = table.get(i);
            Map<String, String> raw = new HashMap<>();
            layout.columns().forEach((col, field) -> { if (col < cells.size()) raw.put(field, cells.get(col)); });
            Parsed p = EmployeeImportRules.check(raw, today);
            List<String> problems = new ArrayList<>(p.problems());
            PayGroup group = null;
            if (p.payGroup() != null) {
                group = groups.get(p.payGroup().trim().toLowerCase(Locale.ROOT));
                if (group == null) problems.add("There is no active pay group called \"" + p.payGroup() + "\" for this client.");
            }
            String status = "VALID";
            if (!problems.isEmpty()) status = "ERROR";
            else if (p.idNumber() != null && (existingIds.contains(p.idNumber()) || !seenInFile.add(p.idNumber()))) {
                status = "DUPLICATE";
                problems.add(existingIds.contains(p.idNumber()) ? "An employee with this ID number already exists for this client. Skipped." : "This ID number appears earlier in the file. Skipped.");
            }
            String employeeNumber = null;
            if ("VALID".equals(status)) {
                valid++;
                if (commit) {
                    var created = bureauService.createEmployee(tenantId, clientId, new CreatePayEmployeeRequest(p.firstName(), p.lastName(), p.idNumber(),
                            p.dateOfBirth(), p.email(), p.taxNumber(), p.phone(), p.grossSalary(), p.travelAllowance(), p.pensionContribution(),
                            p.medicalAidContribution(), p.bankName(), p.bankAccountNumber(), p.bankBranchCode(), p.startDate()));
                    employeeNumber = created.employeeNumber();
                    if (group != null) {
                        PayEmployee e = employeeRepo.findActiveById(tid, created.id()).orElseThrow();
                        e.assignToGroup(group.getId());
                        employeeRepo.save(e);
                    }
                    status = "IMPORTED";
                    imported++;
                }
            } else if ("DUPLICATE".equals(status)) duplicates++;
            else errors++;
            rows.add(new Row(i + 1, status, problems, p.warnings(), p.firstName(), p.lastName(), p.idNumber(), p.startDate(), p.grossSalary(), p.payGroup(), employeeNumber));
        }
        if (commit) log.info("Payroll bureau employee import tenant={} client={} imported={} duplicates={} errors={}", tid, clientId, imported, duplicates, errors);
        return new Preview(fileName, commit, List.of(), layout.ignored(), rows.size(), valid, duplicates, errors, imported, rows);
    }

    // ── reading the file ──

    private List<List<String>> read(MultipartFile file) {
        if (file == null || file.isEmpty()) throw bad("Choose a file to import.", "EMPTY_FILE");
        if (file.getSize() > MAX_BYTES) throw bad("The file is larger than 1 MB. Split it and import in parts.", "FILE_TOO_LARGE");
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        try {
            byte[] bytes = file.getBytes();
            if (name.endsWith(".xlsx")) return readXlsx(bytes);
            if (name.endsWith(".csv") || name.endsWith(".txt")) return EmployeeImportRules.parseCsv(decode(bytes));
        } catch (IOException | RuntimeException e) {
            if (e instanceof HandyFlowException h) throw h;
            log.warn("Employee import file could not be read: {}", e.toString());
            throw bad("That file could not be read. Save it as .csv or .xlsx and try again.", "UNREADABLE_FILE");
        }
        throw bad("Use a .csv or .xlsx file. Older .xls files are not supported.", "UNSUPPORTED_FILE");
    }

    private static String decode(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            return new String(bytes, StandardCharsets.ISO_8859_1); // Excel's "CSV" on Windows
        }
    }

    private static List<List<String>> readXlsx(byte[] bytes) throws IOException {
        try (InputStream in = new java.io.ByteArrayInputStream(bytes); Workbook wb = WorkbookFactory.create(in)) {
            if (wb.getNumberOfSheets() == 0) return List.of();
            Sheet sheet = wb.getSheetAt(0);
            DataFormatter fmt = new DataFormatter(Locale.ENGLISH);
            List<List<String>> out = new ArrayList<>();
            int width = 0;
            for (org.apache.poi.ss.usermodel.Row r : sheet) if (r.getLastCellNum() > width) width = r.getLastCellNum();
            width = Math.min(width, 60);
            for (int i = sheet.getFirstRowNum(); i <= sheet.getLastRowNum() && out.size() <= EmployeeImportRules.MAX_ROWS + 1; i++) {
                org.apache.poi.ss.usermodel.Row r = sheet.getRow(i);
                List<String> cells = new ArrayList<>();
                for (int c = 0; c < width; c++) cells.add(r == null ? "" : cell(r.getCell(c), fmt));
                if (cells.stream().anyMatch(s -> !s.isBlank())) out.add(cells);
            }
            return out;
        }
    }

    private static String cell(Cell c, DataFormatter fmt) {
        if (c == null) return "";
        CellType t = c.getCellType() == CellType.FORMULA ? c.getCachedFormulaResultType() : c.getCellType();
        if (t == CellType.NUMERIC) {
            if (DateUtil.isCellDateFormatted(c)) return c.getLocalDateTimeCellValue().toLocalDate().toString();
            return new BigDecimal(Double.toString(c.getNumericCellValue())).stripTrailingZeros().toPlainString();
        }
        if (t == CellType.BOOLEAN) return String.valueOf(c.getBooleanCellValue());
        return fmt.formatCellValue(c).trim();
    }

    private static HandyFlowException bad(String message, String code) { return new HandyFlowException(message, HttpStatus.BAD_REQUEST, code); }
}
