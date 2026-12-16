package za.co.handyflow.platform.supplychain.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.supplychain.application.StockFacade.Line;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StockLinesTest {

    private static final UUID A = new UUID(0, 1);
    private static final UUID B = new UUID(0, 2);

    private static Line line(UUID item, String qty) { return new Line(item, new BigDecimal(qty)); }

    @Test void linesForTheSameItemAreAddedTogetherAndSortedByItem() {
        List<Line> merged = StockLines.merge(List.of(line(B, "1"), line(A, "2"), line(B, "0.5")));
        assertThat(merged).extracting(Line::catalogueItemId).containsExactly(A, B);
        assertThat(merged.get(0).qty()).isEqualByComparingTo("2");
        assertThat(merged.get(1).qty()).isEqualByComparingTo("1.5");
    }

    @Test void emptyZeroNegativeAndItemlessLinesAreRefused() {
        assertThatThrownBy(() -> StockLines.merge(List.of())).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> StockLines.merge(null)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> StockLines.merge(List.of(line(A, "0")))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> StockLines.merge(List.of(line(A, "-1")))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> StockLines.merge(List.of(line(null, "1")))).isInstanceOf(BusinessException.class);
    }
}
