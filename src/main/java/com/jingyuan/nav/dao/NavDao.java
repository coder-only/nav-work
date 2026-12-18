package com.jingyuan.nav.dao;

import com.jingyuan.nav.model.Category;
import com.jingyuan.nav.model.Item;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.text.SimpleDateFormat;
import java.util.List;

@Repository
public class NavDao {

    private final JdbcTemplate jdbc;

    public NavDao(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final SimpleDateFormat FMT = new SimpleDateFormat("yyyy-MM-dd HH:mm");

    private static String ts(Timestamp t) {
        return t == null ? null : FMT.format(t);
    }

    // ---------------- 分类 ----------------

    public List<Category> listCategories() {
        return jdbc.query("SELECT ID, NAME, SORT_NO FROM NAV_CATEGORY ORDER BY SORT_NO, ID",
                (rs, i) -> {
                    Category c = new Category();
                    c.setId(rs.getLong("ID"));
                    c.setName(rs.getString("NAME"));
                    c.setSortNo(rs.getInt("SORT_NO"));
                    return c;
                });
    }

    public void insertCategory(String name, int sortNo) {
        jdbc.update("INSERT INTO NAV_CATEGORY (NAME, SORT_NO, CREATED_AT) VALUES (?, ?, ?)",
                name, sortNo, new Timestamp(System.currentTimeMillis()));
    }

    public void updateCategory(long id, String name) {
        jdbc.update("UPDATE NAV_CATEGORY SET NAME = ? WHERE ID = ?", name, id);
    }

    public void deleteCategory(long id) {
        jdbc.update("DELETE FROM NAV_CATEGORY WHERE ID = ?", id);
    }

    public int maxCategorySort() {
        Integer v = jdbc.queryForObject("SELECT MAX(SORT_NO) FROM NAV_CATEGORY", Integer.class);
        return v == null ? 0 : v;
    }

    public int countItemsInCategory(long categoryId) {
        Integer v = jdbc.queryForObject(
                "SELECT COUNT(*) FROM NAV_ITEM WHERE CATEGORY_ID = ? AND DELETED = 0", Integer.class, categoryId);
        return v == null ? 0 : v;
    }

    // ---------------- 条目 ----------------

    private Item mapItem(ResultSet rs, int i) throws SQLException {
        Item it = new Item();
        it.setId(rs.getLong("ID"));
        long cid = rs.getLong("CATEGORY_ID");
        it.setCategoryId(rs.wasNull() ? null : cid);
        it.setName(rs.getString("NAME"));
        it.setUrl(rs.getString("LINK_URL"));
        it.setRemark(rs.getString("REMARK"));
        it.setIconText(rs.getString("ICON_TEXT"));
        it.setIconColor(rs.getString("ICON_COLOR"));
        it.setSortNo(rs.getInt("SORT_NO"));
        it.setClickCount(rs.getInt("CLICK_COUNT"));
        it.setDeleted(rs.getInt("DELETED"));
        it.setCreatedAt(ts(rs.getTimestamp("CREATED_AT")));
        it.setUpdatedAt(ts(rs.getTimestamp("UPDATED_AT")));
        return it;
    }

    private static final String ITEM_COLS =
            "ID, CATEGORY_ID, NAME, LINK_URL, REMARK, ICON_TEXT, ICON_COLOR, SORT_NO, CLICK_COUNT, DELETED, CREATED_AT, UPDATED_AT";

    public List<Item> listItems(boolean includeDeleted) {
        String sql = "SELECT " + ITEM_COLS + " FROM NAV_ITEM "
                + (includeDeleted ? "" : "WHERE DELETED = 0 ")
                + "ORDER BY SORT_NO, ID";
        return jdbc.query(sql, this::mapItem);
    }

    public void insertItem(Item it) {
        Timestamp now = new Timestamp(System.currentTimeMillis());
        jdbc.update("INSERT INTO NAV_ITEM (CATEGORY_ID, NAME, LINK_URL, REMARK, ICON_TEXT, ICON_COLOR, SORT_NO, CLICK_COUNT, DELETED, CREATED_AT, UPDATED_AT) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, 0, 0, ?, ?)",
                it.getCategoryId(), it.getName(), it.getUrl(), it.getRemark(),
                it.getIconText(), it.getIconColor(), it.getSortNo(), now, now);
    }

    public void updateItem(long id, Item it) {
        jdbc.update("UPDATE NAV_ITEM SET CATEGORY_ID = ?, NAME = ?, LINK_URL = ?, REMARK = ?, ICON_TEXT = ?, ICON_COLOR = ?, UPDATED_AT = ? WHERE ID = ?",
                it.getCategoryId(), it.getName(), it.getUrl(), it.getRemark(),
                it.getIconText(), it.getIconColor(),
                new Timestamp(System.currentTimeMillis()), id);
    }

    public void softDeleteItem(long id) {
        jdbc.update("UPDATE NAV_ITEM SET DELETED = 1, UPDATED_AT = ? WHERE ID = ?",
                new Timestamp(System.currentTimeMillis()), id);
    }

    public void restoreItem(long id) {
        jdbc.update("UPDATE NAV_ITEM SET DELETED = 0, UPDATED_AT = ? WHERE ID = ?",
                new Timestamp(System.currentTimeMillis()), id);
    }

    public void purgeItem(long id) {
        jdbc.update("DELETE FROM NAV_ITEM WHERE ID = ?", id);
    }

    public void addClick(long id) {
        jdbc.update("UPDATE NAV_ITEM SET CLICK_COUNT = CLICK_COUNT + 1 WHERE ID = ?", id);
    }

    public int maxItemSortInCategory(Long categoryId) {
        Integer v;
        if (categoryId == null) {
            v = jdbc.queryForObject("SELECT MAX(SORT_NO) FROM NAV_ITEM WHERE CATEGORY_ID IS NULL", Integer.class);
        } else {
            v = jdbc.queryForObject("SELECT MAX(SORT_NO) FROM NAV_ITEM WHERE CATEGORY_ID = ?", Integer.class, categoryId);
        }
        return v == null ? 0 : v;
    }

    public void updateItemSort(long id, int sortNo) {
        jdbc.update("UPDATE NAV_ITEM SET SORT_NO = ? WHERE ID = ?", sortNo, id);
    }

    public Item findItem(long id) {
        List<Item> l = jdbc.query("SELECT " + ITEM_COLS + " FROM NAV_ITEM WHERE ID = ?", this::mapItem, id);
        return l.isEmpty() ? null : l.get(0);
    }

    // ---------------- 审计 ----------------

    public void audit(String act, String targetType, Long targetId, String detail, String operator) {
        jdbc.update("INSERT INTO NAV_AUDIT (ACT, TARGET_TYPE, TARGET_ID, DETAIL_TEXT, OP_USER, CREATED_AT) VALUES (?, ?, ?, ?, ?, ?)",
                act, targetType, targetId, detail, operator,
                new Timestamp(System.currentTimeMillis()));
    }

    public List<java.util.Map<String, Object>> listAudit(int limit) {
        String sql = "SELECT ACT, TARGET_TYPE, TARGET_ID, DETAIL_TEXT, OP_USER, CREATED_AT FROM NAV_AUDIT ORDER BY ID DESC";
        List<java.util.Map<String, Object>> all = jdbc.query(sql, (rs, i) -> {
            java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("action", rs.getString("ACT"));
            m.put("targetType", rs.getString("TARGET_TYPE"));
            m.put("targetId", rs.getLong("TARGET_ID"));
            m.put("detail", rs.getString("DETAIL_TEXT"));
            m.put("operator", rs.getString("OP_USER"));
            m.put("createdAt", ts(rs.getTimestamp("CREATED_AT")));
            return m;
        });
        return all.size() > limit ? all.subList(0, limit) : all;
    }

    public int countAudit(String where, java.util.List<Object> args) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM NAV_AUDIT " + where, Integer.class, args.toArray());
        return n == null ? 0 : n;
    }

