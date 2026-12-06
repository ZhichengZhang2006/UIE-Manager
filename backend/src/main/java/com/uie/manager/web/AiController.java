package com.uie.manager.web;

import com.uie.manager.service.AiService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.InputStream;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.Map;

/** DeepSeek / OpenAI 兼容代理。 */
@RestController
@RequestMapping("/api/ai")
public class AiController {

    private final AiService ai;

    public AiController(AiService ai) {
        this.ai = ai;
    }

    @GetMapping("/config")
    public Map<String, Object> getConfig() {
        return ai.configView();
    }

    @PostMapping("/config")
    public Map<String, Object> saveConfig(@RequestBody Map<String, Object> body) {
        return ai.saveConfig(body);
    }

    @GetMapping("/models")
    public Map<String, Object> models() {
        return ai.models();
    }

    @PostMapping("/test")
    public Map<String, Object> test(@RequestBody Map<String, Object> body) {
        return ai.test(body);
    }

    /**
     * 对话代理：stream=true 时把上游 SSE 原样透传。
     */
    @PostMapping(value = "/chat", produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.TEXT_EVENT_STREAM_VALUE})
    public ResponseEntity<?> chat(@RequestBody Map<String, Object> body) {
        Map<String, Object> payload = (Map<String, Object>) ai.toPayload(body);
        boolean stream = Boolean.TRUE.equals(payload.get("stream"));

        Map<String, Object> cfg = ai.configView();
        String key = String.valueOf(loadKey());
        if (key.isEmpty()) {
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("error", "no_api_key");
            err.put("message", "尚未配置 API Key");
            return ResponseEntity.badRequest().body(err);
        }

        String endpoint = ai.endpoint(String.valueOf(
                body.get("baseURL") != null ? body.get("baseURL") : cfg.get("baseURL")));
        HttpRequest req = ai.buildRequest(endpoint, key, payload, stream);

        try {
            if (!stream) {
                HttpResponse<String> resp = ai.client().send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() / 100 != 2) {
                    Map<String, Object> err = new LinkedHashMap<>();
                    err.put("error", "upstream_error");
                    err.put("status", resp.statusCode());
                    err.put("message", ai.extractError(resp.body()));
                    return ResponseEntity.status(resp.statusCode()).body(err);
                }
                return ResponseEntity.ok()
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(resp.body());
            }

            HttpResponse<InputStream> resp = ai.client().send(req, HttpResponse.BodyHandlers.ofInputStream());
            if (resp.statusCode() / 100 != 2) {
                String text = new String(resp.body().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                Map<String, Object> err = new LinkedHashMap<>();
                err.put("error", "upstream_error");
                err.put("status", resp.statusCode());
                err.put("message", ai.extractError(text));
                return ResponseEntity.status(resp.statusCode()).body(err);
            }

            StreamingResponseBody streamBody = out -> {
                try (InputStream in = resp.body()) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) >= 0) {
                        out.write(buf, 0, n);
                        out.flush();
                    }
                }
            };
            return ResponseEntity.ok()
                    .contentType(MediaType.TEXT_EVENT_STREAM)
                    .header("Cache-Control", "no-cache, no-transform")
                    .header("X-Accel-Buffering", "no")
                    .body(streamBody);

        } catch (Exception e) {
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("error", "upstream_unreachable");
            err.put("message", String.valueOf(e.getMessage()));
            return ResponseEntity.status(502).body(err);
        }
    }

    /** 取明文密钥（仅供代理使用，不返回前端）。 */
    private String loadKey() {
        Map<String, Object> cfg = ai.configView();
        if (Boolean.TRUE.equals(cfg.get("hasKey"))) {
            return ai.rawApiKey();
        }
        return "";
    }
}
