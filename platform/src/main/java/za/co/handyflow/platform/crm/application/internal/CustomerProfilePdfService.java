package za.co.handyflow.platform.crm.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.shared.document.RecordDocument;
import za.co.handyflow.platform.shared.document.DocumentRenderer;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.crm.domain.model.Customer;
import za.co.handyflow.platform.crm.domain.repository.CustomerActivityRepository;
import za.co.handyflow.platform.crm.domain.repository.CustomerRepository;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.io.IOException;
import java.io.OutputStream;
import java.util.UUID;

/** The customer profile as a PDF: details, tags, notes and the last 20 entries of the activity timeline, newest first. What it says stands in {@link CrmRecordPages}. */
@Slf4j
@Service
@RequiredArgsConstructor
public class CustomerProfilePdfService {

    private static final int TIMELINE_LIMIT = 20;

    private final CustomerRepository         customerRepository;
    private final CustomerActivityRepository activityRepository;
    private final DocumentRenderer printer;

    @Transactional(readOnly = true)
    public void generateProfile(TenantId tenantId, UUID customerId, OutputStream out)
            throws IOException {
        var customer = customerRepository.findActiveById(tenantId, customerId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer", customerId.toString()));

        var activities = activityRepository.findByCustomer(
                tenantId, customerId,
                PageRequest.of(0, TIMELINE_LIMIT, Sort.by("createdAt").descending())
        ).getContent();

        out.write(printer.pdf(RecordDocument.TEMPLATE, CrmRecordPages.profile(customer, activities, java.time.Instant.now()).model()));

        log.info("[CRM] Profile PDF generated for customer={} tenant={}", customerId, tenantId);
    }
}
