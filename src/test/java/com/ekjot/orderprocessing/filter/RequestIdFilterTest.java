package com.ekjot.orderprocessing.filter;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RequestIdFilterTest {

    private final RequestIdFilter filter = new RequestIdFilter();

    // Runs the filter once and returns [id in the response header, id seen in the MDC while the request was running]
    private String[] run(String headerValue) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (headerValue != null) {
            request.addHeader("X-Request-Id", headerValue);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> seenInRequest = new AtomicReference<>();
        FilterChain chain = (req, res) -> seenInRequest.set(MDC.get("requestId"));

        filter.doFilter(request, response, chain);

        return new String[]{response.getHeader("X-Request-Id"), seenInRequest.get()};
    }

    @Test
    void generatesIdWhenHeaderMissing() throws Exception {
        String[] ids = run(null);

        assertTrue(ids[0].matches("[0-9a-f]{16}"));
        assertEquals(ids[0], ids[1]);
    }

    @Test
    void echoesValidIdFromCaller() throws Exception {
        String[] ids = run("demo-123");

        assertEquals("demo-123", ids[0]);
        assertEquals("demo-123", ids[1]);
    }

    @Test
    void replacesInvalidIdFromCaller() throws Exception {
        String[] spaces = run("bad id!");
        String[] newline = run("abc\r\nSet-Cookie: x=1");
        String[] tooLong = run("a".repeat(65));

        for (String[] ids : new String[][]{spaces, newline, tooLong}) {
            assertTrue(ids[0].matches("[0-9a-f]{16}"));
            assertEquals(ids[0], ids[1]);
        }
    }

    @Test
    void generatedIdsDiffer() throws Exception {
        assertNotEquals(run(null)[0], run(null)[0]);
    }

    @Test
    void clearsMdcAfterRequest() throws Exception {
        run("demo-123");

        assertNull(MDC.get("requestId"));
    }

    @Test
    void clearsMdcEvenWhenTheRequestFails() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain failing = (req, res) -> {
            throw new IllegalStateException("boom");
        };

        try {
            filter.doFilter(request, response, failing);
        } catch (Exception expected) {
            // the filter lets the error pass; we only check the cleanup
        }

        assertNull(MDC.get("requestId"));
    }
}
