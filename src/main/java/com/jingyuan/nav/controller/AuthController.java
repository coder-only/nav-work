package com.jingyuan.nav.controller;

import com.jingyuan.nav.config.AdminAuthInterceptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;
import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * 登录 / 注册 / 忘记密码（内网简单模式，不接验证码）。
 * 账号表 NAV_USER：用户名 + 姓名 + 密码（内网简单模式，明文保存）。
 */
@RestController
@RequestMapping("/api")
public class AuthController {

    private static final Pattern USERNAME_RE = Pattern.compile("^[A-Za-z0-9_\\u4e00-\\u9fa5]{2,30}$");

    private final JdbcTemplate jdbc;

    /** 同一 IP 连续失败 5 次锁 60 秒，防止被暴力猜解 */
    private final ConcurrentHashMap<String, long[]> attempt = new ConcurrentHashMap<>();

    public AuthController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ---------------- 登录 ----------------

    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody Map<String, String> body, HttpServletRequest req) {
        String username = trim(body.get("username"));
        String password = body.getOrDefault("password", "");
        String ip = clientIp(req);

        long now = System.currentTimeMillis();
        long[] st = attempt.getOrDefault(ip, new long[]{0, 0});
        if (st[1] > now) {
            throw new ApiException("尝试次数过多，请 " + ((st[1] - now) / 1000 + 1) + " 秒后再试");
        }

        if (!checkPassword(username, password)) {
            long fails = (now - st[1] > 60_000L && st[1] != 0) ? 0 : st[0];
            fails = fails + 1;
            long lockUntil = fails >= 5 ? now + 60_000L : 0;
            attempt.put(ip, new long[]{lockUntil > 0 ? 0 : fails, lockUntil});
            throw new ApiException("账号或密码不正确");
        }

        attempt.remove(ip);
        startSession(req, username);
        Map<String, Object> m = ok("登录成功");
        m.put("name", nameOf(username));
        return m;
    }

    // ---------------- 注册（注册后直接登录） ----------------

    @PostMapping("/register")
    public Map<String, Object> register(@RequestBody Map<String, String> body, HttpServletRequest req) {
        String username = trim(body.get("username"));
        String name = trim(body.get("name"));
        String password = body.getOrDefault("password", "");
        validateUsername(username);
        validateName(name);
        validatePassword(password);
        if (findUserHash(username) != null) {
            throw new ApiException("用户名已被注册");
        }
        jdbc.update("INSERT INTO NAV_USER (USERNAME, NAME, PASSWORD, CREATED_AT) VALUES (?,?,?,?)",
                username, name, password, new Timestamp(System.currentTimeMillis()));
        startSession(req, username);
        Map<String, Object> m = ok("注册成功");
        m.put("name", name);
        return m;
    }

    // ---------------- 忘记密码（内网简单模式：凭用户名直接重置） ----------------

    @PostMapping("/forgot")
    public Map<String, Object> forgot(@RequestBody Map<String, String> body) {
        String username = trim(body.get("username"));
        String newPassword = body.getOrDefault("newPassword", "");
        validateUsername(username);
        validatePassword(newPassword);
        if (findUserHash(username) == null) {
            throw new ApiException("该用户名不存在");
        }
        jdbc.update("UPDATE NAV_USER SET PASSWORD = ? WHERE USERNAME = ?",
                newPassword, username);
        return ok("密码已重置，请用新密码登录");
    }

    @PostMapping("/logout")
    public Map<String, Object> logout(HttpServletRequest req) {
        HttpSession s = req.getSession(false);
        if (s != null) {
            s.invalidate();
        }
        return ok("已退出");
    }

    @GetMapping("/session")
    public Map<String, Object> session(HttpServletRequest req) {
        HttpSession s = req.getSession(false);
        Object who = s == null ? null : s.getAttribute(AdminAuthInterceptor.SESSION_KEY);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("success", true);
        m.put("loggedIn", who != null);
        m.put("username", who);
        m.put("name", who == null ? null : nameOf(who.toString()));
        return m;
    }

    @GetMapping("/ping")
    public Map<String, Object> ping() {
        return ok("pong");
    }

    // ---------------- 账号校验 ----------------

    private boolean checkPassword(String username, String password) {
        if (username.isEmpty() || password.isEmpty()) {
            return false;
        }
        String stored = findUserHash(username);
        if (stored == null) {
            return false;
        }
        return stored.equals(password);
    }

    /** 显示姓名：没填则退回用户名 */
    private String nameOf(String username) {
        try {
            List<String> l = jdbc.queryForList("SELECT NAME FROM NAV_USER WHERE USERNAME = ?", String.class, username);
            String n = l.isEmpty() ? null : l.get(0);
            return (n == null || n.trim().isEmpty()) ? username : n.trim();
        } catch (Exception e) {
            return username;
        }
    }

    private String findUserHash(String username) {
        List<String> l = jdbc.queryForList("SELECT PASSWORD FROM NAV_USER WHERE USERNAME = ?", String.class, username);
        return l.isEmpty() ? null : l.get(0);
    }

    private static void validateUsername(String username) {
        if (username.isEmpty()) {
            throw new ApiException("用户名不能为空");
        }
        if (!USERNAME_RE.matcher(username).matches()) {
            throw new ApiException("用户名需为 2-30 位字母、数字、下划线或中文");
        }
    }

    private static void validateName(String name) {
        if (name == null || name.isEmpty()) {
            throw new ApiException("请填写姓名");
        }
        if (name.length() < 2 || name.length() > 30) {
            throw new ApiException("姓名需为 2-30 个字");
        }
    }

    private static void validatePassword(String password) {
        if (password == null || password.length() < 6) {
            throw new ApiException("密码至少 6 位");
        }
        if (password.length() > 64) {
            throw new ApiException("密码最多 64 位");
        }
    }

    private void startSession(HttpServletRequest req, String username) {
        HttpSession session = req.getSession(true);
        session.setAttribute(AdminAuthInterceptor.SESSION_KEY, username);
        session.setMaxInactiveInterval(8 * 3600);
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static Map<String, Object> ok(String msg) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("success", true);
        m.put("message", msg);
        return m;
    }

    private static String clientIp(HttpServletRequest req) {
        String xff = req.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isEmpty()) {
            return xff.split(",")[0].trim();
        }
        return req.getRemoteAddr();
    }

}
