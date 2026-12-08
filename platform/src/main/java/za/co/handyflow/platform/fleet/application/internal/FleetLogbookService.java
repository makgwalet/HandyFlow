package za.co.handyflow.platform.fleet.application.internal;

import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.fleet.domain.model.Trip;
import za.co.handyflow.platform.fleet.domain.model.Vehicle;
import za.co.handyflow.platform.fleet.domain.repository.TripRepository;
import za.co.handyflow.platform.fleet.domain.repository.VehicleRepository;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * SARS travel allowance logbook, as a PDF and as an Excel file, for one vehicle over a date range (the SA tax year,
 * 1 March to end of February, when none is given). Pass a driver to get a logbook of that driver's trips only.
 *
 * <p>The numbers come from {@link LogbookSummary}; the PDF layout is {@code resources/documents/fleet-logbook.html}
 * on the shared renderer, in the company's name, colour and logo. (This class used to draw the PDF with OpenPDF.)
 */
@Service
@RequiredArgsConstructor
public class FleetLogbookService {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd MMM yyyy");
    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final VehicleRepository vehicleRepository;
    private final TripRepository tripRepository;
    private final DocumentRenderer renderer;
    private final TenantFacade tenantFacade;

    // ── PDF ──────────────────────────────────────────────────────────────

    /** The PDF with the figures it was drawn from, so an issued copy can be kept alongside them. */
    public record Rendered(byte[] pdf, String docNumber, LogbookSummary summary, LocalDate from, LocalDate to) {}

    @Transactional(readOnly = true)
    public byte[] generatePdf(TenantId tenantId, UUID vehicleId, LocalDate from, LocalDate to, UUID driverId) {
        return render(tenantId, vehicleId, from, to, driverId).pdf();
    }

    @Transactional(readOnly = true)
    public Rendered render(TenantId tenantId, UUID vehicleId, LocalDate from, LocalDate to, UUID driverId) {
        Vehicle vehicle = findVehicle(tenantId, vehicleId);
        LocalDate[] range = resolveRange(from, to);
        List<Trip> trips = tripsFor(vehicleId, range, driverId);
        LogbookSummary summary = summarise(trips, driverId == null);

        TenantDetails tenant = tenantFacade.findTenantDetails(tenantId).orElse(null);
        String company = tenant == null ? null : tenant.companyName();
        DocumentBranding brand = DocumentBranding.of(company, tenantFacade.findBrandColor(tenantId).orElse(null),
                tenant == null ? null : tenant.logoUrl(), null, true);
        FleetLogbookModel doc = FleetLogbookModel.of(summary, brand.companyName(), vehicle.getRegistration(),
                vehicleLabel(vehicle), vehicle.getVin(), driverName(trips, driverId), range[0], range[1],
                ZonedDateTime.now(SAST));
        return new Rendered(renderer.pdf("fleet-logbook", Map.of("doc", doc, "brand", brand)), doc.docNumber(), summary, range[0], range[1]);
    }

    // ── Excel ────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public byte[] generateExcel(TenantId tenantId, UUID vehicleId, LocalDate from, LocalDate to, UUID driverId) {
        Vehicle vehicle = findVehicle(tenantId, vehicleId);
        LocalDate[] range = resolveRange(from, to);
        List<Trip> trips = tripsFor(vehicleId, range, driverId);
        LogbookSummary summary = summarise(trips, driverId == null);

        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("Logbook");

            CellStyle titleStyle = boldStyle(wb, 14);
            CellStyle labelStyle = boldStyle(wb, 10);
            CellStyle headerStyle = headerStyle(wb);
            CellStyle dateStyle = wb.createCellStyle();
            dateStyle.setDataFormat(wb.createDataFormat().getFormat("dd mmm yyyy"));

            int r = 0;
            r = writeRow(sheet, r, titleStyle, "Travel Logbook — " + vehicle.getRegistration());
            r = writeRow(sheet, r, null, "Period: " + range[0].format(DATE_FMT) + " to " + range[1].format(DATE_FMT));
            r = writeRow(sheet, r, null, "Vehicle: " + vehicleLabel(vehicle));
            r = writeRow(sheet, r, null, "Driver: " + (driverId == null ? "All drivers of this vehicle" : java.util.Objects.requireNonNullElse(driverName(trips, driverId), "Selected driver")));
            r++;

            r = writeRow(sheet, r, labelStyle, "Opening odometer",
                    summary.openingOdometer() != null ? String.valueOf(summary.openingOdometer()) : "—");
            r = writeRow(sheet, r, labelStyle, "Closing odometer",
                    summary.closingOdometer() != null ? String.valueOf(summary.closingOdometer()) : "—");
            r = writeRow(sheet, r, labelStyle, "Total km (closing less opening odometer)", String.valueOf(summary.totalKm()));
            r = writeRow(sheet, r, labelStyle, "Business km", String.valueOf(summary.businessKm()));
            r = writeRow(sheet, r, labelStyle, "Private km (includes not logged)", String.valueOf(summary.privateKm()));
            r = writeRow(sheet, r, labelStyle, "  of which not logged", String.valueOf(summary.unloggedKm()));
            r = writeRow(sheet, r, labelStyle, "Business %", String.format("%.1f%%", summary.businessPercent()));
            r++;

