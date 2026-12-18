package com.jingyuan.nav.controller;

import com.jingyuan.nav.config.AdminAuthInterceptor;
import com.jingyuan.nav.dao.ContactDao;
import com.jingyuan.nav.dao.ProjectDao;
import com.jingyuan.nav.model.Contact;
import com.jingyuan.nav.model.Project;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/contacts")
public class ContactController {

    private final ContactDao dao;
    private final ProjectDao projectDao;

    public ContactController(ContactDao dao, ProjectDao projectDao) {
        this.dao = dao;
        this.projectDao = projectDao;
    }

    @GetMapping
    public Map<String, Object> search(@RequestParam(value = "q", required = false, defaultValue = "") String q) {
        List<Contact> list = dao.search(q);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("success", true);
        m.put("total", list.size());
        m.put("contacts", list);
        return m;
    }

    @PostMapping
    public Map<String, Object> create(@RequestBody Contact body, HttpServletRequest req) {
        String name = trim(body.name);
        String phone = trim(body.phone);
        if (name.isEmpty()) {
            throw new ApiException("请填写姓名");
        }
        if (name.length() > 20) {
            throw new ApiException("姓名最多 20 个字");
        }
        if (phone.isEmpty()) {
            throw new ApiException("请填写手机号");
        }
        if (!phone.matches("^[0-9+\\-\\s]{5,20}$")) {
            throw new ApiException("手机号格式不正确");
        }
        if (body.projectId == null) {
            throw new ApiException("请选择项目");
        }
        Project p = projectDao.getProject(body.projectId);
        if (p == null) {
            throw new ApiException("项目不存在");
        }
        String remark = trim(body.remark);
        if (remark.length() > 150) {
            throw new ApiException("备注最多 150 个字");
        }
        body.name = name;
        body.phone = phone;
        body.remark = remark;
        body.projectName = p.name;
        body.createdBy = currentUser(req);
        dao.insert(body);
        return ok("登记成功");
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> delete(@PathVariable long id) {
        dao.delete(id);
        return ok("已删除");
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static String currentUser(HttpServletRequest req) {
        HttpSession s = req.getSession(false);
        Object o = s == null ? null : s.getAttribute(AdminAuthInterceptor.SESSION_KEY);
        return o == null ? "游客" : o.toString();
    }

    private static Map<String, Object> ok(String msg) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("success", true);
        m.put("message", msg);
        return m;
    }
}
