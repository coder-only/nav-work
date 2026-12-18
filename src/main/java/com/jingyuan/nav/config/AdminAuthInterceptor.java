package com.jingyuan.nav.config;

import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;

/**
 * 权限规则：
 *  - 所有接口都要求登录（除 /api/login、/api/register、/api/forgot、/api/session、/api/ping、/api/logout）
 *  - 登录后所有用户都可以编辑（通过顶部切换 预览/编辑模式）
 */
public class AdminAuthInterceptor implements HandlerInterceptor {

    public static final String SESSION_KEY = "NAV_ADMIN";

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse resp, Object handler) throws Exception {
        String uri = req.getRequestURI();
        String method = req.getMethod();

        if (isPublic(method, uri)) {
            return true;
        }

        Object who = req.getSession(false) == null ? null : req.getSession(false).getAttribute(SESSION_KEY);
        if (who != null) {
            return true;
        }

        resp.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        resp.setCharacterEncoding(StandardCharsets.UTF_8.name());
        resp.setContentType("application/json;charset=UTF-8");
        resp.getWriter().write("{\"success\":false,\"message\":\"请先登录维护账号\"}");
        return false;
    }

    private boolean isPublic(String method, String uri) {
        if ("OPTIONS".equals(method)) {
            return true;
        }
        if (uri.equals("/api/login") || uri.equals("/api/register") || uri.equals("/api/forgot")
                || uri.equals("/api/session") || uri.equals("/api/ping") || uri.equals("/api/logout")) {
            return true;
        }
        return false;
    }
}
