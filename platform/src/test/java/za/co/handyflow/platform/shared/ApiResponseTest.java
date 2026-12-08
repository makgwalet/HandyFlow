package za.co.handyflow.platform.shared;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ApiResponseTest {
    private final ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule());

    @Test
    void anErrorWithACodeCarriesItInTheJson() throws Exception {
        var node = json.readTree(json.writeValueAsString(ApiResponse.error("You created this plan.", "SEGREGATION_OF_DUTIES")));
        assertEquals("SEGREGATION_OF_DUTIES", node.get("errorCode").asText());
        assertFalse(node.get("success").asBoolean());
    }

    @Test
    void repliesWithoutACodeAreUnchanged() throws Exception {
        assertFalse(json.readTree(json.writeValueAsString(ApiResponse.error("Nope"))).has("errorCode"));
        assertFalse(json.readTree(json.writeValueAsString(ApiResponse.success("ok"))).has("errorCode"));
    }
}
