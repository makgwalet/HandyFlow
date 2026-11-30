package za.co.handyflow.platform.catalogue.dto;

import java.util.UUID;

public record ItemBarcodeResponse(UUID id, String barcode, String note) {}
