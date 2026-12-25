package io.github.dromero001.tenseconds.apps;

import static java.nio.charset.StandardCharsets.UTF_8;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.security.MessageDigest;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The clearing system's faults, the fraud check's silence and its questions are only for the banks, which know a secret shared by
 * configuration. Everything else the programs offer (the messages between them, their health) stays open: see the known limits in
 * the design.
 */
public final class DemoControls extends OncePerRequestFilter {

    public static final String HEADER = "X-Demo-Controls";

    private final byte[] secret;

    public DemoControls(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalArgumentException("controls.secret is needed: the banks send it to change the faults or ask the fraud check");
        }
        this.secret = secret.getBytes(UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !(path.startsWith("/api/") || path.equals("/checks"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!MessageDigest.isEqual(secret, String.valueOf(request.getHeader(HEADER)).getBytes(UTF_8))) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }
        chain.doFilter(request, response);
    }
}
