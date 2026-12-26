package za.co.handyflow.platform.config;

import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RequestReferenceFilterTest {

    private final RequestReferenceFilter filter = new RequestReferenceFilter();

    @Test
    void theAnswerAndTheLogCarryTheSameReference() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/billing");
        request.addHeader("X-Reference", "from\nthe caller");
        MockHttpServletResponse response = new MockHttpServletResponse();
        String[] logged = new String[1];

        filter.doFilter(request, response, (a, b) -> logged[0] = MDC.get("ref"));

        assertThat(response.getHeader("X-Reference")).matches("[2-9A-HJKMNP-Z]{4}-[2-9A-HJKMNP-Z]{4}").isEqualTo(logged[0]);
        assertThat(MDC.get("ref")).isNull();
    }

    @Test
    void aFailedRequestLeavesNothingBehindOnTheThread() {
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThatThrownBy(() -> filter.doFilter(new MockHttpServletRequest(), response, (a, b) -> { throw new IOException("boom"); }))
                .isInstanceOfAny(IOException.class, ServletException.class);

        assertThat(response.getHeader("X-Reference")).isNotBlank();
        assertThat(MDC.get("ref")).isNull();
    }

    @Test
    void referencesDiffer() {
        assertThat(java.util.stream.Stream.generate(RequestReferenceFilter::next).limit(1000).distinct().count()).isEqualTo(1000);
    }
}
