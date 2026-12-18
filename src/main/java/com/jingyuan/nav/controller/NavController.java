package com.jingyuan.nav.controller;

import com.jingyuan.nav.config.AdminAuthInterceptor;
import com.jingyuan.nav.dao.NavDao;
import com.jingyuan.nav.model.Category;
import com.jingyuan.nav.model.Item;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;
import java.util.*;

@RestController
@RequestMapping("/api")
public class NavController {

    private final NavDao dao;

    public NavController(NavDao dao) {
        this.dao = dao;
    }

    // ---------------- 读取 ----------------

    @GetMapping("/data")
    public Map<String, Object> data(HttpServletRequest req) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("success", true);

        List<Category> categories;
        List<Item> items;
        boolean loggedIn = isLoggedIn(req);

        categories = dao.listCategories();
        items = dao.listItems(false);

        // 未分类的条目也回传，前端归到「未分类」组，避免丢数据
        Map<Long, Integer> counts = new HashMap<>();
        for (Item it : items) {
            counts.merge(it.getCategoryId() == null ? -1L : it.getCategoryId(), 1, Integer::sum);
        }

        m.put("categories", categories);
        m.put("items", items);
        m.put("counts", counts);
        m.put("loggedIn", loggedIn);
        m.put("operator", currentUser(req));
        return m;
    }

    @GetMapping("/trash")
    public Map<String, Object> trash() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("success", true);
        List<Item> all = dao.listItems(true);
        List<Item> deleted = new ArrayList<>();
        for (Item it : all) {
            if (it.getDeleted() != null && it.getDeleted() == 1) {
                deleted.add(it);
            }
        }
        m.put("items", deleted);
        return m;
    }

    @GetMapping("/audit")
    public Map<String, Object> audit(@RequestParam(required = false) String module,
                                     @RequestParam(required = false) String act,
                                     @RequestParam(required = false) String q,
                                     @RequestParam(required = false) Integer page,
                                     @RequestParam(required = false) Integer size) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (module != null && !module.trim().isEmpty()) {
            where.append(" AND TARGET_TYPE = ?");
            args.add(module.trim());
        }
        if (act != null && !act.trim().isEmpty()) {
            where.append(" AND ACT = ?");
            args.add(act.trim());
        }
        if (q != null && !q.trim().isEmpty()) {
            where.append(" AND (DETAIL_TEXT LIKE ? OR OP_USER LIKE ?)");
            String like = "%" + q.trim() + "%";
            args.add(like);
            args.add(like);
        }
        int p = (page == null || page < 1) ? 1 : page;
        int sz = (size == null || size < 1) ? 20 : Math.min(size, 100);
        int total = dao.countAudit(where.toString(), args);
        int offset = (p - 1) * sz;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("success", true);
        m.put("total", total);
        m.put("page", p);
        m.put("size", sz);
        m.put("logs", dao.listAuditPage(where.toString(), args, offset, sz));
        return m;
    }

    // ---------------- 条目增删改 ----------------

    @PostMapping("/items")
    public Map<String, Object> createItem(@RequestBody Item body, HttpServletRequest req) {
        normalize(body);
        Integer max = dao.maxItemSortInCategory(body.getCategoryId());
        body.setSortNo(max + 10);
        dao.insertItem(body);
        dao.audit("CREATE", "ITEM", null, "新增：" + body.getName() + " → " + body.getUrl(), currentUser(req));
        return ok("已添加");
    }

    @PutMapping("/items/{id}")
    public Map<String, Object> updateItem(@PathVariable long id, @RequestBody Item body, HttpServletRequest req) {
        Item old = dao.findItem(id);
        if (old == null) {
            throw new ApiException("条目不存在");
        }
        normalize(body);
        // 换了分类就排到新分类末尾，避免与组内其他条目排序号撞车
        boolean moved = !java.util.Objects.equals(old.getCategoryId(), body.getCategoryId());
        dao.updateItem(id, body);
        if (moved) {
            dao.updateItemSort(id, dao.maxItemSortInCategory(body.getCategoryId()) + 10);
        }
        dao.audit("UPDATE", "ITEM", id, "修改：" + old.getName() + " → " + body.getName()
                + " (" + old.getUrl() + " → " + body.getUrl() + ")", currentUser(req));
        return ok("已保存");
    }

    @DeleteMapping("/items/{id}")
    public Map<String, Object> deleteItem(@PathVariable long id, HttpServletRequest req) {
        Item old = dao.findItem(id);
        if (old == null) {
            throw new ApiException("条目不存在");
        }
        dao.softDeleteItem(id);
        dao.audit("DELETE", "ITEM", id, "删除（可恢复）：" + old.getName() + " " + old.getUrl(), currentUser(req));
        return ok("已移入回收站");
    }

    @PostMapping("/items/{id}/restore")
    public Map<String, Object> restoreItem(@PathVariable long id, HttpServletRequest req) {
        dao.restoreItem(id);
        dao.audit("RESTORE", "ITEM", id, "从回收站恢复", currentUser(req));
        return ok("已恢复");
    }

    @DeleteMapping("/items/{id}/purge")
    public Map<String, Object> purgeItem(@PathVariable long id, HttpServletRequest req) {
        Item old = dao.findItem(id);
        dao.purgeItem(id);
        if (old != null) {
            dao.audit("PURGE", "ITEM", id, "彻底删除：" + old.getName(), currentUser(req));
        }
        return ok("已彻底删除");
    }

    @PostMapping("/items/{id}/click")
    public Map<String, Object> click(@PathVariable long id) {
        try {
            dao.addClick(id);
        } catch (Exception ignored) {
            // 计数失败不影响跳转
        }
        return ok("ok");
    }

    @PostMapping("/items/reorder")
    public Map<String, Object> reorder(@RequestBody Map<String, List<Long>> body) {
        List<Long> ids = body.get("ids");
        if (ids != null) {
            int sort = 10;
            for (Long id : ids) {
                dao.updateItemSort(id, sort);
                sort += 10;
            }
        }
        return ok("顺序已保存");
    }

    // ---------------- 分类 ----------------

    @PostMapping("/categories")
    public Map<String, Object> createCategory(@RequestBody Map<String, String> body, HttpServletRequest req) {
        String name = trim(body.get("name"));
        if (name.isEmpty()) {
            throw new ApiException("分类名称不能为空");
        }
        if (name.length() > 30) {
            throw new ApiException("分类名称最多 30 个字");
        }
        dao.insertCategory(name, dao.maxCategorySort() + 10);
        dao.audit("CREATE", "CATEGORY", null, "新增分类：" + name, currentUser(req));
        return ok("已添加分类");
    }

    @PutMapping("/categories/{id}")
    public Map<String, Object> renameCategory(@PathVariable long id, @RequestBody Map<String, String> body, HttpServletRequest req) {
        String name = trim(body.get("name"));
        if (name.isEmpty()) {
            throw new ApiException("分类名称不能为空");
        }
        dao.updateCategory(id, name);
        dao.audit("UPDATE", "CATEGORY", id, "重命名分类：" + name, currentUser(req));
        return ok("已保存");
    }

    @DeleteMapping("/categories/{id}")
    public Map<String, Object> deleteCategory(@PathVariable long id, HttpServletRequest req) {
        int n = dao.countItemsInCategory(id);
        if (n > 0) {
            throw new ApiException("该分类下还有 " + n + " 个链接，请先移走或删除");
        }
        dao.deleteCategory(id);
        dao.audit("DELETE", "CATEGORY", id, "删除分类", currentUser(req));
        return ok("已删除分类");
    }

    // ---------------- 工具 ----------------

    private void normalize(Item it) {
        String name = trim(it.getName());
        if (name.isEmpty()) {
            throw new ApiException("名称不能为空");
        }
        if (name.length() > 60) {
            throw new ApiException("名称最多 60 个字");
        }
        String url = trim(it.getUrl());
        if (url.isEmpty()) {
            throw new ApiException("地址不能为空");
        }
        if (!url.contains("://")) {
            url = "http://" + url;
        }
        String lower = url.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            throw new ApiException("地址只支持 http:// 或 https:// 开头");
        }
        if (url.length() > 900) {
            throw new ApiException("地址过长");
        }
        String remark = trim(it.getRemark());
        if (remark.length() > 400) {
            throw new ApiException("备注最多 400 个字");
        }
        String iconText = trim(it.getIconText());
        if (iconWidth(iconText) > 4) {
            throw new ApiException("图标文字最多 2 个汉字或 4 个英文字母");
        }
        String color = trim(it.getIconColor());
        if (!color.matches("^#[0-9a-fA-F]{6}$")) {
            color = "";
        }
        it.setName(name);
        it.setUrl(url);
        it.setRemark(remark);
        it.setIconText(iconText);
        it.setIconColor(color);
    }

    /** 图标文字宽度：汉字算 2，英文/数字/符号算 1，最多 4 */
    private static int iconWidth(String s) {
        int w = 0;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            w += (cp > 0x2E80) ? 2 : 1;
            i += Character.charCount(cp);
        }
        return w;
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private boolean isLoggedIn(HttpServletRequest req) {
        return currentUser(req) != null;
    }

    private String currentUser(HttpServletRequest req) {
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
