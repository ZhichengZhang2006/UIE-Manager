package com.uie.manager.web;

import com.uie.manager.entity.User;
import com.uie.manager.repository.UserRepository;
import com.uie.manager.service.AuthContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 登录态校验过滤器。
 * <p>除 /api/auth/** 与 /api/health 外，所有 /api/** 请求都必须在 HttpSession 中携带已登录且启用的用户；
 * 通过后（以及放行接口中如已登录时）把当前 User 写入 request attribute，供控制器用 {@link AuthContext} 读取。</p>
 */
@Component
@Order(1)
public class AuthFilter extends OncePerRequestFilter {

    private final UserRepository userRepo;

    public AuthFilter(UserRepository userRepo) {
        this.userRepo = userRepo;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String path = request.getRequestURI();
        boolean api = path.startsWith("/api/");
        boolean open = path.equals("/api/health") || path.startsWith("/api/auth/");

        if (!api || "OPTIONS".equalsIgnoreCase(request.getMethod())) {
            chain.doFilter(request, response);
            return;
        }

        HttpSession session = request.getSession(false);
        Object uid = session == null ? null : session.getAttribute("uid");
        User user = uid == null ? null : userRepo.findById(((Number) uid).longValue()).orElse(null);
        if (user != null && !user.isEnabled()) user = null;

        if (open) {
            // 放行接口：如果能从会话里认出用户，也写入属性（/api/auth/me 会用到）
            if (user != null) request.setAttribute(AuthContext.ATTR_USER, user);
            chain.doFilter(request, response);
            return;
        }

        if (user == null) {
            if (uid != null && session != null) session.invalidate();
            write401(response, "请先登录");
            return;
        }
        request.setAttribute(AuthContext.ATTR_USER, user);
        chain.doFilter(request, response);
    }

    private void write401(HttpServletResponse resp, String message) throws IOException {
        resp.setStatus(401);
        resp.setContentType("application/json;charset=UTF-8");
        resp.getWriter().write("{\"error\":\"unauthorized\",\"message\":\"" + message + "\"}");
    }
}
