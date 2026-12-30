package com.ekjot.orderprocessing.filter;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RequestIdFilterTest {

    private static final String ID_FORMAT = "[0-9a-f]{16}";

    private final RequestIdFilter filter = new RequestIdFilter();

    // Runs the filter once and returns [id in the response header, id seen in the MDC while the request was running]
    private String[] run(String headerValue) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (headerValue != null) {
            request.addHeader("X-Request-Id", headerValue);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> seenInRequest = new AtomicReference<>();
        FilterChain chain = (req, res) -> seenInRequest.set(MDC.get(RequestIdFilter.MDC_KEY));

        filter.doFilter(request, response, chain);

        return new String[]{response.getHeader("X-Request-Id"), seenInRequest.get()};
    }

    @Test
    void generatesIdWhenHeaderMissing() throws Exception {
        String[] ids = run(null);

        assertTrue(ids[0].matches(ID_FORMAT));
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
            assertTrue(ids[0].matches(ID_FORMAT));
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

        assertNull(MDC.get(RequestIdFilter.MDC_KEY));
    }

    @Test
    void clearsMdcAndPassesOnTheErrorWhenTheRequestFails() {
        FilterChain failing = (req, res) -> {
            throw new IllegalStateException("boom");
        };

        assertThrows(IllegalStateException.class,
                () -> filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), failing));

        assertNull(MDC.get(RequestIdFilter.MDC_KEY));
    }

    @Test
    void logsUnhandledErrorWithTheRequestId() {
        Logger filterLogger = (Logger) LoggerFactory.getLogger(RequestIdFilter.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        filterLogger.addAppender(appender);

        try {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/orders/5");
            request.addHeader("X-Request-Id", "demo-123");
            FilterChain failing = (req, res) -> {
                throw new ServletException("Request processing failed");
            };

            assertThrows(ServletException.class,
                    () -> filter.doFilter(request, new MockHttpServletResponse(), failing));

            List<ILoggingEvent> events = appender.list;
            assertEquals(1, events.size());
            assertEquals(Level.ERROR, events.get(0).getLevel());
            assertEquals("demo-123", events.get(0).getMDCPropertyMap().get(RequestIdFilter.MDC_KEY));
        } finally {
            filterLogger.detachAppender(appender);
        }
    }
}
