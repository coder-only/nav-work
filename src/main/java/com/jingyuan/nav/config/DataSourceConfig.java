package com.jingyuan.nav.config;

import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.regex.Pattern;

/**
 * 数据源：启动时先确保配置的 schema（spring.datasource.schema）存在，再让连接池的默认模式指向它。
 * 不用 hikari 的 schema 属性单独建连 —— schema 不存在会在建立连接时就报错，轮不到业务代码 catch。
 */
@Configuration
public class DataSourceConfig {

    private static final Logger log = LoggerFactory.getLogger(DataSourceConfig.class);
    private static final Pattern SCHEMA_RE = Pattern.compile("^[A-Za-z0-9_]+$");

    /** 表所在模式（schema），配在 spring.datasource.schema（达梦里即模式）；留空 = 不切模式 */
    @Value("${spring.datasource.schema:NAV}")
    private String schema;

    @Bean
    @ConfigurationProperties("spring.datasource.hikari")
    public DataSource dataSource(DataSourceProperties props) {
        String sc = schema == null ? "" : schema.trim();
        if (!sc.isEmpty()) {
            if (!SCHEMA_RE.matcher(sc).matches()) {
                throw new IllegalStateException("spring.datasource.schema 只能包含字母、数字、下划线: " + sc);
            }
            ensureSchema(props, sc);
        }
        HikariDataSource ds = props.initializeDataSourceBuilder().type(HikariDataSource.class).build();
        if (!sc.isEmpty()) {
            ds.setSchema(sc);
        }
        return ds;
    }

    /** 用一条普通连接确保模式存在：已存在或没权限就忽略，不影响启动 */
    private void ensureSchema(DataSourceProperties props, String sc) {
        if (props.getUrl() == null || props.getUsername() == null) {
            return;
        }
        try (Connection c = DriverManager.getConnection(props.getUrl(), props.getUsername(), props.getPassword());
             Statement st = c.createStatement()) {
            st.execute("CREATE SCHEMA " + sc + " AUTHORIZATION " + props.getUsername());
            log.info("已创建模式 {}", sc);
        } catch (Exception e) {
            log.debug("模式 {} 已存在或无法创建（忽略）: {}", sc, e.getMessage());
        }
    }
}
