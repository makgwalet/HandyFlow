package za.co.handyflow.platform.fuel.application.internal;

import za.co.handyflow.platform.fuel.domain.model.FuelDelivery;
import za.co.handyflow.platform.shared.document.DocumentFormat;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What the fuel delivery receipt prints. Pure; the template only lays it out. The signature is shown only when an image was really captured:
 * a drawn image if it can be printed, a plain "signature on file" line if it exists but cannot be drawn, and an empty signature line otherwise.
 */
public record FuelDeliveryReceiptModel(
        String company, String vatNumber, String receiptNumber,
        String deliveredAt, String fuelType, String driver, String vehicle, String site,
        String litresOrdered, String litresDelivered, String price, String total,
        boolean hasMeters, String meterStart, String meterEnd,
        String receiverName, String receiverBadge, String onBehalfOf, String signatureDataUri, boolean signatureOnFile,
        String footerText) {

    private static final ZoneId SA = ZoneId.of("Africa/Johannesburg");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMMM yyyy HH:mm", Locale.ENGLISH).withZone(SA);
    private static final String DASH = "—";

    public boolean hasVat() { return vatNumber != null; }
    public boolean hasSite() { return site != null && !site.isBlank(); }
    public boolean hasOnBehalf() { return onBehalfOf != null; }
    public boolean hasSignatureImage() { return signatureDataUri != null; }

    /** @param signatureBytes the stored signature image, or null when none was captured or it could not be read */
    public static FuelDeliveryReceiptModel of(FuelDelivery d, String company, String vatNumber, byte[] signatureBytes) {
        String co = company == null || company.isBlank() ? "Company" : company.trim();
        String vat = vatNumber == null || vatNumber.isBlank() ? null : vatNumber.trim();
        String uri = FuelSignatureImage.dataUri(signatureBytes);
        boolean captured = d.getReceiverSignatureUrl() != null && !d.getReceiverSignatureUrl().isBlank();
        boolean onBehalf = d.isSignedOnBehalf() && d.getOnBehalfOf() != null && !d.getOnBehalfOf().isBlank();
        String receipt = d.getReceiptNumber() != null ? d.getReceiptNumber() : "PENDING";
        return new FuelDeliveryReceiptModel(co, vat, receipt,
                d.getDeliveredAt() != null ? WHEN.format(d.getDeliveredAt()) : "____________________",
                d.getFuelType(), blank(d.getDriverName()), blank(d.getVehicleReg()), address(d.getDeliveryAddress()),
                litres(d.getLitresOrdered()), litres(d.getLitresDelivered()),
                d.getPricePerLitre() == null ? DASH : DocumentFormat.money(d.getPricePerLitre()),
                d.getTotalAmount() == null ? DASH : DocumentFormat.money(d.getTotalAmount()),
                d.getMeterReadingStart() != null || d.getMeterReadingEnd() != null,
                litres(d.getMeterReadingStart()), litres(d.getMeterReadingEnd()),
                d.getReceiverName() == null ? "" : d.getReceiverName().trim(), d.getReceiverIdBadge() == null ? "" : d.getReceiverIdBadge().trim(),
                onBehalf ? d.getOnBehalfOf().trim() : null, uri, captured && signatureBytes != null && uri == null,
                "This document serves as proof of fuel delivery. Receipt No: " + receipt + " | " + co);
    }

    private static String litres(java.math.BigDecimal v) { return v == null ? DASH : FuelUsageReportModel.litres(v) + " L"; }

    private static String blank(String s) { return s == null || s.isBlank() ? "" : s.trim(); }

    static String address(Map<String, String> a) {
        if (a == null) return "";
        List<String> parts = new ArrayList<>();
        for (String k : new String[]{"street", "suburb", "city", "postalCode"}) {
            String v = a.get(k);
            if (v != null && !v.isBlank()) parts.add(v.trim());
        }
        return String.join(", ", parts);
    }
}
