package za.co.handyflow.platform.crm.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.crm.CrmCustomerCreator;
import za.co.handyflow.platform.crm.domain.model.CustomerType;
import za.co.handyflow.platform.crm.dto.CreateCustomerRequest;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
class CrmCustomerCreatorImpl implements CrmCustomerCreator {

    private static final Pattern PHONE = Pattern.compile("^(\\+|0)[\\d\\s\\-]{7,19}$");

    private final CustomerService customerService;

    @Override
    public UUID createCustomer(TenantId tenantId, String name, String email, String phone) {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("A name is required");
        String mail = email == null || email.isBlank() ? null : email.strip();
        String tel = phone == null || phone.isBlank() || !PHONE.matcher(phone.strip()).matches() ? null : phone.strip();
        return customerService.createCustomer(tenantId,
                new CreateCustomerRequest(name.strip(), mail, tel, null, null, null, CustomerType.CUSTOMER, null, null, Set.of())).id();
    }
}
