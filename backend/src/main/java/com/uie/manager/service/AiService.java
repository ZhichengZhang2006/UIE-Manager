package com.uie.manager.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;

/**
 * DeepSeek / OpenAI 兼容接口代理。
 * 负责构造官方规范的请求体（thinking / reasoning_effort），并把流式响应透传给前端。
 */
@Service
public class AiService {

    private final SettingsService settings;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(30))
            .build();

    public AiService(SettingsService settings) {
        this.settings = settings;
    }

    /** 供前端读取的配置视图（不含密钥明文）。 */
    public Map<String, Object> configView() {
        Map<String, Object> s = settings.load();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("baseURL", s.get("baseURL"));
        out.put("model", s.get("model"));
        out.put("thinking", Boolean.TRUE.equals(s.get("thinking")));
        out.put("reasoningEffort", s.get("reasoningEffort"));
        out.put("temperature", s.get("temperature"));
        out.put("maxTokens", s.get("maxTokens"));
        String key = String.valueOf(s.getOrDefault("apiKey", ""));
        out.put("hasKey", !key.isEmpty());
        out.put("keyHint", SettingsService.maskKey(key));
        return out;
    }

    public Map<String, Object> saveConfig(Map<String, Object> patch) {
        Map<String, Object> s = settings.save(patch);
        String key = String.valueOf(s.getOrDefault("apiKey", ""));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("hasKey", !key.isEmpty());
        out.put("keyHint", SettingsService.maskKey(key));
        out.put("model", s.get("model"));
        out.put("baseURL", s.get("baseURL"));
        out.put("thinking", Boolean.TRUE.equals(s.get("thinking")));
        out.put("reasoningEffort", s.get("reasoningEffort"));
        return out;
    }

    /**
     * 按 DeepSeek 官方规范构造请求体。
     * thinking 模式与 temperature 互斥：开启思考时不传温度类参数。
     */
    public Map<String, Object> buildPayload(Map<String, Object> body, Map<String, Object> s) {
        boolean thinking = body.get("thinking") == null
                ? Boolean.TRUE.equals(s.get("thinking"))
                : Boolean.parseBoolean(String.valueOf(body.get("thinking")));
        String effort = orStr(body.get("reasoning_effort"),
                orStr(body.get("reasoningEffort"),
                        orStr(s.get("reasoningEffort"), "high")));

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", SettingsService.normalize(
                orStr(body.get("model"), orStr(s.get("model"), "deepseek-flash"))));
        payload.put("messages", body.getOrDefault("messages", List.of()));
        payload.put("stream", Boolean.parseBoolean(String.valueOf(body.getOrDefault("stream", false))));
        payload.put("max_tokens", toInt(body.get("max_tokens"),
                toInt(body.get("maxTokens"), toInt(s.get("maxTokens"), 8192))));

        payload.put("thinking", Map.of("type", thinking ? "enabled" : "disabled"));
        if (thinking) {
            payload.put("reasoning_effort", effort);
        } else {
            Object t = body.get("temperature") != null ? body.get("temperature") : s.get("temperature");
            if (t != null && !String.valueOf(t).isEmpty()) {
                payload.put("temperature", Double.parseDouble(String.valueOf(t)));
            }
        }
        if (body.get("response_format") != null) payload.put("response_format", body.get("response_format"));
        if (body.get("top_p") != null) payload.put("top_p", Double.parseDouble(String.valueOf(body.get("top_p"))));
        if (body.get("stop") != null) payload.put("stop", body.get("stop"));
        return payload;
    }

    public String endpoint(String baseURL) {
        return SettingsService.buildEndpoint(baseURL);
    }

    /** 取明文密钥，仅供服务端代理使用。 */
    public String rawApiKey() {
        Object k = settings.load().get("apiKey");
        return k == null ? "" : String.valueOf(k);
    }

    public HttpRequest buildRequest(String endpoint, String apiKey, Object jsonBody, boolean stream) {
        return HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(Duration.ofMinutes(10))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .header("Accept", stream ? "text/event-stream" : "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(toJson(jsonBody)))
                .build();
    }

    public HttpClient client() {
        return http;
    }

    /** 连通性测试：最小请求 + 关闭思考，最快返回。 */
    public Map<String, Object> test(Map<String, Object> body) {
        Map<String, Object> s = settings.load();
        String key = orStr(body.get("apiKey"), orStr(s.get("apiKey"), ""));
        if (key.isEmpty()) {
            return Map.of("ok", false, "message", "未配置 API Key");
        }
        long t0 = System.currentTimeMillis();
        String endpoint = endpoint(orStr(body.get("baseURL"), orStr(s.get("baseURL"),
                "https://api.deepseek.com")));
        String model = SettingsService.normalize(orStr(body.get("model"),
                orStr(s.get("model"), "deepseek-flash")));

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", model);
        payload.put("messages", List.of(Map.of("role", "user", "content", "ping")));
        payload.put("max_tokens", 1);
        payload.put("stream", false);
        payload.put("thinking", Map.of("type", "disabled"));

        try {
            HttpRequest req = buildRequest(endpoint, key, payload, false);
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() / 100 != 2) {
                String msg = extractError(resp.body());
                return Map.of("ok", false, "message", msg, "status", resp.statusCode());
            }
            String actual = model;
            try {
                Map<?, ?> j = mapper.readValue(resp.body(), Map.class);
                if (j.get("model") != null) actual = String.valueOf(j.get("model"));
            } catch (Exception ignored) { /* 保底用请求模型名 */ }
            return Map.of("ok", true, "model", actual, "latency", System.currentTimeMillis() - t0);
        } catch (Exception e) {
            return Map.of("ok", false, "message", String.valueOf(e.getMessage()));
        }
    }

    /** 拉官方模型列表。 */
    public Map<String, Object> models() {
        Map<String, Object> s = settings.load();
        String key = String.valueOf(s.getOrDefault("apiKey", ""));
        if (key.isEmpty()) {
            return Map.of("ok", false, "message", "未配置 API Key", "models", List.of());
        }
        String base = orStr(s.get("baseURL"), "https://api.deepseek.com");
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        base = base.replaceAll("/v1$", "");
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(base + "/models"))
                    .timeout(Duration.ofSeconds(30))
                    .header("Authorization", "Bearer " + key)
                    .header("Accept", "application/json")
                    .GET().build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() / 100 != 2) {
                return Map.of("ok", false, "message", extractError(resp.body()),
                        "status", resp.statusCode(), "models", List.of());
            }
            Map<?, ?> j = mapper.readValue(resp.body(), Map.class);
            List<?> data = (j.get("data") instanceof List<?> l) ? l : List.of();
            List<Map<String, Object>> out = new ArrayList<>();
            for (Object o : data) {
                if (!(o instanceof Map<?, ?> m)) continue;
                Map<String, Object> one = new LinkedHashMap<>();
                one.put("id", m.get("id"));
                one.put("name", m.get("name") == null ? m.get("id") : m.get("name"));
                one.put("contextWindow", m.get("context_window"));
                one.put("maxOutputTokens", m.get("max_output_tokens"));
                out.add(one);
            }
            return Map.of("ok", true, "models", out);
        } catch (Exception e) {
            return Map.of("ok", false, "message", String.valueOf(e.getMessage()), "models", List.of());
        }
    }

    /* ---------------- 工具 ---------------- */

    public Object toPayload(Map<String, Object> body) {
        Map<String, Object> s = settings.load();
        return buildPayload(body, s);
    }

    public String toJson(Object o) {
        try { return mapper.writeValueAsString(o); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }

    public String extractError(String body) {
        if (body == null) return "";
        try {
            Map<?, ?> j = mapper.readValue(body, Map.class);
            Object err = j.get("error");
            if (err instanceof Map<?, ?> em && em.get("message") != null) {
                return String.valueOf(em.get("message"));
            }
            if (j.get("message") != null) return String.valueOf(j.get("message"));
        } catch (Exception ignored) { /* 原文返回 */ }
        return body;
    }

    private static String orStr(Object a, String def) {
        if (a == null) return def;
        String s = String.valueOf(a);
        return s.isEmpty() ? def : s;
    }

    private static int toInt(Object a, int def) {
        if (a == null) return def;
        try { return (int) Double.parseDouble(String.valueOf(a)); }
        catch (NumberFormatException e) { return def; }
    }
}
