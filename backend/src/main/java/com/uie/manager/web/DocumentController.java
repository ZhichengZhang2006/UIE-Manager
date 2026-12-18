package com.uie.manager.web;

import com.uie.manager.entity.User;
import com.uie.manager.service.AuthContext;
import com.uie.manager.service.AuthService;
import com.uie.manager.service.DocumentService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 目录树 / 文档读写 / 搜索。
 * 读接口支持 asUserId 只读查看（仅导师查看名下学生或管理员查看任意用户时被允许）；
 * 写接口永远只作用于当前登录用户自己的数据。
 */
@RestController
@RequestMapping("/api")
public class DocumentController {

    private final DocumentService docs;
    private final AuthService auth;

    public DocumentController(DocumentService docs, AuthService auth) {
        this.docs = docs;
        this.auth = auth;
    }

    /** 解析本次请求要访问的数据所有者：默认是自己；asUserId 可能是学生/任意用户（只读） */
    private Long ownerFor(Long asUserId) {
        User me = AuthContext.require();
        if (asUserId == null || asUserId.equals(me.getId())) return me.getId();
        auth.assertCanView(me, asUserId);
        return asUserId;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of("ok", true, "engine", "java", "port", 4318);
    }

    @GetMapping("/tree")
    public Map<String, Object> tree(@RequestParam(name = "asUserId", required = false) Long asUserId) {
        return docs.buildTree(ownerFor(asUserId));
    }

    @GetMapping("/search")
    public Map<String, Object> search(@RequestParam(name = "q", defaultValue = "") String q,
                                      @RequestParam(name = "asUserId", required = false) Long asUserId) {
        if (q.trim().isEmpty()) return Map.of("hits", List.of());
        return Map.of("hits", docs.search(ownerFor(asUserId), q));
    }

    @GetMapping("/doc")
    public Map<String, Object> getDoc(@RequestParam(name = "path", defaultValue = "") String path,
                                      @RequestParam(name = "asUserId", required = false) Long asUserId) {
        return docs.readDoc(ownerFor(asUserId), path);
    }

    @PostMapping(value = "/doc", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> saveDoc(@RequestBody Map<String, Object> body) {
        String path = String.valueOf(body.getOrDefault("path", ""));
        String content = body.get("content") == null ? "" : String.valueOf(body.get("content"));
        return docs.writeDoc(AuthContext.ownerId(), path, content);
    }

    @PutMapping(value = "/doc", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> putDoc(@RequestBody Map<String, Object> body) {
        return saveDoc(body);
    }

    @DeleteMapping("/doc")
    public Map<String, Object> deleteDoc(@RequestParam(name = "path", defaultValue = "") String path) {
        docs.deleteDoc(AuthContext.ownerId(), path);
        return Map.of("ok", true);
    }
}
