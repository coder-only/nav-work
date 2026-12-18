package com.jingyuan.nav.controller;

import com.jingyuan.nav.config.AdminAuthInterceptor;
import com.jingyuan.nav.dao.NavDao;
import com.jingyuan.nav.dao.ProjectDao;
import com.jingyuan.nav.model.Project;
import com.jingyuan.nav.model.ProjectDoc;
import com.jingyuan.nav.model.ProjectNote;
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
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;

@RestController
@RequestMapping("/api")
public class ProjectController {

    private final ProjectDao dao;
    private final FileStorageService storage;
    private final NavDao navDao;

    public ProjectController(ProjectDao dao, FileStorageService storage, NavDao navDao) {
        this.dao = dao;
        this.storage = storage;
        this.navDao = navDao;
    }

    // ---------------- 项目 ----------------

    @GetMapping("/projects")
    public Map<String, Object> listProjects() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("success", true);
        m.put("projects", dao.listProjects());
        return m;
    }

    @GetMapping("/projects/{id}")
    public Map<String, Object> getProject(@PathVariable long id) {
        Project p = dao.getProject(id);
        if (p == null) {
            throw new ApiException("项目不存在");
        }
        dao.syncDocCategories(id);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("success", true);
        m.put("project", p);
        m.put("notes", dao.listNotes(id));
        m.put("docs", dao.listDocs(id));
        m.put("categories", dao.listDocCategories(id));
        return m;
    }

    @PostMapping("/projects")
    public Map<String, Object> createProject(@RequestBody Project body, HttpServletRequest req) {
        Project p = normalize(body);
        dao.insertProject(p);
        navDao.audit("CREATE", "PROJECT", null, "新建项目：" + p.name, currentUser(req));
        return ok("项目已创建");
    }

    @PutMapping("/projects/{id}")
    public Map<String, Object> updateProject(@PathVariable long id, @RequestBody Project body, HttpServletRequest req) {
        if (dao.getProject(id) == null) {
            throw new ApiException("项目不存在");
        }
        Project p = normalize(body);
        dao.updateProject(id, p);
        navDao.audit("UPDATE", "PROJECT", id, "修改项目：" + p.name, currentUser(req));
        return ok("已保存");
    }

    @DeleteMapping("/projects/{id}")
    public Map<String, Object> deleteProject(@PathVariable long id, HttpServletRequest req) {
        Project p = dao.getProject(id);
        if (p == null) {
            throw new ApiException("项目不存在");
        }
        dao.softDeleteProject(id);
        navDao.audit("DELETE", "PROJECT", id, "删除项目：" + p.name, currentUser(req));
        return ok("项目已删除");
    }

    // ---------------- 项目补充信息 ----------------

    @PostMapping("/projects/{id}/notes")
    public Map<String, Object> addNote(@PathVariable long id, @RequestBody ProjectNote body, HttpServletRequest req) {
        if (dao.getProject(id) == null) {
            throw new ApiException("项目不存在");
        }
        String title = trim(body.title);
        if (title.isEmpty()) {
            throw new ApiException("标题不能为空");
        }
        if (title.length() > 80) {
            throw new ApiException("标题最多 80 个字");
        }
        String content = body.content == null ? "" : body.content;
        if (content.length() > 5000) {
            throw new ApiException("内容最多 5000 字");
        }
        body.projectId = id;
        body.title = title;
        body.content = content;
        dao.insertNote(body);
        dao.touchProject(id);
        navDao.audit("CREATE", "PROJECT_NOTE", null, "项目补充信息：" + title, currentUser(req));
        return ok("已添加");
    }

    @PutMapping("/project-notes/{id}")
    public Map<String, Object> updateNote(@PathVariable long id, @RequestBody ProjectNote body, HttpServletRequest req) {
        ProjectNote old = dao.findNote(id);
        if (old == null) {
            throw new ApiException("记录不存在");
        }
        String title = trim(body.title);
        if (title.isEmpty()) {
            throw new ApiException("标题不能为空");
        }
        if (title.length() > 80) {
            throw new ApiException("标题最多 80 个字");
        }
        String content = body.content == null ? "" : body.content;
        if (content.length() > 5000) {
            throw new ApiException("内容最多 5000 字");
        }
        dao.updateNote(id, title, content);
        dao.touchProject(old.projectId);
        return ok("已保存");
    }

    @DeleteMapping("/project-notes/{id}")
    public Map<String, Object> deleteNote(@PathVariable long id, HttpServletRequest req) {
        ProjectNote old = dao.findNote(id);
        if (old == null) {
            throw new ApiException("记录不存在");
        }
        dao.deleteNote(id);
        dao.touchProject(old.projectId);
        return ok("已删除");
    }

    // ---------------- 项目文档 ----------------

    @PostMapping("/projects/{id}/docs")
    public Map<String, Object> upload(@PathVariable long id,
                                      @RequestParam("file") MultipartFile file,
                                      @RequestParam(value = "category", required = false, defaultValue = "") String category,
                                      @RequestParam(value = "remark", required = false, defaultValue = "") String remark,
                                      HttpServletRequest req) throws Exception {
        if (dao.getProject(id) == null) {
            throw new ApiException("项目不存在");
        }
        if (file == null || file.isEmpty()) {
            throw new ApiException("请选择要上传的文件");
        }
        if (file.getSize() > 100L * 1024 * 1024) {
            throw new ApiException("单个文件不能超过 100MB");
        }
        String cat = trim(category);
        if (cat.isEmpty()) {
            cat = ProjectDao.DEFAULT_DOC_CATEGORY;
        }
        if (cat.length() > 30) {
            throw new ApiException("分类最多 30 个字");
        }
        dao.ensureDefaultDocCategory(id);
        if (!dao.docCategoryExists(id, cat)) {
            throw new ApiException("分类「" + cat + "」不存在，请先在「管理分类」里创建");
        }
        String rem = trim(remark);
        if (rem.length() > 400) {
            throw new ApiException("备注最多 400 个字");
        }
        String original = cleanName(file.getOriginalFilename());
        String sha = sha256(file);
        String key = storage.store(id, original, file);

        ProjectDoc d = new ProjectDoc();
        d.projectId = id;
        d.name = original;
        d.category = cat;
        d.fileKey = key;
        d.fileSize = file.getSize();
        String ct = file.getContentType();
        if (ct == null) {
            ct = "application/octet-stream";
        }
        if (ct.length() > 120) {
            ct = ct.substring(0, 120);
        }
        d.contentType = ct;
        d.sha256 = sha;
        d.remark = rem;
        d.uploadedBy = currentUser(req) == null ? "游客" : currentUser(req);
        dao.insertDoc(d);
        dao.touchProject(id);
        navDao.audit("UPLOAD", "PROJECT_DOC", null, "上传文档：" + original + " (" + d.fileSize + " bytes)", currentUser(req));
        return ok("上传成功");
    }

    @PutMapping("/docs/{id}")
    public Map<String, Object> updateDocMeta(@PathVariable long id, @RequestBody Map<String, String> body) {
        ProjectDoc d = dao.findDoc(id);
        if (d == null) {
            throw new ApiException("文件不存在");
        }
        String cat = trim(body.get("category"));
        String rem = trim(body.get("remark"));
        if (cat.isEmpty()) {
            cat = ProjectDao.DEFAULT_DOC_CATEGORY;
        }
        if (cat.length() > 30) {
            throw new ApiException("分类最多 30 个字");
        }
        if (rem.length() > 400) {
            throw new ApiException("备注最多 400 个字");
        }
        dao.ensureDefaultDocCategory(d.projectId);
        if (!dao.docCategoryExists(d.projectId, cat)) {
            throw new ApiException("分类「" + cat + "」不存在，请先在「管理分类」里创建");
        }
        dao.updateDocMeta(id, cat, rem);
        dao.touchProject(d.projectId);
        return ok("已保存");
    }

    @DeleteMapping("/docs/{id}")
    public Map<String, Object> deleteDoc(@PathVariable long id, HttpServletRequest req) {
        ProjectDoc d = dao.findDoc(id);
        if (d == null) {
            throw new ApiException("文件不存在");
        }
        dao.deleteDoc(id);
        dao.touchProject(d.projectId);
        navDao.audit("DELETE", "PROJECT_DOC", id, "删除文档：" + d.name, currentUser(req));
        return ok("已删除");
    }

    @GetMapping("/docs/{id}/raw")
    public ResponseEntity<Resource> raw(@PathVariable long id) throws Exception {
        return serve(id, true);
    }

    @GetMapping("/docs/{id}/download")
    public ResponseEntity<Resource> download(@PathVariable long id) throws Exception {
        return serve(id, false);
    }

    // ---------------- 文档分类管理 ----------------

    @PostMapping("/projects/{id}/doc-categories")
    public Map<String, Object> addDocCategory(@PathVariable long id, @RequestBody Map<String, String> body) {
        if (dao.getProject(id) == null) {
            throw new ApiException("项目不存在");
        }
        String name = trim(body.get("name"));
        if (name.isEmpty()) {
            throw new ApiException("分类名称不能为空");
        }
        if (name.length() > 30) {
            throw new ApiException("分类名称最多 30 个字");
        }
        dao.ensureDefaultDocCategory(id);
        if (dao.docCategoryExists(id, name)) {
            throw new ApiException("分类已存在");
        }
        dao.insertDocCategory(id, name);
        dao.touchProject(id);
        return ok("已添加分类");
    }

    @PutMapping("/doc-categories/{id}")
    public Map<String, Object> renameDocCategory(@PathVariable long id, @RequestBody Map<String, String> body) {
        Map<String, Object> cat = dao.findDocCategory(id);
        if (cat == null) {
            throw new ApiException("分类不存在");
        }
        String oldName = (String) cat.get("name");
        if (ProjectDao.DEFAULT_DOC_CATEGORY.equals(oldName)) {
            throw new ApiException("默认分类不能改名");
        }
        String name = trim(body.get("name"));
        if (name.isEmpty()) {
            throw new ApiException("分类名称不能为空");
        }
        if (name.length() > 30) {
            throw new ApiException("分类名称最多 30 个字");
        }
        long pid = (Long) cat.get("projectId");
        if (!name.equals(oldName) && dao.docCategoryExists(pid, name)) {
            throw new ApiException("分类已存在");
        }
        dao.renameDocCategoryAndDocs(cat, name);
        dao.touchProject(pid);
        return ok("已保存");
    }

    @DeleteMapping("/doc-categories/{id}")
    public Map<String, Object> deleteDocCategory(@PathVariable long id) {
        Map<String, Object> cat = dao.findDocCategory(id);
        if (cat == null) {
            throw new ApiException("分类不存在");
        }
        if (ProjectDao.DEFAULT_DOC_CATEGORY.equals(cat.get("name"))) {
            throw new ApiException("默认分类不能删除");
        }
        dao.deleteDocCategory(cat);
        return ok("已删除分类，原分类下的文档已移到默认分类");
    }

    private ResponseEntity<Resource> serve(long id, boolean inline) throws Exception {
        ProjectDoc d = dao.findDoc(id);
        if (d == null) {
            throw new ApiException("文件不存在");
        }
        Path p = storage.resolve(d.projectId, d.fileKey);
        if (!Files.exists(p)) {
            throw new ApiException("文件已丢失，请重新上传");
        }
        FileSystemResource res = new FileSystemResource(p.toFile());
        String encoded = URLEncoder.encode(d.name, "UTF-8").replace("+", "%20");
        MediaType mt = MediaType.APPLICATION_OCTET_STREAM;
        if (d.contentType != null && !d.contentType.isEmpty()) {
            try {
                mt = MediaType.parseMediaType(d.contentType);
            } catch (Exception ignored) {
            }
        }
        // 文本类统一补 UTF-8，避免浏览器中文乱码
        if ("text".equals(mt.getType())) {
            mt = new MediaType("text", mt.getSubtype(), StandardCharsets.UTF_8);
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        (inline ? "inline" : "attachment") + "; filename*=UTF-8''" + encoded)
                .contentType(mt)
                .contentLength(p.toFile().length())
                .body(res);
    }

    // ---------------- 工具 ----------------

    private Project normalize(Project p) {
        String name = trim(p.name);
        if (name.isEmpty()) {
            throw new ApiException("项目名称不能为空");
        }
        if (name.length() > 60) {
            throw new ApiException("项目名称最多 60 个字");
        }
        String git = trim(p.gitUrl);
        if (git.length() > 800) {
            throw new ApiException("git 地址过长");
        }
        String summary = p.summary == null ? "" : p.summary;
        if (summary.length() > 500) {
            throw new ApiException("项目简介最多 500 字");
        }
        String status = trim(p.status);
        if (status.length() > 12) {
            throw new ApiException("状态最多 12 个字");
        }
        p.name = name;
        p.gitUrl = git;
        p.summary = summary;
        p.status = status;
        return p;
    }

    static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    static String cleanName(String s) {
        if (s == null) {
            return "文件";
        }
        s = s.replace('\\', '/');
        int slash = s.lastIndexOf('/');
        if (slash >= 0) {
            s = s.substring(slash + 1);
        }
        s = s.replaceAll("[\\r\\n\\t\\u0000-\\u001f]", "").trim();
        if (s.isEmpty()) {
            s = "文件";
        }
        if (s.length() > 150) {
            s = s.substring(s.length() - 150);
        }
        return s;
    }

    private static String sha256(MultipartFile f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = f.getInputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                md.update(buf, 0, n);
            }
        }
        byte[] dig = md.digest();
        StringBuilder sb = new StringBuilder(dig.length * 2);
        for (byte b : dig) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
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
