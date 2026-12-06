package genius.project.orchestrate.common.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class TraceIdFilterTest {

    private final TraceIdFilter filter = new TraceIdFilter();

    @Test
    @DisplayName("коректний ідентифікатор клієнта повертається без змін")
    void validIncomingId_IsKept() throws Exception {
        assertThat(traceIdFor("abc-123-DEF")).isEqualTo("abc-123-DEF");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "has space", "line\nbreak", "semi;colon", "ідентифікатор"})
    @DisplayName("ідентифікатор із недозволеними символами замінюється згенерованим")
    void invalidIncomingId_IsReplaced(String incoming) throws Exception {
        String traceId = traceIdFor(incoming);

        assertThat(traceId).isNotEqualTo(incoming).matches("[0-9a-f-]{36}");
    }

    @Test
    @DisplayName("ідентифікатор довший за 64 символи замінюється")
    void tooLongIncomingId_IsReplaced() throws Exception {
        String incoming = "a".repeat(65);

        assertThat(traceIdFor(incoming)).isNotEqualTo(incoming).hasSize(36);
        assertThat(traceIdFor("a".repeat(64))).hasSize(64);
    }

    private String traceIdFor(String incoming) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/households");
        request.addHeader(TraceIdFilter.TRACE_ID_HEADER, incoming);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response.getHeader(TraceIdFilter.TRACE_ID_HEADER);
    }
}
