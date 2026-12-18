package com.jingyuan.nav.controller;

import com.jingyuan.nav.config.AdminAuthInterceptor;
import com.jingyuan.nav.dao.MiscDao;
import com.jingyuan.nav.dao.NavDao;
import com.jingyuan.nav.model.MiscNote;
import com.jingyuan.nav.service.FileStorageService;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;
import java.net.URLEncoder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/misc")
public class MiscController {

    private final MiscDao dao;
    private final NavDao navDao;
    private final FileStorageService storage;

    public MiscController(MiscDao dao, NavDao navDao, FileStorageService storage) {
        this.dao = dao;
        this.navDao = navDao;
        this.storage = storage;
    }

    @GetMapping
    public Map<String, Object> list() {
        dao.syncCategories();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("success", true);
        m.put("items", dao.list());
        m.put("categories", dao.listCategories());
        return m;
    }

    @GetMapping("/{id}")
    public Map<String, Object> get(@PathVariable long id) {
        MiscNote n = dao.get(id);
        if (n == null) {
            throw new ApiException("文档不存在");
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("success", true);
        m.put("item", n);
        return m;
    }

    @PostMapping
    public Map<String, Object> create(@RequestBody MiscNote body, HttpServletRequest req) {
        MiscNote n = normalize(body);
        n.updatedBy = currentUser(req);
        dao.insert(n);
        navDao.audit("CREATE", "MISC", null, "新建杂项文档：" + n.title, currentUser(req));
        return ok("已创建");
    }

    @PutMapping("/{id}")
    public Map<String, Object> update(@PathVariable long id, @RequestBody MiscNote body, HttpServletRequest req) {
        if (dao.get(id) == null) {
            throw new ApiException("文档不存在");
        }
        MiscNote n = normalize(body);
        n.updatedBy = currentUser(req);
        dao.update(id, n);
        navDao.audit("UPDATE", "MISC", id, "修改杂项文档：" + n.title, currentUser(req));
        return ok("已保存");
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> delete(@PathVariable long id, HttpServletRequest req) {
        MiscNote old = dao.get(id);
        if (old == null) {
            throw new ApiException("文档不存在");
        }
        dao.delete(id);
        navDao.audit("DELETE", "MISC", id, "删除杂项文档：" + old.title, currentUser(req));
        return ok("已删除");
    }

    // ---------------- 公共信息分类管理 ----------------

    @PostMapping("/categories")
    public Map<String, Object> addCategory(@RequestBody Map<String, String> body) {
        String name = trim(body.get("name"));
        if (name.isEmpty()) {
            throw new ApiException("分类名称不能为空");
        }
        if (name.length() > 30) {
            throw new ApiException("分类名称最多 30 个字");
        }
        dao.ensureDefaultCategory();
        if (dao.categoryExists(name)) {
            throw new ApiException("分类已存在");
        }
        dao.insertCategory(name);
        return ok("已添加分类");
    }

    @PutMapping("/categories/{id}")
    public Map<String, Object> renameCategory(@PathVariable long id, @RequestBody Map<String, String> body) {
        Map<String, Object> cat = dao.findCategory(id);
        if (cat == null) {
            throw new ApiException("分类不存在");
        }
        String oldName = (String) cat.get("name");
        if (MiscDao.DEFAULT_CATEGORY.equals(oldName)) {
            throw new ApiException("公告分类不能改名");
        }
        String name = trim(body.get("name"));
        if (name.isEmpty()) {
            throw new ApiException("分类名称不能为空");
        }
        if (name.length() > 30) {
            throw new ApiException("分类名称最多 30 个字");
        }
        if (!name.equals(oldName) && dao.categoryExists(name)) {
            throw new ApiException("分类已存在");
        }
        dao.renameCategoryAndNotes(id, oldName, name);
        return ok("已保存");
    }

    @DeleteMapping("/categories/{id}")
    public Map<String, Object> deleteCategory(@PathVariable long id) {
        Map<String, Object> cat = dao.findCategory(id);
        if (cat == null) {
            throw new ApiException("分类不存在");
        }
        if (MiscDao.DEFAULT_CATEGORY.equals(cat.get("name"))) {
            throw new ApiException("公告分类不能删除");
        }
        dao.deleteCategory(id, (String) cat.get("name"));
        return ok("已删除分类，原分类下的文档已移到「公告」");
    }

    // ---------------- 正文内嵌图片（富文本编辑器用） ----------------

    @PostMapping("/imgs")
    public Map<String, Object> uploadImg(@RequestParam("file") MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new ApiException("图片内容为空");
        }
        String name = cleanName(file.getOriginalFilename());
        String key = storage.store("misc-img", 0, name, file);
        dao.insertImg(name, key, file.getSize(), file.getContentType());
        long id = dao.findImgIdByKey(key);
        String url = "/api/misc/imgs/" + id + "/raw";
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("url", url);
        data.put("alt", name);
        data.put("href", url);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("errno", 0);
        m.put("data", data);
        return m;
    }

    @GetMapping("/imgs/{id}/raw")
    public ResponseEntity<Resource> imgRaw(@PathVariable long id) throws Exception {
        Map<String, Object> img = dao.findImg(id);
        if (img == null) {
            throw new ApiException("图片不存在");
        }
        Path p = storage.resolve("misc-img", 0, (String) img.get("fileKey"));
        if (!Files.exists(p)) {
            throw new ApiException("文件已丢失");
        }
        FileSystemResource res = new FileSystemResource(p.toFile());
        String encoded = URLEncoder.encode((String) img.get("name"), "UTF-8").replace("+", "%20");
        MediaType mt = MediaType.APPLICATION_OCTET_STREAM;
        String ct = (String) img.get("contentType");
        if (ct != null && !ct.isEmpty()) {
            try {
                mt = MediaType.parseMediaType(ct);
            } catch (Exception ignored) {
            }
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename*=UTF-8''" + encoded)
                .contentType(mt)
                .contentLength(p.toFile().length())
                .body(res);
    }

    private static String cleanName(String s) {
        if (s == null) {
            return "图片";
        }
        s = s.replace('\\', '/');
        int slash = s.lastIndexOf('/');
        if (slash >= 0) {
            s = s.substring(slash + 1);
        }
        s = s.replaceAll("[\\r\\n\\t\\u0000-\\u001f]", "").trim();
        if (s.isEmpty()) {
            s = "图片";
        }
        if (s.length() > 150) {
            s = s.substring(s.length() - 150);
        }
        return s;
    }

    private MiscNote normalize(MiscNote n) {
        String title = trim(n.title);
        if (title.isEmpty()) {
            throw new ApiException("标题不能为空");
        }
        if (title.length() > 80) {
            throw new ApiException("标题最多 80 个字");
        }
        String cat = trim(n.category);
        if (cat.isEmpty()) {
            cat = MiscDao.DEFAULT_CATEGORY;
        }
        if (cat.length() > 30) {
            throw new ApiException("分类最多 30 个字");
        }
        dao.ensureDefaultCategory();
        if (!dao.categoryExists(cat)) {
            throw new ApiException("分类「" + cat + "」不存在，请先在「管理分类」里创建");
        }
        String content = n.content == null ? "" : n.content;
        if (content.length() > 3000) {
            throw new ApiException("内容过长（最多 3000 字符，含格式标记）");
        }
        n.title = title;
        n.category = cat;
        n.content = content;
        return n;
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static String currentUser(HttpServletRequest req) {
        HttpSession s = req.getSession(false);
        Object o = s == null ? null : s.getAttribute(AdminAuthInterceptor.SESSION_KEY);
        return o == null ? null : o.toString();
    }

    private static Map<String, Object> ok(String msg) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("success", true);
        m.put("message", msg);
        return m;
    }
}
