package com.jingyuan.nav.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 启动时自动建表（达梦 DM8）。
 * 逐表检测，已存在则跳过，不覆盖任何数据。
 */
@Component
public class SchemaInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SchemaInitializer.class);

    private final JdbcTemplate jdbc;

    public SchemaInitializer(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        ensure("NAV_CATEGORY", "CREATE TABLE NAV_CATEGORY ("
                + " ID BIGINT IDENTITY(1,1) NOT NULL,"
                + " NAME VARCHAR(128) NOT NULL,"
                + " SORT_NO INT DEFAULT 0,"
                + " CREATED_AT TIMESTAMP,"
                + " PRIMARY KEY (ID))");

        ensure("NAV_ITEM", "CREATE TABLE NAV_ITEM ("
                + " ID BIGINT IDENTITY(1,1) NOT NULL,"
                + " CATEGORY_ID BIGINT,"
                + " NAME VARCHAR(192) NOT NULL,"
                + " LINK_URL VARCHAR(2048) NOT NULL,"
                + " REMARK VARCHAR(1600),"
                + " ICON_TEXT VARCHAR(8),"
                + " ICON_COLOR VARCHAR(16),"
                + " SORT_NO INT DEFAULT 0,"
                + " CLICK_COUNT INT DEFAULT 0,"
                + " DELETED SMALLINT DEFAULT 0,"
                + " CREATED_AT TIMESTAMP,"
                + " UPDATED_AT TIMESTAMP,"
                + " PRIMARY KEY (ID))");

        ensure("NAV_AUDIT", "CREATE TABLE NAV_AUDIT ("
                + " ID BIGINT IDENTITY(1,1) NOT NULL,"
                + " ACT VARCHAR(32),"
                + " TARGET_TYPE VARCHAR(16),"
                + " TARGET_ID BIGINT,"
                + " DETAIL_TEXT VARCHAR(2000),"
                + " OP_USER VARCHAR(64),"
                + " CREATED_AT TIMESTAMP,"
                + " PRIMARY KEY (ID))");

        ensure("NAV_PROJECT", "CREATE TABLE NAV_PROJECT ("
                + " ID BIGINT IDENTITY(1,1) NOT NULL,"
                + " NAME VARCHAR(192) NOT NULL,"
                + " GIT_URL VARCHAR(2048),"
                + " SUMMARY VARCHAR(1600),"
                + " STATUS VARCHAR(32),"
                + " SORT_NO INT DEFAULT 0,"
                + " CREATED_AT TIMESTAMP,"
                + " UPDATED_AT TIMESTAMP,"
                + " DELETED SMALLINT DEFAULT 0,"
                + " PRIMARY KEY (ID))");

        ensure("NAV_PROJECT_NOTE", "CREATE TABLE NAV_PROJECT_NOTE ("
                + " ID BIGINT IDENTITY(1,1) NOT NULL,"
                + " PROJECT_ID BIGINT NOT NULL,"
                + " TITLE VARCHAR(256) NOT NULL,"
                + " CONTENT CLOB,"
                + " SORT_NO INT DEFAULT 0,"
                + " CREATED_AT TIMESTAMP,"
                + " UPDATED_AT TIMESTAMP,"
                + " DELETED SMALLINT DEFAULT 0,"
                + " PRIMARY KEY (ID))");

        ensure("NAV_PROJECT_DOC", "CREATE TABLE NAV_PROJECT_DOC ("
                + " ID BIGINT IDENTITY(1,1) NOT NULL,"
                + " PROJECT_ID BIGINT NOT NULL,"
                + " NAME VARCHAR(512) NOT NULL,"
                + " CATEGORY VARCHAR(128),"
                + " FILE_KEY VARCHAR(128) NOT NULL,"
                + " FILE_SIZE BIGINT,"
                + " CONTENT_TYPE VARCHAR(128),"
                + " SHA256 VARCHAR(64),"
                + " REMARK VARCHAR(1600),"
                + " UPLOADED_BY VARCHAR(64),"
                + " UPLOADED_AT TIMESTAMP,"
                + " DELETED SMALLINT DEFAULT 0,"
                + " PRIMARY KEY (ID))");

        ensure("NAV_DOC_CATEGORY", "CREATE TABLE NAV_DOC_CATEGORY ("
                + " ID BIGINT IDENTITY(1,1) NOT NULL,"
                + " PROJECT_ID BIGINT NOT NULL,"
                + " NAME VARCHAR(128) NOT NULL,"
                + " SORT_NO INT DEFAULT 0,"
                + " CREATED_AT TIMESTAMP,"
                + " PRIMARY KEY (ID))");

        ensure("NAV_CONTACT", "CREATE TABLE NAV_CONTACT ("
                + " ID BIGINT IDENTITY(1,1) NOT NULL,"
                + " PROJECT_ID BIGINT,"
                + " PROJECT_NAME VARCHAR(192),"
                + " NAME VARCHAR(64) NOT NULL,"
                + " PHONE VARCHAR(32) NOT NULL,"
                + " REMARK VARCHAR(512),"
                + " CREATED_BY VARCHAR(64),"
                + " CREATED_AT TIMESTAMP,"
                + " PRIMARY KEY (ID))");

        ensure("NAV_MISC", "CREATE TABLE NAV_MISC ("
                + " ID BIGINT IDENTITY(1,1) NOT NULL,"
                + " TITLE VARCHAR(256) NOT NULL,"
                + " CATEGORY VARCHAR(128),"
                + " CONTENT CLOB,"
                + " SORT_NO INT DEFAULT 0,"
                + " UPDATED_BY VARCHAR(64),"
                + " CREATED_AT TIMESTAMP,"
                + " UPDATED_AT TIMESTAMP,"
                + " DELETED SMALLINT DEFAULT 0,"
                + " PRIMARY KEY (ID))");

        ensure("NAV_MISC_CATEGORY", "CREATE TABLE NAV_MISC_CATEGORY ("
                + " ID BIGINT IDENTITY(1,1) NOT NULL,"
                + " NAME VARCHAR(96) NOT NULL,"
                + " SORT_NO INT DEFAULT 0,"
                + " CREATED_AT TIMESTAMP,"
                + " PRIMARY KEY (ID))");

        ensure("NAV_USER", "CREATE TABLE NAV_USER ("
                + " ID BIGINT IDENTITY(1,1) NOT NULL,"
                + " USERNAME VARCHAR(128) NOT NULL,"
                + " NAME VARCHAR(128),"
                + " PASSWORD VARCHAR(160) NOT NULL,"
                + " CREATED_AT TIMESTAMP,"
                + " PRIMARY KEY (ID))");

        ensure("NAV_MISC_IMG", "CREATE TABLE NAV_MISC_IMG ("
                + " ID BIGINT IDENTITY(1,1) NOT NULL,"
                + " NAME VARCHAR(512) NOT NULL,"
                + " FILE_KEY VARCHAR(128) NOT NULL,"
                + " FILE_SIZE BIGINT,"
                + " CONTENT_TYPE VARCHAR(200),"
                + " CREATED_AT TIMESTAMP,"
                + " PRIMARY KEY (ID))");

        ensure("NAV_KNOWLEDGE", "CREATE TABLE NAV_KNOWLEDGE ("
                + " ID BIGINT IDENTITY(1,1) NOT NULL,"
                + " TITLE VARCHAR(256) NOT NULL,"
                + " CONTENT CLOB,"
                + " REMARK VARCHAR(1200),"
                + " LIKE_COUNT INT DEFAULT 0,"
                + " OP_USER VARCHAR(64),"
                + " CREATED_AT TIMESTAMP,"
                + " UPDATED_AT TIMESTAMP,"
                + " DELETED SMALLINT DEFAULT 0,"
                + " PRIMARY KEY (ID))");

        ensure("NAV_KNOWLEDGE_DOC", "CREATE TABLE NAV_KNOWLEDGE_DOC ("
                + " ID BIGINT IDENTITY(1,1) NOT NULL,"
                + " KNOWLEDGE_ID BIGINT NOT NULL,"
                + " NAME VARCHAR(512) NOT NULL,"
                + " FILE_KEY VARCHAR(128) NOT NULL,"
                + " FILE_SIZE BIGINT,"
                + " CONTENT_TYPE VARCHAR(200),"
                + " SHA256 VARCHAR(80),"
                + " DOWNLOAD_COUNT INT DEFAULT 0,"
                + " CREATED_AT TIMESTAMP,"
                + " PRIMARY KEY (ID))");

        ensure("NAV_KNOWLEDGE_IMG", "CREATE TABLE NAV_KNOWLEDGE_IMG ("
                + " ID BIGINT IDENTITY(1,1) NOT NULL,"
                + " KNOWLEDGE_ID BIGINT NOT NULL,"
                + " NAME VARCHAR(512) NOT NULL,"
                + " FILE_KEY VARCHAR(128) NOT NULL,"
                + " FILE_SIZE BIGINT,"
                + " CONTENT_TYPE VARCHAR(200),"
                + " SORT_NO INT DEFAULT 0,"
                + " CREATED_AT TIMESTAMP,"
                + " PRIMARY KEY (ID))");

        // 公共信息改富文本后正文变长，老库尝试扩容（已够大时会报错，忽略）
        try {
            jdbc.execute("ALTER TABLE NAV_MISC MODIFY CONTENT CLOB");
        } catch (Exception e) {
            log.debug("NAV_MISC.CONTENT 扩容跳过: {}", e.getMessage());
        }
        try {
            jdbc.execute("ALTER TABLE NAV_KNOWLEDGE MODIFY CONTENT CLOB");
        } catch (Exception e) {
            log.debug("NAV_KNOWLEDGE.CONTENT 扩容跳过: {}", e.getMessage());
        }
        try {
            jdbc.execute("ALTER TABLE NAV_USER ADD NAME VARCHAR(128)");
        } catch (Exception e) {
            log.debug("NAV_USER.NAME 扩容跳过: {}", e.getMessage());
        }
        try {
            jdbc.execute("ALTER TABLE NAV_USER RENAME COLUMN PASSWORD_HASH TO PASSWORD");
        } catch (Exception e) {
            log.debug("NAV_USER 列改名为 PASSWORD 跳过: {}", e.getMessage());
        }

        if (isEmpty("NAV_CATEGORY")) {
            insertCategory("常用系统", 10);
            insertCategory("办公工具", 20);
            log.info("已创建默认分类");
        }
        if (isEmpty("NAV_MISC")) {
            insertMisc("公司公告", "公告", "欢迎使用 **易办公**。\n\n- 办公导航：常用系统入口\n- 项目：项目资料归档与对接人登记\n- 杂项：公司公告、运维信息、基础设施说明\n\n> 登录后可以编辑本页内容。");
            log.info("已创建示例杂项文档");
        }
        log.info("NAV_ 表初始化完成");
    }

    private void ensure(String table, String ddl) {
        if (exists(table)) {
            return;
        }
        try {
            jdbc.execute(ddl);
            log.info("建表成功: {}", table);
        } catch (Exception e) {
            log.warn("建表失败 {}: {}", table, e.getMessage());
        }
    }

    /**
     * 按「当前 schema」判断表是否存在：直接查一次，失败即不存在。
     * 注意不要用 USER_TABLES —— 达梦里它返回登录用户（SYSDBA）名下的表，不看当前 schema，
     * 会把别的 schema 里的同名旧表误判为已存在。
     */
    private boolean exists(String table) {
        try {
            jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean isEmpty(String table) {
        try {
            Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
            return n == null || n == 0;
        } catch (Exception e) {
            return true;
        }
    }

    private void insertCategory(String name, int sort) {
        jdbc.update("INSERT INTO NAV_CATEGORY (NAME, SORT_NO, CREATED_AT) VALUES (?,?,?)",
                name, sort, new java.sql.Timestamp(System.currentTimeMillis()));
    }

    private void insertMisc(String title, String category, String content) {
        java.sql.Timestamp now = new java.sql.Timestamp(System.currentTimeMillis());
        jdbc.update("INSERT INTO NAV_MISC (TITLE, CATEGORY, CONTENT, SORT_NO, UPDATED_BY, CREATED_AT, UPDATED_AT, DELETED) "
                        + "VALUES (?,?,?,?,?,?,?,0)",
                title, category, content, 10, "system", now, now);
    }
}
