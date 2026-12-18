package com.jingyuan.nav.dao;

import com.jingyuan.nav.model.Project;
import com.jingyuan.nav.model.ProjectDoc;
import com.jingyuan.nav.model.ProjectNote;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Map;

@Repository
public class ProjectDao {

    private final JdbcTemplate jdbc;

    public ProjectDao(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final SimpleDateFormat FMT = new SimpleDateFormat("yyyy-MM-dd HH:mm");

    private static String ts(Timestamp t) {
        return t == null ? null : FMT.format(t);
    }

    private static final String PROJ_SELECT =
            "SELECT p.ID, p.NAME, p.GIT_URL, p.SUMMARY, p.STATUS, p.SORT_NO, p.CREATED_AT, p.UPDATED_AT, "
                    + "(SELECT COUNT(*) FROM NAV_PROJECT_DOC d WHERE d.PROJECT_ID = p.ID AND d.DELETED = 0) AS DOC_CNT, "
                    + "(SELECT COUNT(*) FROM NAV_PROJECT_NOTE n WHERE n.PROJECT_ID = p.ID AND n.DELETED = 0) AS NOTE_CNT, "
                    + "(SELECT MAX(d.UPLOADED_AT) FROM NAV_PROJECT_DOC d WHERE d.PROJECT_ID = p.ID AND d.DELETED = 0) AS LAST_DOC_AT "
                    + "FROM NAV_PROJECT p ";

    private Project mapProject(ResultSet rs, int i) throws SQLException {
        Project p = new Project();
        p.id = rs.getLong("ID");
        p.name = rs.getString("NAME");
        p.gitUrl = rs.getString("GIT_URL");
        p.summary = rs.getString("SUMMARY");
        p.status = rs.getString("STATUS");
        p.sortNo = rs.getInt("SORT_NO");
        p.createdAt = ts(rs.getTimestamp("CREATED_AT"));
        p.updatedAt = ts(rs.getTimestamp("UPDATED_AT"));
        p.docCount = rs.getInt("DOC_CNT");
        p.noteCount = rs.getInt("NOTE_CNT");
        p.lastDocAt = ts(rs.getTimestamp("LAST_DOC_AT"));
        return p;
    }

    public List<Project> listProjects() {
        return jdbc.query(PROJ_SELECT + "WHERE p.DELETED = 0 ORDER BY p.SORT_NO, p.ID", this::mapProject);
    }

    public Project getProject(long id) {
        List<Project> l = jdbc.query(PROJ_SELECT + "WHERE p.ID = ?", this::mapProject, id);
        return l.isEmpty() ? null : l.get(0);
    }

    public int maxSort() {
        Integer v = jdbc.queryForObject("SELECT MAX(SORT_NO) FROM NAV_PROJECT", Integer.class);
        return v == null ? 0 : v;
    }

    public void insertProject(Project p) {
        Timestamp now = new Timestamp(System.currentTimeMillis());
        jdbc.update("INSERT INTO NAV_PROJECT (NAME, GIT_URL, SUMMARY, STATUS, SORT_NO, CREATED_AT, UPDATED_AT, DELETED) "
                        + "VALUES (?,?,?,?,?,?,?,0)",
                p.name, p.gitUrl, p.summary, p.status, p.sortNo == null ? maxSort() + 10 : p.sortNo, now, now);
    }

    public void updateProject(long id, Project p) {
        jdbc.update("UPDATE NAV_PROJECT SET NAME=?, GIT_URL=?, SUMMARY=?, STATUS=?, UPDATED_AT=? WHERE ID=?",
                p.name, p.gitUrl, p.summary, p.status,
                new Timestamp(System.currentTimeMillis()), id);
    }

    public void softDeleteProject(long id) {
        jdbc.update("UPDATE NAV_PROJECT SET DELETED=1, UPDATED_AT=? WHERE ID=?",
                new Timestamp(System.currentTimeMillis()), id);
    }

    public void touchProject(long id) {
        jdbc.update("UPDATE NAV_PROJECT SET UPDATED_AT=? WHERE ID=?",
                new Timestamp(System.currentTimeMillis()), id);
    }

    // ---------------- 项目补充信息 ----------------

    public List<ProjectNote> listNotes(long projectId) {
        return jdbc.query("SELECT ID, PROJECT_ID, TITLE, CONTENT, SORT_NO, CREATED_AT, UPDATED_AT FROM NAV_PROJECT_NOTE "
                        + "WHERE PROJECT_ID = ? AND DELETED = 0 ORDER BY SORT_NO, ID",
                (rs, i) -> {
                    ProjectNote n = new ProjectNote();
                    n.id = rs.getLong("ID");
                    n.projectId = rs.getLong("PROJECT_ID");
                    n.title = rs.getString("TITLE");
                    n.content = rs.getString("CONTENT");
                    n.sortNo = rs.getInt("SORT_NO");
                    n.createdAt = ts(rs.getTimestamp("CREATED_AT"));
                    n.updatedAt = ts(rs.getTimestamp("UPDATED_AT"));
                    return n;
                }, projectId);
    }

    public ProjectNote findNote(long id) {
        List<ProjectNote> l = jdbc.query("SELECT ID, PROJECT_ID, TITLE, CONTENT, SORT_NO, CREATED_AT, UPDATED_AT FROM NAV_PROJECT_NOTE WHERE ID = ?",
                (rs, i) -> {
                    ProjectNote n = new ProjectNote();
                    n.id = rs.getLong("ID");
                    n.projectId = rs.getLong("PROJECT_ID");
                    n.title = rs.getString("TITLE");
                    n.content = rs.getString("CONTENT");
                    n.sortNo = rs.getInt("SORT_NO");
                    n.createdAt = ts(rs.getTimestamp("CREATED_AT"));
                    n.updatedAt = ts(rs.getTimestamp("UPDATED_AT"));
                    return n;
                }, id);
        return l.isEmpty() ? null : l.get(0);
    }

    public void insertNote(ProjectNote n) {
        Timestamp now = new Timestamp(System.currentTimeMillis());
        Integer max = jdbc.queryForObject("SELECT MAX(SORT_NO) FROM NAV_PROJECT_NOTE WHERE PROJECT_ID = ? AND DELETED = 0",
                Integer.class, n.projectId);
        int sort = (max == null ? 0 : max) + 10;
        jdbc.update("INSERT INTO NAV_PROJECT_NOTE (PROJECT_ID, TITLE, CONTENT, SORT_NO, CREATED_AT, UPDATED_AT, DELETED) "
                        + "VALUES (?,?,?,?,?,?,0)",
                n.projectId, n.title, n.content, sort, now, now);
    }

    public void updateNote(long id, String title, String content) {
        jdbc.update("UPDATE NAV_PROJECT_NOTE SET TITLE=?, CONTENT=?, UPDATED_AT=? WHERE ID=?",
                title, content, new Timestamp(System.currentTimeMillis()), id);
    }

    public void deleteNote(long id) {
        jdbc.update("UPDATE NAV_PROJECT_NOTE SET DELETED=1, UPDATED_AT=? WHERE ID=?",
                new Timestamp(System.currentTimeMillis()), id);
    }

    // ---------------- 项目文档 ----------------

    private static final String DOC_COLS =
            "ID, PROJECT_ID, NAME, CATEGORY, FILE_KEY, FILE_SIZE, CONTENT_TYPE, SHA256, REMARK, UPLOADED_BY, UPLOADED_AT";

    private ProjectDoc mapDoc(ResultSet rs, int i) throws SQLException {
        ProjectDoc d = new ProjectDoc();
        d.id = rs.getLong("ID");
        d.projectId = rs.getLong("PROJECT_ID");
        d.name = rs.getString("NAME");
        d.category = rs.getString("CATEGORY");
        d.fileKey = rs.getString("FILE_KEY");
        d.fileSize = rs.getLong("FILE_SIZE");
        d.contentType = rs.getString("CONTENT_TYPE");
        d.sha256 = rs.getString("SHA256");
        d.remark = rs.getString("REMARK");
        d.uploadedBy = rs.getString("UPLOADED_BY");
        d.uploadedAt = ts(rs.getTimestamp("UPLOADED_AT"));
        return d;
    }

    public List<ProjectDoc> listDocs(long projectId) {
        return jdbc.query("SELECT " + DOC_COLS + " FROM NAV_PROJECT_DOC WHERE PROJECT_ID = ? AND DELETED = 0 "
                        + "ORDER BY CATEGORY, UPLOADED_AT DESC, ID DESC",
                this::mapDoc, projectId);
    }

    public ProjectDoc findDoc(long id) {
        List<ProjectDoc> l = jdbc.query("SELECT " + DOC_COLS + " FROM NAV_PROJECT_DOC WHERE ID = ?", this::mapDoc, id);
        return l.isEmpty() ? null : l.get(0);
    }

    public void insertDoc(ProjectDoc d) {
        jdbc.update("INSERT INTO NAV_PROJECT_DOC (PROJECT_ID, NAME, CATEGORY, FILE_KEY, FILE_SIZE, CONTENT_TYPE, SHA256, REMARK, UPLOADED_BY, UPLOADED_AT, DELETED) "
                        + "VALUES (?,?,?,?,?,?,?,?,?,?,0)",
                d.projectId, d.name, d.category, d.fileKey, d.fileSize, d.contentType, d.sha256,
                d.remark, d.uploadedBy, new Timestamp(System.currentTimeMillis()));
    }

    public void updateDocMeta(long id, String category, String remark) {
        jdbc.update("UPDATE NAV_PROJECT_DOC SET CATEGORY=?, REMARK=? WHERE ID=?", category, remark, id);
    }

    public void deleteDoc(long id) {
        jdbc.update("UPDATE NAV_PROJECT_DOC SET DELETED=1 WHERE ID=?", id);
    }

    // ---------------- 文档分类（项目级） ----------------

    public static final String DEFAULT_DOC_CATEGORY = "默认分类";

    public java.util.List<java.util.Map<String, Object>> listDocCategories(long projectId) {
        return jdbc.query("SELECT ID, NAME FROM NAV_DOC_CATEGORY WHERE PROJECT_ID = ? ORDER BY SORT_NO, ID",
                (rs, i) -> {
                    java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
                    m.put("id", rs.getLong("ID"));
                    m.put("name", rs.getString("NAME"));
                    return m;
                }, projectId);
    }

    /** 项目没有分类时自动补一个默认分类 */
    public void ensureDefaultDocCategory(long projectId) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM NAV_DOC_CATEGORY WHERE PROJECT_ID = ?", Integer.class, projectId);
        if (n == null || n == 0) {
            insertDocCategory(projectId, DEFAULT_DOC_CATEGORY);
        }
    }

