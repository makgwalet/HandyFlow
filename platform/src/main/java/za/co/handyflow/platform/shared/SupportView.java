package za.co.handyflow.platform.shared;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/** Lets a request of HandyFlow staff through and holds the answer back until it has been masked. What cannot be masked, such as a PDF or a spreadsheet, does not leave. */
final class SupportView {

    private static final ObjectMapper JSON = new ObjectMapper();

    private SupportView() {}

    static void show(HttpServletRequest request, HttpServletResponse response, FilterChain chain, Set<SupportGate.Hidden> hidden) throws ServletException, IOException {
        ContentCachingResponseWrapper held = new ContentCachingResponseWrapper(response);
        chain.doFilter(request, held);
        byte[] body = held.getContentAsByteArray();
        if (body.length == 0) { held.copyBodyToResponse(); return; }
        String type = held.getContentType();
        byte[] shown = null;
        if (type != null && type.toLowerCase(java.util.Locale.ROOT).contains("json")) {
            try {
                JsonNode answer = JSON.readTree(body);
                shown = JSON.writeValueAsBytes(SupportMask.mask(answer, hidden));
            } catch (IOException | RuntimeException e) { shown = null; }   // not JSON after all: it stays here
        }
        if (shown == null) {
            held.resetBuffer();
            held.setStatus(403);
            held.setContentType("application/json");
            shown = "{\"success\":false,\"errorCode\":\"SUPPORT_FILE_HIDDEN\",\"message\":\"Files cannot be opened in a support session, because nothing in them can be hidden.\"}".getBytes(StandardCharsets.UTF_8);
        } else held.resetBuffer();
        held.getOutputStream().write(shown);
        held.copyBodyToResponse();
    }
}
