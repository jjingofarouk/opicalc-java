package com.opicalc.sdk;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OpiCalcClientTest {
    private HttpServer server;
    private OpiCalcClient client;
    private final AtomicReference<String> path = new AtomicReference<>();
    private final AtomicReference<String> auth = new AtomicReference<>();
    private final AtomicReference<String> body = new AtomicReference<>();
    private final AtomicInteger status = new AtomicInteger(200);
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicReference<String> response = new AtomicReference<>("{\"data\":[]}");

    @BeforeEach void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            path.set(exchange.getRequestURI().toString());
            auth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.getResponseHeaders().add("X-Request-Id", "test-request");
            exchange.getResponseHeaders().add("Retry-After", "12");
            if (status.get() == 302) exchange.getResponseHeaders().add("Location", "/redirected");
            byte[] bytes = response.get().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status.get(), bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        client = new OpiCalcClient("test-key", URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/api/v1"),
            HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build());
    }

    @AfterEach void stop() { server.stop(0); }

    @Test void searchEncodesQueryAndUsesBearerHeader() {
        JsonNode result = client.searchDrugs("amoxicillin + clavulanate", 5);
        assertTrue(result.path("data").isArray());
        assertTrue(path.get().contains("q=amoxicillin+%2B+clavulanate"));
        assertTrue(path.get().contains("limit=5"));
        assertFalse(path.get().contains("test-key"));
        assertEquals("Bearer test-key", auth.get());
    }

    @Test void computeAndBatchSendStructuredJson() throws Exception {
        client.compute("egfr-ckd-epi-2021", Map.of("age_years", 58, "sex", "female"));
        JsonNode sent = new ObjectMapper().readTree(body.get());
        assertEquals("/api/v1/calculators/compute", path.get());
        assertEquals("egfr-ckd-epi-2021", sent.path("calculator").asText());
        assertEquals(58, sent.path("inputs").path("age_years").asInt());
        client.screen(List.of("warfarin", "aspirin"));
        assertEquals("/api/v1/drugs/interactions/batch", path.get());
        assertEquals(2, new ObjectMapper().readTree(body.get()).path("drugs").size());
    }

    @Test void lookupAndGuidelinesUseExpectedPaths() {
        client.drug("amoxicillin", List.of("dosing", "warnings"));
        assertTrue(path.get().startsWith("/api/v1/drugs/amoxicillin?fields="));
        client.interaction("warfarin", "aspirin");
        assertTrue(path.get().startsWith("/api/v1/drugs/interactions?"));
        client.guidelines("hypertension", "uganda");
        assertTrue(path.get().contains("country=uganda"));
        client.usage();
        assertEquals("/api/v1/usage", path.get());
    }

    @Test void rejectsInvalidInputsBeforeNetwork() {
        assertThrows(IllegalArgumentException.class, () -> new OpiCalcClient("bad\nkey"));
        assertThrows(IllegalArgumentException.class, () -> client.drug("../usage", null));
        assertThrows(IllegalArgumentException.class, () -> client.screen(List.of("aspirin")));
        assertThrows(IllegalArgumentException.class, () -> client.searchDrugs("x", 5));
        assertEquals(0, calls.get());
    }

    @Test void exposesRateLimitMetadataAndDoesNotFollowRedirects() {
        status.set(429);
        response.set("{\"error\":{\"code\":\"rate_limited\",\"message\":\"Too many requests\"}}");
        ApiException error = assertThrows(ApiException.class, client::usage);
        assertEquals(429, error.getStatus());
        assertEquals("rate_limited", error.getApiCode());
        assertEquals("test-request", error.getRequestId());
        assertEquals("12", error.getRetryAfter());
        status.set(302);
        assertEquals(302, assertThrows(ApiException.class, client::usage).getStatus());
        assertEquals(2, calls.get());
    }

    @Test void rejectsMalformedSuccessResponse() {
        response.set("not JSON");
        assertThrows(IllegalStateException.class, client::usage);
    }
}