            Row header = sheet.createRow(r++);
            String[] cols = {"Date", "Driver", "Type", "Route and purpose", "Open km", "Close km", "Business km", "Private km"};
            for (int i = 0; i < cols.length; i++) {
                Cell c = header.createCell(i);
                c.setCellValue(cols[i]);
                c.setCellStyle(headerStyle);
            }

            for (LogbookSummary.Line l : summary.lines()) {
                Row row = sheet.createRow(r++);
                row.createCell(0).setCellValue(l.when().atZone(SAST).toLocalDate().format(DATE_FMT));
                row.createCell(1).setCellValue(l.driver() == null ? "" : l.driver());
                row.createCell(2).setCellValue(FleetLogbookModel.typeLabel(l.type()));
                row.createCell(3).setCellValue(l.route() == null ? "" : l.route());
                row.createCell(4).setCellValue(l.open());
                if (l.close() != null) row.createCell(5).setCellValue(l.close());
                if (l.businessKm() > 0) row.createCell(6).setCellValue(l.businessKm());
                if (l.privateKm() > 0) row.createCell(7).setCellValue(l.privateKm());
            }

            for (int i = 0; i < cols.length; i++) sheet.autoSizeColumn(i);

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            return out.toByteArray();
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Failed to generate logbook Excel", e);
        }
    }

    private int writeRow(Sheet sheet, int rowIndex, CellStyle style, String... values) {
        Row row = sheet.createRow(rowIndex);
        for (int i = 0; i < values.length; i++) {
            Cell cell = row.createCell(i);
            cell.setCellValue(values[i]);
            if (style != null) cell.setCellStyle(style);
        }
        return rowIndex + 1;
    }

    private CellStyle boldStyle(Workbook wb, int size) {
        CellStyle style = wb.createCellStyle();
        org.apache.poi.ss.usermodel.Font font = wb.createFont();
        font.setBold(true);
        font.setFontHeightInPoints((short) size);
        style.setFont(font);
        return style;
    }

    private CellStyle headerStyle(Workbook wb) {
        CellStyle style = wb.createCellStyle();
        org.apache.poi.ss.usermodel.Font font = wb.createFont();
        font.setBold(true);
        font.setColor(IndexedColors.WHITE.getIndex());
        style.setFont(font);
        style.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        return style;
    }

    // ── Helpers ───────────────────────────────────────────────────────────

    private Vehicle findVehicle(TenantId tenantId, UUID vehicleId) {
        return vehicleRepository.findActiveById(tenantId, vehicleId)
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle", vehicleId.toString()));
    }

    private List<Trip> fetchTrips(UUID vehicleId, LocalDate from, LocalDate to) {
        ZoneId sast = ZoneId.of("Africa/Johannesburg");
        var fromInstant = from.atStartOfDay(sast).toInstant();
        var toInstant = to.plusDays(1).atStartOfDay(sast).toInstant(); // exclusive upper bound, so 'to' day is included
        return tripRepository.findCompletedInRange(vehicleId, fromInstant, toInstant);
    }

    /**
     * Defaults to the current South African tax year (1 March – end of
     * February) when no explicit range is given — that's the period SARS
     * actually asks for, so it's the sensible default rather than "last 30
     * days" or similar.
     */
    private LocalDate[] resolveRange(LocalDate from, LocalDate to) {
        if (from != null && to != null) return new LocalDate[]{from, to};

        LocalDate today = LocalDate.now();
        LocalDate marchFirstThisYear = LocalDate.of(today.getYear(), 3, 1);
        int startYear = today.isBefore(marchFirstThisYear) ? today.getYear() - 1 : today.getYear();
        LocalDate start = LocalDate.of(startYear, 3, 1);
        LocalDate end = YearMonth.of(startYear + 1, 2).atEndOfMonth();
        return new LocalDate[]{start, end};
    }

    private List<Trip> tripsFor(UUID vehicleId, LocalDate[] range, UUID driverId) {
        List<Trip> all = fetchTrips(vehicleId, range[0], range[1]);
        if (driverId == null) return all;
        return all.stream().filter(t -> driverId.equals(t.getDriverId())).toList();
    }

    private LogbookSummary summarise(List<Trip> trips, boolean wholeVehicle) {
        List<LogbookSummary.Leg> legs = trips.stream().map(t -> new LogbookSummary.Leg(
                t.getStartAt(), t.getDriverName(), t.getTripType(),
                (t.getStartLocation() != null ? t.getStartLocation() : "—") + " → "
                        + (t.getEndLocation() != null ? t.getEndLocation() : "—")
                        + (t.getPurpose() != null ? " (" + t.getPurpose() + ")" : ""),
                t.getStartOdometer(), t.getEndOdometer())).toList();
        return LogbookSummary.from(legs, wholeVehicle);
    }

    private String vehicleLabel(Vehicle v) {
        return v.getMake() + " " + v.getModel() + (v.getYear() != null ? " (" + v.getYear() + ")" : "");
    }

    private String driverName(List<Trip> trips, UUID driverId) {
        if (driverId == null) return null;
        return trips.stream().map(Trip::getDriverName).filter(n -> n != null && !n.isBlank()).findFirst().orElse(null);
    }
}