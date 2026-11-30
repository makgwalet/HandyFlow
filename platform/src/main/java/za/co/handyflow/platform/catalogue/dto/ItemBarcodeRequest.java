package za.co.handyflow.platform.catalogue.dto;

import jakarta.validation.constraints.Size;

/** {@code barcode} blank with {@code generate} true asks for an in-store EAN-13. */
public record ItemBarcodeRequest(@Size(max = 40) String barcode, @Size(max = 60) String note, Boolean generate) {}
