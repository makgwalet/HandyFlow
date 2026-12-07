package za.co.handyflow.platform.fuel.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.fuel.domain.model.FuelDelivery;
import za.co.handyflow.platform.fuel.domain.repository.FuelDeliveryRepository;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.util.Map;
import java.util.UUID;

/**
 * The fuel delivery receipt (A5): proof of delivery with the receiver's signature. Layout is
 * {@code resources/documents/fuel-delivery-receipt.html}; wording and the signature rule are in {@link FuelDeliveryReceiptModel}.
 * This is the last Fuel PDF moved off the old PDF libraries (iText 7, which is AGPL-licensed, and OpenPDF) onto the shared HTML renderer.
 * Times are South African time (the old receipt used the server's own zone).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DeliveryReceiptPdfService {

    private final FuelDeliveryRepository deliveryRepository;
    private final TenantFacade           tenantFacade;
    private final FuelSignatureStore     signatureStore;
    private final DocumentRenderer       renderer;

    @Transactional(readOnly = true)
    public byte[] generateReceipt(UUID deliveryId, TenantId tenantId) {
        FuelDelivery delivery = deliveryRepository.findActiveById(tenantId, deliveryId)
                .orElseThrow(() -> new ResourceNotFoundException("Delivery", deliveryId.toString()));
        if (!"DELIVERED".equals(delivery.getStatus())) {
            throw new IllegalStateException("Receipt can only be generated for completed deliveries");
        }
        TenantDetails tenant = tenantFacade.findTenantDetails(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant", tenantId.toString()));

        // Audit P0-3: stored evidence or an old inline data URI only; never fetches a URL.
        byte[] signature = null;
        String ref = delivery.getReceiverSignatureUrl();
        if (ref != null && !ref.isBlank()) {
            try {
                signature = signatureStore.read(delivery.getTenantId(), ref).orElse(null);
            } catch (RuntimeException ex) {
                log.warn("Could not load receiver signature for delivery {}: {}", deliveryId, ex.getMessage());
            }
        }

        FuelDeliveryReceiptModel doc = FuelDeliveryReceiptModel.of(delivery, tenant.companyName(), tenant.vatNumber(), signature);
        DocumentBranding brand = DocumentBranding.of(tenant.companyName(), tenantFacade.findBrandColor(tenantId).orElse(null), tenant.logoUrl(), null, true);
        byte[] pdf = renderer.pdf("fuel-delivery-receipt", Map.of("doc", doc, "brand", brand));
        log.info("Generated delivery receipt={} delivery={} bytes={}", delivery.getReceiptNumber(), deliveryId, pdf.length);
        return pdf;
    }
}
