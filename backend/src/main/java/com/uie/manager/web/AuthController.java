package com.uie.manager.web;

import com.uie.manager.entity.User;
import com.uie.manager.service.AuthContext;
import com.uie.manager.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 注册 / 登录 / 退出 / 当前用户 / 导师列表。 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/register")
    public Map<String, Object> register(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        User u = auth.register(body);
        loginSession(request, u);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("user", auth.view(u));
        return out;
    }

    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        User u = auth.login(str(body.get("username")), str(body.get("password")));
        loginSession(request, u);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("user", auth.view(u));
        return out;
    }

    @PostMapping("/logout")
    public Map<String, Object> logout(HttpServletRequest request) {
        HttpSession s = request.getSession(false);
        if (s != null) s.invalidate();
        return Map.of("ok", true);
    }

    /** 当前登录用户；未登录时返回 user = null（此接口在过滤器中放行）。 */
    @GetMapping("/me")
    public Map<String, Object> me() {
        User u = AuthContext.get();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("user", u == null ? null : auth.view(u));
        return out;
    }

    @GetMapping("/mentors")
    public Map<String, Object> mentors() {
        List<Map<String, Object>> list = auth.listMentors();
        return Map.of("mentors", list);
    }

    private void loginSession(HttpServletRequest request, User u) {
        HttpSession session = request.getSession(true);
        session.setAttribute("uid", u.getId());
        session.setMaxInactiveInterval(12 * 3600);
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }
}
