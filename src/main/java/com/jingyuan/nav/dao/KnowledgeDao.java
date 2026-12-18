package com.jingyuan.nav.dao;

import com.jingyuan.nav.model.Knowledge;
import com.jingyuan.nav.model.KnowledgeDoc;
import com.jingyuan.nav.model.KnowledgeImg;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.text.SimpleDateFormat;
import java.util.List;

@Repository
public class KnowledgeDao {

    private final JdbcTemplate jdbc;

    public KnowledgeDao(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final SimpleDateFormat FMT = new SimpleDateFormat("yyyy-MM-dd HH:mm");

    private static String ts(Timestamp t) {
        return t == null ? null : FMT.format(t);
    }

    private static String summary(String content) {
        if (content == null) {
            return "";
        }
        // 富文本 HTML → 纯文本摘要
        String s = content
                .replaceAll("<[^>]*>", " ")
                .replace("&nbsp;", " ")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&amp;", "&")
                .replaceAll("\\s+", " ")
                .trim();
        return s.length() > 110 ? s.substring(0, 110) + "…" : s;
    }

    public List<Knowledge> list() {
        return jdbc.query("SELECT k.ID, k.TITLE, k.CONTENT, k.REMARK, k.LIKE_COUNT, k.OP_USER, k.CREATED_AT, k.UPDATED_AT,"
                        + " (SELECT COUNT(*) FROM NAV_KNOWLEDGE_DOC d WHERE d.KNOWLEDGE_ID = k.ID) AS DOC_CNT,"
                        + " (SELECT COUNT(*) FROM NAV_KNOWLEDGE_IMG i WHERE i.KNOWLEDGE_ID = k.ID) AS IMG_CNT"
                        + " FROM NAV_KNOWLEDGE k WHERE k.DELETED = 0 ORDER BY k.CREATED_AT DESC, k.ID DESC",
                (rs, i) -> {
                    Knowledge k = new Knowledge();
                    k.id = rs.getLong("ID");
                    k.title = rs.getString("TITLE");
                    k.content = summary(rs.getString("CONTENT"));
                    k.remark = rs.getString("REMARK");
                    k.likeCount = rs.getInt("LIKE_COUNT");
                    k.opUser = rs.getString("OP_USER");
                    k.createdAt = ts(rs.getTimestamp("CREATED_AT"));
                    k.updatedAt = ts(rs.getTimestamp("UPDATED_AT"));
                    k.docCount = rs.getInt("DOC_CNT");
                    k.imgCount = rs.getInt("IMG_CNT");
                    return k;
                });
    }

    public Knowledge get(long id) {
        List<Knowledge> l = jdbc.query("SELECT ID, TITLE, CONTENT, REMARK, LIKE_COUNT, OP_USER, CREATED_AT, UPDATED_AT"
                        + " FROM NAV_KNOWLEDGE WHERE ID = ? AND DELETED = 0",
                (rs, i) -> {
                    Knowledge k = new Knowledge();
                    k.id = rs.getLong("ID");
                    k.title = rs.getString("TITLE");
                    k.content = rs.getString("CONTENT");
                    k.remark = rs.getString("REMARK");
                    k.likeCount = rs.getInt("LIKE_COUNT");
                    k.opUser = rs.getString("OP_USER");
                    k.createdAt = ts(rs.getTimestamp("CREATED_AT"));
                    k.updatedAt = ts(rs.getTimestamp("UPDATED_AT"));
                    return k;
                }, id);
        if (l.isEmpty()) {
            return null;
        }
        Knowledge k = l.get(0);
        k.docs = listDocs(id);
        k.imgs = listImgs(id);
        return k;
    }

    public void insert(Knowledge k) {
        Timestamp now = new Timestamp(System.currentTimeMillis());
        jdbc.update("INSERT INTO NAV_KNOWLEDGE (TITLE, CONTENT, REMARK, LIKE_COUNT, OP_USER, CREATED_AT, UPDATED_AT, DELETED)"
                        + " VALUES (?,?,?,0,?,?,?,0)",
                k.title, k.content, k.remark, k.opUser, now, now);
    }

    public void update(long id, Knowledge k) {
        jdbc.update("UPDATE NAV_KNOWLEDGE SET TITLE=?, CONTENT=?, REMARK=?, OP_USER=?, UPDATED_AT=? WHERE ID=?",
                k.title, k.content, k.remark, k.opUser,
                new Timestamp(System.currentTimeMillis()), id);
    }

    public void delete(long id) {
        jdbc.update("UPDATE NAV_KNOWLEDGE SET DELETED=1, UPDATED_AT=? WHERE ID=?",
                new Timestamp(System.currentTimeMillis()), id);
    }

    public void touch(long id) {
        jdbc.update("UPDATE NAV_KNOWLEDGE SET UPDATED_AT=? WHERE ID=?",
                new Timestamp(System.currentTimeMillis()), id);
    }

    public void incrLike(long id) {
        jdbc.update("UPDATE NAV_KNOWLEDGE SET LIKE_COUNT = LIKE_COUNT + 1 WHERE ID = ?", id);
    }

    public void incrDownload(long id) {
        jdbc.update("UPDATE NAV_KNOWLEDGE_DOC SET DOWNLOAD_COUNT = DOWNLOAD_COUNT + 1 WHERE ID = ?", id);
    }

    // ---------------- 附件 ----------------

    public List<KnowledgeDoc> listDocs(long kid) {
        return jdbc.query("SELECT ID, KNOWLEDGE_ID, NAME, FILE_KEY, FILE_SIZE, CONTENT_TYPE, SHA256, DOWNLOAD_COUNT, CREATED_AT"
                        + " FROM NAV_KNOWLEDGE_DOC WHERE KNOWLEDGE_ID = ? ORDER BY ID",
                (rs, i) -> {
                    KnowledgeDoc d = new KnowledgeDoc();
                    d.id = rs.getLong("ID");
                    d.knowledgeId = rs.getLong("KNOWLEDGE_ID");
                    d.name = rs.getString("NAME");
                    d.fileKey = rs.getString("FILE_KEY");
                    d.fileSize = rs.getLong("FILE_SIZE");
                    d.contentType = rs.getString("CONTENT_TYPE");
                    d.sha256 = rs.getString("SHA256");
                    d.downloadCount = rs.getInt("DOWNLOAD_COUNT");
                    d.createdAt = ts(rs.getTimestamp("CREATED_AT"));
                    return d;
                }, kid);
    }

    public KnowledgeDoc findDoc(long id) {
        List<KnowledgeDoc> l = jdbc.query("SELECT ID, KNOWLEDGE_ID, NAME, FILE_KEY, FILE_SIZE, CONTENT_TYPE, SHA256, DOWNLOAD_COUNT, CREATED_AT"
                        + " FROM NAV_KNOWLEDGE_DOC WHERE ID = ?",
                (rs, i) -> {
                    KnowledgeDoc d = new KnowledgeDoc();
                    d.id = rs.getLong("ID");
                    d.knowledgeId = rs.getLong("KNOWLEDGE_ID");
                    d.name = rs.getString("NAME");
                    d.fileKey = rs.getString("FILE_KEY");
                    d.fileSize = rs.getLong("FILE_SIZE");
                    d.contentType = rs.getString("CONTENT_TYPE");
                    d.sha256 = rs.getString("SHA256");
                    d.downloadCount = rs.getInt("DOWNLOAD_COUNT");
                    d.createdAt = ts(rs.getTimestamp("CREATED_AT"));
                    return d;
                }, id);
        return l.isEmpty() ? null : l.get(0);
    }

    public void insertDoc(KnowledgeDoc d) {
        jdbc.update("INSERT INTO NAV_KNOWLEDGE_DOC (KNOWLEDGE_ID, NAME, FILE_KEY, FILE_SIZE, CONTENT_TYPE, SHA256, DOWNLOAD_COUNT, CREATED_AT)"
                        + " VALUES (?,?,?,?,?,?,0,?)",
                d.knowledgeId, d.name, d.fileKey, d.fileSize, d.contentType, d.sha256,
                new Timestamp(System.currentTimeMillis()));
    }

    public void deleteDoc(long id) {
        jdbc.update("DELETE FROM NAV_KNOWLEDGE_DOC WHERE ID = ?", id);
    }

    public List<KnowledgeImg> listImgs(long kid) {
        return jdbc.query("SELECT ID, KNOWLEDGE_ID, NAME, FILE_KEY, FILE_SIZE, CONTENT_TYPE, SORT_NO, CREATED_AT"
                        + " FROM NAV_KNOWLEDGE_IMG WHERE KNOWLEDGE_ID = ? ORDER BY SORT_NO, ID",
                (rs, i) -> {
                    KnowledgeImg m = new KnowledgeImg();
                    m.id = rs.getLong("ID");
                    m.knowledgeId = rs.getLong("KNOWLEDGE_ID");
                    m.name = rs.getString("NAME");
                    m.fileKey = rs.getString("FILE_KEY");
                    m.fileSize = rs.getLong("FILE_SIZE");
                    m.contentType = rs.getString("CONTENT_TYPE");
                    m.sortNo = rs.getInt("SORT_NO");
                    m.createdAt = ts(rs.getTimestamp("CREATED_AT"));
                    return m;
                }, kid);
    }

    public KnowledgeImg findImg(long id) {
        List<KnowledgeImg> l = jdbc.query("SELECT ID, KNOWLEDGE_ID, NAME, FILE_KEY, FILE_SIZE, CONTENT_TYPE, SORT_NO, CREATED_AT"
                        + " FROM NAV_KNOWLEDGE_IMG WHERE ID = ?",
                (rs, i) -> {
                    KnowledgeImg m = new KnowledgeImg();
                    m.id = rs.getLong("ID");
                    m.knowledgeId = rs.getLong("KNOWLEDGE_ID");
                    m.name = rs.getString("NAME");
                    m.fileKey = rs.getString("FILE_KEY");
                    m.fileSize = rs.getLong("FILE_SIZE");
                    m.contentType = rs.getString("CONTENT_TYPE");
                    m.sortNo = rs.getInt("SORT_NO");
                    m.createdAt = ts(rs.getTimestamp("CREATED_AT"));
                    return m;
                }, id);
        return l.isEmpty() ? null : l.get(0);
    }

    public void insertImg(KnowledgeImg m) {
        Integer max = jdbc.queryForObject("SELECT MAX(SORT_NO) FROM NAV_KNOWLEDGE_IMG WHERE KNOWLEDGE_ID = ?",
                Integer.class, m.knowledgeId);
        int sort = (max == null ? 0 : max) + 10;
        jdbc.update("INSERT INTO NAV_KNOWLEDGE_IMG (KNOWLEDGE_ID, NAME, FILE_KEY, FILE_SIZE, CONTENT_TYPE, SORT_NO, CREATED_AT)"
                        + " VALUES (?,?,?,?,?,?,?)",
                m.knowledgeId, m.name, m.fileKey, m.fileSize, m.contentType, sort,
                new Timestamp(System.currentTimeMillis()));
    }

    public void deleteImg(long id) {
        jdbc.update("DELETE FROM NAV_KNOWLEDGE_IMG WHERE ID = ?", id);
    }

    public long findImgIdByKey(String fileKey) {
        Long id = jdbc.queryForObject("SELECT ID FROM NAV_KNOWLEDGE_IMG WHERE FILE_KEY = ?", Long.class, fileKey);
        return id == null ? 0L : id;
    }
}
