package com.jingyuan.nav.controller;

import com.jingyuan.nav.config.AdminAuthInterceptor;
import com.jingyuan.nav.dao.KnowledgeDao;
import com.jingyuan.nav.dao.NavDao;
import com.jingyuan.nav.model.Knowledge;
import com.jingyuan.nav.model.KnowledgeDoc;
import com.jingyuan.nav.model.KnowledgeImg;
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 知识分享记录：定时知识分享会的手动记录。
 * 每条包含：标题 / 主要内容 / 备注 / 多个文档（可下载，带下载次数）/ 多张图片 / 点赞数。
 */
@RestController
@RequestMapping("/api/knowledge")
public class KnowledgeController {

    private static final String BUCKET = "knowledge";

    private final KnowledgeDao dao;
    private final NavDao navDao;
    private final FileStorageService storage;

    public KnowledgeController(KnowledgeDao dao, NavDao navDao, FileStorageService storage) {
        this.dao = dao;
        this.navDao = navDao;
        this.storage = storage;
    }

    @GetMapping
    public Map<String, Object> list() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("success", true);
        m.put("items", dao.list());
        return m;
    }

    @GetMapping("/{id}")
    public Map<String, Object> get(@PathVariable long id) {
        Knowledge k = dao.get(id);
        if (k == null) {
            throw new ApiException("知识分享不存在");
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("success", true);
        m.put("item", k);
        return m;
    }

    @PostMapping
    public Map<String, Object> create(@RequestBody Knowledge body, HttpServletRequest req) {
        Knowledge k = normalize(body);
        k.opUser = currentUser(req);
        dao.insert(k);
        navDao.audit("CREATE", "KNOWLEDGE", null, "新建知识分享：" + k.title, currentUser(req));
        return ok("已创建");
    }

    @PutMapping("/{id}")
    public Map<String, Object> update(@PathVariable long id, @RequestBody Knowledge body, HttpServletRequest req) {
        if (dao.get(id) == null) {
            throw new ApiException("知识分享不存在");
        }
        Knowledge k = normalize(body);
        k.opUser = currentUser(req);
        dao.update(id, k);
        navDao.audit("UPDATE", "KNOWLEDGE", id, "修改知识分享：" + k.title, currentUser(req));
        return ok("已保存");
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> delete(@PathVariable long id, HttpServletRequest req) {
        Knowledge old = dao.get(id);
        if (old == null) {
            throw new ApiException("知识分享不存在");
        }
        dao.delete(id);
        navDao.audit("DELETE", "KNOWLEDGE", id, "删除知识分享：" + old.title, currentUser(req));
        return ok("已删除");
    }

    @PostMapping("/{id}/like")
    public Map<String, Object> like(@PathVariable long id) {
        Knowledge k = dao.get(id);
        if (k == null) {
            throw new ApiException("知识分享不存在");
        }
        dao.incrLike(id);
        Map<String, Object> m = ok("已点赞");
        m.put("likeCount", (k.likeCount == null ? 0 : k.likeCount) + 1);
        return m;
    }

    // ---------------- 文档 ----------------

    @PostMapping("/{id}/docs")
    public Map<String, Object> uploadDoc(@PathVariable long id,
                                         @RequestParam("file") MultipartFile file) throws Exception {
        if (dao.get(id) == null) {
            throw new ApiException("知识分享不存在");
        }
        if (file == null || file.isEmpty()) {
            throw new ApiException("文件内容为空");
        }
        String name = cleanName(file.getOriginalFilename());
        String key = storage.store(BUCKET, id, name, file);
        KnowledgeDoc d = new KnowledgeDoc();
        d.knowledgeId = id;
        d.name = name;
        d.fileKey = key;
        d.fileSize = file.getSize();
        d.contentType = file.getContentType();
        d.sha256 = sha256(file);
        dao.insertDoc(d);
        dao.touch(id);
        return ok("已上传文档");
    }

    @DeleteMapping("/docs/{docId}")
    public Map<String, Object> deleteDoc(@PathVariable long docId) {
        KnowledgeDoc d = dao.findDoc(docId);
        if (d == null) {
            throw new ApiException("文档不存在");
        }
        dao.deleteDoc(docId);
        storage.delete(BUCKET, d.knowledgeId, d.fileKey);
        dao.touch(d.knowledgeId);
        return ok("已删除文档");
    }

    @GetMapping("/docs/{docId}/download")
    public ResponseEntity<Resource> downloadDoc(@PathVariable long docId) throws Exception {
        KnowledgeDoc d = dao.findDoc(docId);
        if (d == null) {
            throw new ApiException("文档不存在");
        }
        Path p = storage.resolve(BUCKET, d.knowledgeId, d.fileKey);
        if (!Files.exists(p)) {
            throw new ApiException("文件已丢失，请重新上传");
        }
        dao.incrDownload(docId);
        return serveFile(p, d.name, d.contentType, false);
    }

    // ---------------- 图片 ----------------

    @PostMapping("/{id}/imgs")
    public Map<String, Object> uploadImg(@PathVariable long id,
                                         @RequestParam("file") MultipartFile file) throws Exception {
        if (dao.get(id) == null) {
            throw new ApiException("知识分享不存在");
        }
        if (file == null || file.isEmpty()) {
            throw new ApiException("文件内容为空");
        }
        String name = cleanName(file.getOriginalFilename());
        String key = storage.store(BUCKET, id, name, file);
        KnowledgeImg im = new KnowledgeImg();
        im.knowledgeId = id;
        im.name = name;
        im.fileKey = key;
        im.fileSize = file.getSize();
        im.contentType = file.getContentType();
        dao.insertImg(im);
        dao.touch(id);
        return ok("已上传图片");
    }

    /** 富文本编辑器通用图片上传（不关联具体分享，返回 wangEditor 约定的格式） */
    @PostMapping("/imgs")
    public Map<String, Object> uploadImgAny(@RequestParam("file") MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new ApiException("图片内容为空");
        }
        String name = cleanName(file.getOriginalFilename());
        String key = storage.store(BUCKET, 0, name, file);
        KnowledgeImg im = new KnowledgeImg();
        im.knowledgeId = 0L;
        im.name = name;
        im.fileKey = key;
        im.fileSize = file.getSize();
        im.contentType = file.getContentType();
        dao.insertImg(im);
        long imgId = dao.findImgIdByKey(key);
        String url = "/api/knowledge/imgs/" + imgId + "/raw";
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("url", url);
        data.put("alt", name);
        data.put("href", url);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("errno", 0);
        m.put("success", true);
        m.put("message", "已上传图片");
        m.put("data", data);
        return m;
    }

    @DeleteMapping("/imgs/{imgId}")
    public Map<String, Object> deleteImg(@PathVariable long imgId) {
        KnowledgeImg im = dao.findImg(imgId);
        if (im == null) {
            throw new ApiException("图片不存在");
        }
        dao.deleteImg(imgId);
        storage.delete(BUCKET, im.knowledgeId, im.fileKey);
        dao.touch(im.knowledgeId);
        return ok("已删除图片");
    }

    @GetMapping("/imgs/{imgId}/raw")
    public ResponseEntity<Resource> imgRaw(@PathVariable long imgId) throws Exception {
        KnowledgeImg im = dao.findImg(imgId);
        if (im == null) {
            throw new ApiException("图片不存在");
        }
        Path p = storage.resolve(BUCKET, im.knowledgeId, im.fileKey);
        if (!Files.exists(p)) {
            throw new ApiException("文件已丢失");
        }
        return serveFile(p, im.name, im.contentType, true);
    }

    // ---------------- 工具 ----------------

    private ResponseEntity<Resource> serveFile(Path p, String name, String contentType, boolean inline) throws Exception {
        FileSystemResource res = new FileSystemResource(p.toFile());
        String encoded = URLEncoder.encode(name, "UTF-8").replace("+", "%20");
        MediaType mt = MediaType.APPLICATION_OCTET_STREAM;
        if (contentType != null && !contentType.isEmpty()) {
            try {
                mt = MediaType.parseMediaType(contentType);
            } catch (Exception ignored) {
            }
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        (inline ? "inline" : "attachment") + "; filename*=UTF-8''" + encoded)
                .contentType(mt)
                .contentLength(p.toFile().length())
                .body(res);
    }

    private Knowledge normalize(Knowledge k) {
        String title = trim(k.title);
        if (title.isEmpty()) {
            throw new ApiException("标题不能为空");
        }
        if (title.length() > 80) {
            throw new ApiException("标题最多 80 个字");
        }
        String content = k.content == null ? "" : k.content;
        if (content.length() > 3000) {
            throw new ApiException("主要内容过长（最多 3000 字符，含格式标记）");
        }
        String remark = k.remark == null ? "" : k.remark;
        if (remark.length() > 400) {
            throw new ApiException("备注最多 400 个字");
        }
        k.title = title;
        k.content = content;
        k.remark = remark;
        return k;
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static String cleanName(String s) {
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
            sb.append(String.format("%02x", b));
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