    public java.util.List<java.util.Map<String, Object>> listAuditPage(String where, java.util.List<Object> args, int offset, int size) {
        String sql = "SELECT A.ACT, A.TARGET_TYPE, A.TARGET_ID, A.DETAIL_TEXT, A.OP_USER, A.CREATED_AT, U.NAME AS OP_NAME FROM ("
                + " SELECT t.*, ROWNUM AS RN FROM ("
                + "  SELECT ACT, TARGET_TYPE, TARGET_ID, DETAIL_TEXT, OP_USER, CREATED_AT, ID FROM NAV_AUDIT"
                + where + " ORDER BY ID DESC"
                + " ) t WHERE ROWNUM <= ?"
                + ") A LEFT JOIN NAV_USER U ON U.USERNAME = A.OP_USER WHERE A.RN > ?";
        java.util.List<Object> a = new java.util.ArrayList<>(args);
        a.add(offset + size);
        a.add(offset);
        return jdbc.query(sql, (rs, i) -> {
            java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("action", rs.getString("ACT"));
            m.put("targetType", rs.getString("TARGET_TYPE"));
            m.put("targetId", rs.getLong("TARGET_ID"));
            m.put("detail", rs.getString("DETAIL_TEXT"));
            m.put("operator", rs.getString("OP_USER"));
            String opName = rs.getString("OP_NAME");
            m.put("operatorName", (opName == null || opName.trim().isEmpty()) ? null : opName.trim());
            m.put("createdAt", ts(rs.getTimestamp("CREATED_AT")));
            return m;
        }, a.toArray());
    }
}
