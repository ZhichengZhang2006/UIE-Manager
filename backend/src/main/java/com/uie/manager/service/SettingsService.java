package com.uie.manager.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * AI 接入配置：持久化到 data/ai-config.json，密钥不回传前端明文。
 */
@Service
public class SettingsService {

    private static final Map<String, String> MODEL_ALIASES = Map.of(
            "deepseek-chat", "deepseek-flash",
            "deepseek-reasoner", "deepseek-flash",
            "deepseek-v4-flash", "deepseek-flash",
            "deepseek-v4-flash-vision-exp", "deepseek-flash"
    );

    private final ObjectMapper mapper = new ObjectMapper();
    private final Path configFile;

    public SettingsService(@Value("${uie.data-dir:./data}") String dataDir) {
        this.configFile = Paths.get(dataDir).resolve("ai-config.json");
    }

    /** 默认配置。 */
    public static Map<String, Object> defaults() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("baseURL", "https://api.deepseek.com");
        m.put("model", "deepseek-flash");
        m.put("apiKey", "");
        m.put("thinking", true);
        m.put("reasoningEffort", "high");
        m.put("temperature", 0.3);
        m.put("maxTokens", 8192);
        return m;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> load() {
        Map<String, Object> s = defaults();
        if (Files.exists(configFile)) {
            try {
                String raw = Files.readString(configFile, StandardCharsets.UTF_8);
                Map<String, Object> saved = mapper.readValue(raw, Map.class);
                s.putAll(saved);
            } catch (IOException ignored) {
                // 坏配置按默认走
            }
        }
        Object model = s.get("model");
        s.put("model", normalize(model == null ? "" : String.valueOf(model)));

        String key = String.valueOf(s.getOrDefault("apiKey", ""));
        if (key.isEmpty()) {
            String env = System.getenv("DEEPSEEK_API_KEY");
            if (env == null || env.isEmpty()) env = System.getenv("OPENAI_API_KEY");
            if (env != null && !env.isEmpty()) s.put("apiKey", env);
        }
        if (s.get("thinking") == null) s.put("thinking", true);
        if (s.get("reasoningEffort") == null) s.put("reasoningEffort", "high");
        return s;
    }

    public Map<String, Object> save(Map<String, Object> patch) {
        Map<String, Object> cur = load();
        if (patch != null) {
            patch.forEach((k, v) -> {
                if (v != null) cur.put(k, v);
            });
        }
        if (cur.get("model") != null) cur.put("model", normalize(String.valueOf(cur.get("model"))));

        Map<String, Object> toSave = new LinkedHashMap<>();
        for (String k : new String[]{"baseURL", "model", "apiKey", "thinking",
                "reasoningEffort", "temperature", "maxTokens"}) {
            toSave.put(k, cur.get(k));
        }
        try {
            Files.createDirectories(configFile.getParent());
            Files.writeString(configFile, mapper.writerWithDefaultPrettyPrinter().writeValueAsString(toSave),
                    StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("保存 AI 配置失败: " + e.getMessage(), e);
        }
        return cur;
    }

    public static String normalize(String model) {
        if (model == null || model.isEmpty()) return "deepseek-flash";
        return MODEL_ALIASES.getOrDefault(model, model);
    }

    /** 密钥脱敏展示。 */
    public static String maskKey(String k) {
        if (k == null || k.isEmpty()) return "";
        if (k.length() <= 10) return "********";
        return k.substring(0, 6) + "••••••••" + k.substring(k.length() - 4);
    }

    /** 拼接 chat/completions 端点。 */
    public static String buildEndpoint(String baseURL) {
        String base = (baseURL == null || baseURL.isEmpty()) ? "https://api.deepseek.com" : baseURL;
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        if (base.endsWith("/chat/completions")) return base;
        return base + "/chat/completions";
    }
}
