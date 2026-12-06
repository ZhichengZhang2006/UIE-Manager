package com.uie.manager.web;

import com.uie.manager.service.DocumentService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 目录树 / 文档读写 / 搜索。对应原 Node 版的核心 API。 */
@RestController
@RequestMapping("/api")
public class DocumentController {

    private final DocumentService docs;

    public DocumentController(DocumentService docs) {
        this.docs = docs;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of("ok", true, "engine", "java", "port", 4318);
    }

    @GetMapping("/tree")
    public Map<String, Object> tree() {
        return docs.buildTree();
    }

    @GetMapping("/search")
    public Map<String, Object> search(@RequestParam(name = "q", defaultValue = "") String q) {
        if (q.trim().isEmpty()) return Map.of("hits", List.of());
        return Map.of("hits", docs.search(q));
    }

    @GetMapping("/doc")
    public Map<String, Object> getDoc(@RequestParam(name = "path", defaultValue = "") String path) {
        return docs.readDoc(path);
    }

    @PostMapping(value = "/doc", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> saveDoc(@RequestBody Map<String, Object> body) {
        String path = String.valueOf(body.getOrDefault("path", ""));
        String content = body.get("content") == null ? "" : String.valueOf(body.get("content"));
        return docs.writeDoc(path, content);
    }

    @PutMapping(value = "/doc", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> putDoc(@RequestBody Map<String, Object> body) {
        return saveDoc(body);
    }

    @DeleteMapping("/doc")
    public Map<String, Object> deleteDoc(@RequestParam(name = "path", defaultValue = "") String path) {
        docs.deleteDoc(path);
        return Map.of("ok", true);
    }
}
