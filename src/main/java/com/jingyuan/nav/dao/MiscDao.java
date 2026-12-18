package com.jingyuan.nav.dao;

import com.jingyuan.nav.model.MiscNote;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.text.SimpleDateFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Repository
public class MiscDao {

    private final JdbcTemplate jdbc;

    public MiscDao(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final SimpleDateFormat FMT = new SimpleDateFormat("yyyy-MM-dd HH:mm");

    private static String ts(Timestamp t) {
        return t == null ? null : FMT.format(t);
    }

    public List<MiscNote> list() {
        // 列表不带正文，减少传输
        return jdbc.query("SELECT ID, TITLE, CATEGORY, SORT_NO, UPDATED_BY, CREATED_AT, UPDATED_AT FROM NAV_MISC WHERE DELETED = 0 ORDER BY CATEGORY, SORT_NO, ID",
                (rs, i) -> {
                    MiscNote m = new MiscNote();
                    m.id = rs.getLong("ID");
                    m.title = rs.getString("TITLE");
                    m.category = rs.getString("CATEGORY");
                    m.sortNo = rs.getInt("SORT_NO");
                    m.updatedBy = rs.getString("UPDATED_BY");
                    m.createdAt = ts(rs.getTimestamp("CREATED_AT"));
                    m.updatedAt = ts(rs.getTimestamp("UPDATED_AT"));
                    return m;
                });
    }

    public MiscNote get(long id) {
        List<MiscNote> l = jdbc.query("SELECT ID, TITLE, CATEGORY, CONTENT, SORT_NO, UPDATED_BY, CREATED_AT, UPDATED_AT FROM NAV_MISC WHERE ID = ?",
                (rs, i) -> {
                    MiscNote m = new MiscNote();
                    m.id = rs.getLong("ID");
                    m.title = rs.getString("TITLE");
                    m.category = rs.getString("CATEGORY");
                    m.content = rs.getString("CONTENT");
                    m.sortNo = rs.getInt("SORT_NO");
                    m.updatedBy = rs.getString("UPDATED_BY");
                    m.createdAt = ts(rs.getTimestamp("CREATED_AT"));
                    m.updatedAt = ts(rs.getTimestamp("UPDATED_AT"));
                    return m;
                }, id);
        return l.isEmpty() ? null : l.get(0);
    }

    public void insert(MiscNote m) {
        Timestamp now = new Timestamp(System.currentTimeMillis());
        Integer max = jdbc.queryForObject("SELECT MAX(SORT_NO) FROM NAV_MISC WHERE DELETED = 0", Integer.class);
        int sort = (max == null ? 0 : max) + 10;
        jdbc.update("INSERT INTO NAV_MISC (TITLE, CATEGORY, CONTENT, SORT_NO, UPDATED_BY, CREATED_AT, UPDATED_AT, DELETED) "
                        + "VALUES (?,?,?,?,?,?,?,0)",
                m.title, m.category, m.content, sort, m.updatedBy, now, now);
    }

    public void update(long id, MiscNote m) {
        jdbc.update("UPDATE NAV_MISC SET TITLE=?, CATEGORY=?, CONTENT=?, UPDATED_BY=?, UPDATED_AT=? WHERE ID=?",
                m.title, m.category, m.content, m.updatedBy,
                new Timestamp(System.currentTimeMillis()), id);
    }

    public void delete(long id) {
        jdbc.update("UPDATE NAV_MISC SET DELETED=1, UPDATED_AT=? WHERE ID=?",
                new Timestamp(System.currentTimeMillis()), id);
    }

    // ---------------- 公共信息分类（内置「公告」） ----------------

    public static final String DEFAULT_CATEGORY = "公告";

    public List<Map<String, Object>> listCategories() {
        // 公告永远排第一
        return jdbc.query("SELECT ID, NAME FROM NAV_MISC_CATEGORY "
                        + "ORDER BY CASE WHEN NAME = '公告' THEN 0 ELSE 1 END, SORT_NO, ID",
                (rs, i) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getLong("ID"));
                    m.put("name", rs.getString("NAME"));
                    return m;
                });
    }

    public void ensureDefaultCategory() {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM NAV_MISC_CATEGORY", Integer.class);
        if (n == null || n == 0) {
            insertCategory(DEFAULT_CATEGORY);
        }
    }

    public boolean categoryExists(String name) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM NAV_MISC_CATEGORY WHERE NAME = ?", Integer.class, name);
        return n != null && n > 0;
    }

    public void insertCategory(String name) {
        Integer max = jdbc.queryForObject("SELECT MAX(SORT_NO) FROM NAV_MISC_CATEGORY", Integer.class);
        int sort = (max == null ? 0 : max) + 10;
        jdbc.update("INSERT INTO NAV_MISC_CATEGORY (NAME, SORT_NO, CREATED_AT) VALUES (?,?,?)",
                name, sort, new Timestamp(System.currentTimeMillis()));
    }

    public Map<String, Object> findCategory(long id) {
        List<Map<String, Object>> l = jdbc.query("SELECT ID, NAME FROM NAV_MISC_CATEGORY WHERE ID = ?",
                (rs, i) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getLong("ID"));
                    m.put("name", rs.getString("NAME"));
                    return m;
                }, id);
        return l.isEmpty() ? null : l.get(0);
    }

    public void renameCategoryAndNotes(long id, String oldName, String newName) {
        jdbc.update("UPDATE NAV_MISC_CATEGORY SET NAME = ? WHERE ID = ?", newName, id);
        jdbc.update("UPDATE NAV_MISC SET CATEGORY = ? WHERE CATEGORY = ?", newName, oldName);
    }

    public void deleteCategory(long id, String name) {
        ensureDefaultCategory();
        jdbc.update("UPDATE NAV_MISC SET CATEGORY = ? WHERE CATEGORY = ?", DEFAULT_CATEGORY, name);
        jdbc.update("DELETE FROM NAV_MISC_CATEGORY WHERE ID = ?", id);
    }

    /** 把历史文档里出现过的分类补进分类表，兼容老数据 */
    public void syncCategories() {
        ensureDefaultCategory();
        List<String> existing = jdbc.queryForList("SELECT NAME FROM NAV_MISC_CATEGORY", String.class);
        List<String> used = jdbc.queryForList(
                "SELECT DISTINCT CATEGORY FROM NAV_MISC WHERE DELETED = 0 AND CATEGORY IS NOT NULL", String.class);
        for (String c : used) {
            if (c == null) { continue; }
            String name = c.trim();
            if (name.isEmpty() || existing.contains(name)) { continue; }
            insertCategory(name);
            existing.add(name);
        }
    }

    // ---------------- 公共信息正文内嵌图片（富文本编辑器上传） ----------------

    public void insertImg(String name, String fileKey, Long size, String contentType) {
        jdbc.update("INSERT INTO NAV_MISC_IMG (NAME, FILE_KEY, FILE_SIZE, CONTENT_TYPE, CREATED_AT) VALUES (?,?,?,?,?)",
                name, fileKey, size, contentType, new Timestamp(System.currentTimeMillis()));
    }

    public long findImgIdByKey(String fileKey) {
        Long id = jdbc.queryForObject("SELECT ID FROM NAV_MISC_IMG WHERE FILE_KEY = ?", Long.class, fileKey);
        return id == null ? 0L : id;
    }

    public Map<String, Object> findImg(long id) {
        List<Map<String, Object>> l = jdbc.query(
                "SELECT ID, NAME, FILE_KEY, CONTENT_TYPE FROM NAV_MISC_IMG WHERE ID = ?",
                (rs, i) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getLong("ID"));
                    m.put("name", rs.getString("NAME"));
                    m.put("fileKey", rs.getString("FILE_KEY"));
                    m.put("contentType", rs.getString("CONTENT_TYPE"));
                    return m;
                }, id);
        return l.isEmpty() ? null : l.get(0);
    }
}