    public boolean docCategoryExists(long projectId, String name) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM NAV_DOC_CATEGORY WHERE PROJECT_ID = ? AND NAME = ?",
                Integer.class, projectId, name);
        return n != null && n > 0;
    }

    public void insertDocCategory(long projectId, String name) {
        Integer max = jdbc.queryForObject(
                "SELECT MAX(SORT_NO) FROM NAV_DOC_CATEGORY WHERE PROJECT_ID = ?", Integer.class, projectId);
        int sort = (max == null ? 0 : max) + 10;
        jdbc.update("INSERT INTO NAV_DOC_CATEGORY (PROJECT_ID, NAME, SORT_NO, CREATED_AT) VALUES (?,?,?,?)",
                projectId, name, sort, new Timestamp(System.currentTimeMillis()));
    }

    public java.util.Map<String, Object> findDocCategory(long id) {
        java.util.List<java.util.Map<String, Object>> l = jdbc.query(
                "SELECT ID, PROJECT_ID, NAME FROM NAV_DOC_CATEGORY WHERE ID = ?",
                (rs, i) -> {
                    java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
                    m.put("id", rs.getLong("ID"));
                    m.put("projectId", rs.getLong("PROJECT_ID"));
                    m.put("name", rs.getString("NAME"));
                    return m;
                }, id);
        return l.isEmpty() ? null : l.get(0);
    }

    public void renameDocCategory(long id, String name) {
        jdbc.update("UPDATE NAV_DOC_CATEGORY SET NAME = ? WHERE ID = ?", name, id);
    }

    /** 删除分类：该分类下的文档移到默认分类 */
    public void deleteDocCategory(Map<String, Object> cat) {
        long projectId = (Long) cat.get("projectId");
        String name = (String) cat.get("name");
        ensureDefaultDocCategory(projectId);
        jdbc.update("UPDATE NAV_PROJECT_DOC SET CATEGORY = ? WHERE PROJECT_ID = ? AND CATEGORY = ?",
                DEFAULT_DOC_CATEGORY, projectId, name);
        jdbc.update("DELETE FROM NAV_DOC_CATEGORY WHERE ID = ?", cat.get("id"));
    }

    /** 分类改名：同步改该分类下的文档 */
    public void renameDocCategoryAndDocs(Map<String, Object> cat, String newName) {
        long projectId = (Long) cat.get("projectId");
        String oldName = (String) cat.get("name");
        jdbc.update("UPDATE NAV_DOC_CATEGORY SET NAME = ? WHERE ID = ?", newName, cat.get("id"));
        jdbc.update("UPDATE NAV_PROJECT_DOC SET CATEGORY = ? WHERE PROJECT_ID = ? AND CATEGORY = ?",
                newName, projectId, oldName);
    }


    /** 把历史文档里出现过的分类名补进分类表，兼容升级前的老数据 */
    public void syncDocCategories(long projectId) {
        ensureDefaultDocCategory(projectId);
        java.util.List<String> existing = jdbc.queryForList(
                "SELECT NAME FROM NAV_DOC_CATEGORY WHERE PROJECT_ID = ?", String.class, projectId);
        java.util.List<String> used = jdbc.queryForList(
                "SELECT DISTINCT CATEGORY FROM NAV_PROJECT_DOC WHERE PROJECT_ID = ? AND DELETED = 0 AND CATEGORY IS NOT NULL",
                String.class, projectId);
        for (String c : used) {
            if (c == null) { continue; }
            String name = c.trim();
            if (name.isEmpty() || existing.contains(name)) { continue; }
            insertDocCategory(projectId, name);
            existing.add(name);
        }
    }

}
