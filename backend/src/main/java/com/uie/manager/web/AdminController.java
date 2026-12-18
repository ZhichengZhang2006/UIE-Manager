package com.uie.manager.web;

import com.uie.manager.entity.User;
import com.uie.manager.service.AuthContext;
import com.uie.manager.service.AuthService;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 超级管理员管理账号、身份和师生归属。 */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final AuthService auth;

    public AdminController(AuthService auth) {
        this.auth = auth;
    }

    private User requireAdmin() {
        User me = AuthContext.require();
        if (!me.isAdmin()) throw new ApiException(403, "forbidden", "仅超级管理员可访问");
        return me;
    }

    @GetMapping("/users")
    public List<Map<String, Object>> users() {
        requireAdmin();
        return auth.listAllUsers();
    }

    @PostMapping("/users")
    public Map<String, Object> createUser(@RequestBody Map<String, Object> body) {
        requireAdmin();
        return auth.view(auth.adminCreate(body));
    }

    @PostMapping("/users/{id}/role")
    public Map<String, Object> setRole(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        return auth.setRole(requireAdmin(), id, body);
    }

    @PostMapping("/users/{id}/enabled")
    public Map<String, Object> setEnabled(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        User me = requireAdmin();
        if (!(body.get("enabled") instanceof Boolean enabled)) {
            throw ApiException.badRequest("请指定是否启用账号");
        }
        return auth.setEnabled(me, id, enabled);
    }

    @PostMapping("/users/{id}/password")
    public Map<String, Object> resetPassword(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        requireAdmin();
        auth.resetPassword(id, body.get("password") == null ? "" : String.valueOf(body.get("password")));
        return Map.of("ok", true);
    }

    @DeleteMapping("/users/{id}")
    public Map<String, Object> deleteUser(@PathVariable Long id) {
        User me = requireAdmin();
        auth.deleteUser(me, id);
        return Map.of("ok", true);
    }

    /** 供管理员在用户列表中查看所有导师下的学生（带统计） */
    @GetMapping("/students")
    public List<Map<String, Object>> students() {
        requireAdmin();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> u : auth.listAllUsers()) {
            if (User.ROLE_STUDENT.equals(u.get("role"))) out.add(u);
        }
        return out;
    }
}
