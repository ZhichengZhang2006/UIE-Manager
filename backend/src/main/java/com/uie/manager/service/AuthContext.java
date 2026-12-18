package com.uie.manager.service;

import com.uie.manager.entity.User;
import com.uie.manager.web.ApiException;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 当前请求的登录用户上下文（由 AuthFilter 写入 request attribute）。
 */
public final class AuthContext {

    public static final String ATTR_USER = "currentUser";

    private AuthContext() {}

    /** 当前登录用户；未登录返回 null（仅在放行的接口里可能出现） */
    public static User get() {
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes sra) {
            Object u = sra.getRequest().getAttribute(ATTR_USER);
            if (u instanceof User user) return user;
        }
        return null;
    }

    /** 当前登录用户；未登录抛 401 */
    public static User require() {
        User u = get();
        if (u == null) throw new ApiException(401, "unauthorized", "请先登录");
        return u;
    }

    public static Long ownerId() {
        return require().getId();
    }
}
