package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import za.co.handyflow.platform.pos.domain.model.PosCashSession;
import za.co.handyflow.platform.pos.domain.repository.*;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.TenantId;

import za.co.handyflow.platform.accounting.application.PostingKeys;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.anyIterable;
import za.co.handyflow.platform.catalogue.CatalogueFacade;
import za.co.handyflow.platform.catalogue.CatalogueItemSummary;
import za.co.handyflow.platform.pos.dto.UntypedItemsResponse;

/** Items POS sold that the catalogue holds no type for (S1), through the service. Read-only. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosUntypedItemsServiceTest {

    @Mock PosTransactionRepository transactionRepo;
    @Mock CatalogueFacade catalogueFacade;
    @InjectMocks PosService service;

    private final TenantId tenant = TenantId.generate();
    private static final java.time.LocalDate DAY = java.time.LocalDate.of(2026, 12, 1);

    private static CatalogueItemSummary item(UUID id, String name, String type) {
        return new CatalogueItemSummary(id, name, null, "each", new BigDecimal("10"), new BigDecimal("15"), null, "SKU-" + name, null, type, "ACTIVE", false);
    }

    private static Object[] soldRow(UUID id, String qty) { return new Object[]{id, new BigDecimal(qty), java.time.Instant.parse("2026-12-01T10:00:00Z")}; }

    @Test void listsOnlyItemsWithNoTypeAndItemsTheCatalogueCannotFind() {
        UUID typed = UUID.randomUUID(), untyped = UUID.randomUUID(), gone = UUID.randomUUID();
        when(transactionRepo.catalogueItemsSold(any(), any(), any(), any()))
                .thenReturn(List.of(soldRow(typed, "9"), soldRow(untyped, "4"), soldRow(gone, "2")));
        when(catalogueFacade.findItemById(tenant, typed)).thenReturn(Optional.of(item(typed, "Mug", "PRODUCT")));
        when(catalogueFacade.findItemById(tenant, untyped)).thenReturn(Optional.of(item(untyped, "Wash", null)));
        when(catalogueFacade.findItemById(tenant, gone)).thenReturn(Optional.empty());

        UntypedItemsResponse r = service.untypedItems(tenant, DAY, DAY);

        assertThat(r.itemsChecked()).isEqualTo(3);
        assertThat(r.itemsCapped()).isFalse();
        assertThat(r.items()).extracting(UntypedItemsResponse.Line::kind).containsExactly("NO_TYPE", "NOT_FOUND");
        assertThat(r.items().get(0).name()).isEqualTo("Wash");
        assertThat(r.timeZone()).isEqualTo("Africa/Johannesburg");
        assertThat(r.notes()).isNotEmpty();
    }

    @Test void saysWhenMoreItemsExistThanWereChecked() {
        List<Object[]> many = new java.util.ArrayList<>();
        for (int i = 0; i < 501; i++) many.add(soldRow(UUID.randomUUID(), "1"));
        when(transactionRepo.catalogueItemsSold(any(), any(), any(), any())).thenReturn(many);
        UntypedItemsResponse r = service.untypedItems(tenant, DAY, DAY);
        assertThat(r.itemsCapped()).isTrue();
        assertThat(r.itemsChecked()).isEqualTo(500);
    }

    @Test void aQuietPeriodGivesAnEmptyList() {
        when(transactionRepo.catalogueItemsSold(any(), any(), any(), any())).thenReturn(List.of());
        UntypedItemsResponse r = service.untypedItems(tenant, DAY, DAY);
        assertThat(r.items()).isEmpty();
        assertThat(r.itemsChecked()).isZero();
    }

    @Test void aBadRangeIsRefused() {
        assertThatThrownBy(() -> service.untypedItems(tenant, DAY, DAY.minusDays(1))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.untypedItems(tenant, DAY, DAY.plusDays(400))).isInstanceOf(BusinessException.class);
    }
}
