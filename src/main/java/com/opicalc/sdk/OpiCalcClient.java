package com.opicalc.sdk;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/** Server-side client. Keep API keys and clinical inputs out of application logs. */
public final class OpiCalcClient {
    private static final URI BASE = URI.create("https://www.opicalc.com/api/v1");
    private static final int MAX_RESPONSE = 8 * 1024 * 1024;
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http;
    private final URI base;
    private final String key;

    public OpiCalcClient(String apiKey) {
        this(apiKey, BASE, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER).build());
    }

    // Package-private transport configuration for isolated HTTP tests.
    OpiCalcClient(String apiKey, URI base, HttpClient http) {
        if (apiKey == null || apiKey.trim().isEmpty() || apiKey.contains("\r") || apiKey.contains("\n"))
            throw new IllegalArgumentException("A valid API key is required.");
        this.key = apiKey.trim();
        this.base = Objects.requireNonNull(base);
        this.http = Objects.requireNonNull(http);
    }

    public JsonNode searchDrugs(String query, int limit) {
        if (query == null || query.trim().length() < 2 || limit < 1 || limit > 50)
            throw new IllegalArgumentException("Provide a query and limit from 1 to 50.");
        return get("/drugs/search", Map.of("q", query, "limit", String.valueOf(limit)));
    }

    public JsonNode drug(String slug, List<String> fields) {
        slug(slug);
        return get("/drugs/" + slug, fields == null || fields.isEmpty()
            ? Map.of() : Map.of("fields", String.join(",", fields)));
    }

    public JsonNode interaction(String first, String second) {
        requireText(first); requireText(second);
        return get("/drugs/interactions", Map.of("drug1", first, "drug2", second));
    }

    public JsonNode screen(List<String> drugs) {
        if (drugs == null || drugs.size() < 2 || drugs.size() > 20)
            throw new IllegalArgumentException("Provide 2 to 20 drugs.");
        drugs.forEach(OpiCalcClient::requireText);
        return post("/drugs/interactions/batch", Map.of("drugs", drugs));
    }

    public JsonNode compute(String calculator, Map<String, ?> inputs) {
        slug(calculator);
        return post("/calculators/compute", Map.of("calculator", calculator, "inputs", Objects.requireNonNull(inputs)));
    }

    public JsonNode guidelines(String query, String country) {
        if (query == null) query = "";
        return get("/guidelines", country == null || country.isEmpty()
            ? Map.of("q", query) : Map.of("q", query, "country", country));
    }

    public JsonNode usage() { return get("/usage", Map.of()); }

    private static void requireText(String value) {
        if (value == null || value.trim().isEmpty()) throw new IllegalArgumentException("Text is required.");
    }

    private static void slug(String value) {
        if (value == null || value.length() > 120 || !value.matches("[a-z0-9][a-z0-9-]*"))
            throw new IllegalArgumentException("Invalid resource identifier.");
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private JsonNode get(String path, Map<String, String> query) {
        String suffix = query.entrySet().stream()
            .map(e -> encode(e.getKey()) + "=" + encode(e.getValue())).collect(Collectors.joining("&"));
        return request(path + (suffix.isEmpty() ? "" : "?" + suffix), null);
    }

    private JsonNode post(String path, Object body) { return request(path, body); }

    private JsonNode request(String path, Object body) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base.toString() + path))
                .timeout(Duration.ofSeconds(15)).header("Accept", "application/json")
                .header("Authorization", "Bearer " + key);
            if (body != null) builder.header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
            else builder.GET();
            HttpResponse<InputStream> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream());
            byte[] bytes;
            try (InputStream stream = response.body()) { bytes = stream.readNBytes(MAX_RESPONSE + 1); }
            if (bytes.length > MAX_RESPONSE) throw new IllegalStateException("OpiCalc response exceeded size limit.");
            JsonNode data = null;
            try { data = json.readTree(bytes); } catch (IOException ignored) { }
            int status = response.statusCode();
            if (status < 200 || status >= 300) {
                JsonNode error = data == null ? null : data.path("error");
                String message = error != null && error.isObject() ? error.path("message").asText("OpiCalc request failed.") : "OpiCalc request failed.";
                String code = error != null && error.isObject() ? error.path("code").asText(null) : null;
                throw new ApiException(status, message, code,
                    response.headers().firstValue("x-request-id").orElse(null),
                    response.headers().firstValue("retry-after").orElse(null));
            }
            if (data == null || !data.isObject()) throw new IllegalStateException("Invalid OpiCalc JSON response.");
            return data;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("OpiCalc request interrupted.", e);
        } catch (IOException e) {
            throw new IllegalStateException("OpiCalc transport failed.", e);
        }
    }
}
