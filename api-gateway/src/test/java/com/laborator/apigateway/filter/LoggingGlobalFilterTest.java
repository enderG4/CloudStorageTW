package com.laborator.apigateway.filter;

import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class LoggingGlobalFilterTest {

    private final LoggingGlobalFilter filter = new LoggingGlobalFilter();

    @Test
    void addsRequestIdAndPropagatesChain() {
        AtomicBoolean called = new AtomicBoolean(false);
        GatewayFilterChain chain = exchange -> {
            called.set(true);
            exchange.getResponse().setStatusCode(HttpStatus.OK);
            return Mono.empty();
        };
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/folders").build());

        filter.filter(exchange, chain).block();

        assertThat(called).isTrue();
        assertThat(exchange.getResponse().getHeaders().getFirst("X-Request-Id")).isNotBlank();
    }

    @Test
    void keepsIncomingRequestId() {
        GatewayFilterChain chain = exchange -> Mono.empty();
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/folders")
                        .header("X-Request-Id", "request-123")
                        .build());

        filter.filter(exchange, chain).block();

        assertThat(exchange.getResponse().getHeaders().getFirst("X-Request-Id"))
                .isEqualTo("request-123");
    }

    @Test
    void hasHighestPriorityOrder() {
        assertThat(filter.getOrder()).isEqualTo(-1);
    }
}
