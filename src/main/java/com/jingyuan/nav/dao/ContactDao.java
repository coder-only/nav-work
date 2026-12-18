package com.jingyuan.nav.dao;

import com.jingyuan.nav.model.Contact;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;

@Repository
public class ContactDao {

    private final JdbcTemplate jdbc;

    public ContactDao(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final SimpleDateFormat FMT = new SimpleDateFormat("yyyy-MM-dd HH:mm");

    public List<Contact> search(String q) {
        StringBuilder sql = new StringBuilder(
                "SELECT ID, PROJECT_ID, PROJECT_NAME, NAME, PHONE, REMARK, CREATED_BY, CREATED_AT FROM NAV_CONTACT ");
        List<Object> args = new ArrayList<>();
        if (q != null && !q.trim().isEmpty()) {
            String like = "%" + q.trim() + "%";
            sql.append("WHERE NAME LIKE ? OR PHONE LIKE ? OR PROJECT_NAME LIKE ? OR REMARK LIKE ? ");
            args.add(like);
            args.add(like);
            args.add(like);
            args.add(like);
        }
        sql.append("ORDER BY ID DESC");
        List<Contact> all = jdbc.query(sql.toString(), (rs, i) -> {
            Contact c = new Contact();
            c.id = rs.getLong("ID");
            long pid = rs.getLong("PROJECT_ID");
            c.projectId = rs.wasNull() ? null : pid;
            c.projectName = rs.getString("PROJECT_NAME");
            c.name = rs.getString("NAME");
            c.phone = rs.getString("PHONE");
            c.remark = rs.getString("REMARK");
            c.createdBy = rs.getString("CREATED_BY");
            Timestamp t = rs.getTimestamp("CREATED_AT");
            c.createdAt = t == null ? null : FMT.format(t);
            return c;
        }, args.toArray());
        return all.size() > 300 ? all.subList(0, 300) : all;
    }

    public void insert(Contact c) {
        jdbc.update("INSERT INTO NAV_CONTACT (PROJECT_ID, PROJECT_NAME, NAME, PHONE, REMARK, CREATED_BY, CREATED_AT) "
                        + "VALUES (?,?,?,?,?,?,?)",
                c.projectId, c.projectName, c.name, c.phone, c.remark, c.createdBy,
                new Timestamp(System.currentTimeMillis()));
    }

    public void delete(long id) {
        jdbc.update("DELETE FROM NAV_CONTACT WHERE ID = ?", id);
    }
}
