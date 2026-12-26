package za.co.handyflow.platform.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.security.SecureRandom;

/**
 * Gives every request a short reference, in the X-Reference answer header and in every log line written while the request runs. The screens show it when something
 * fails, so a person can read it out and support can find the line. It is made here and never taken from the caller, who could otherwise write into the log.
 * It says nothing about the person or the company.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestReferenceFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Reference";
    static final String LOG_KEY = "ref";
    /** No 0/O, 1/I/L: it is read out over the telephone. */
    private static final String LETTERS = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
    private static final SecureRandom RANDOM = new SecureRandom();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        String reference = next();
        response.setHeader(HEADER, reference);
        MDC.put(LOG_KEY, reference);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(LOG_KEY);
        }
    }

    static String next() {
        StringBuilder b = new StringBuilder(9);
        for (int i = 0; i < 8; i++) {
            if (i == 4) b.append('-');
            b.append(LETTERS.charAt(RANDOM.nextInt(LETTERS.length())));
        }
        return b.toString();
    }
}
