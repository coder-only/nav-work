package com.jingyuan.nav.config;

import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;

/**
 * 数据源：启动时先确保 NAV 模式存在，再让连接池的默认模式指向它。
 * （不用 hikari 的 schema 配置单独建连，因为 schema 不存在会在建立连接时就报错，轮不到业务代码 catch）
 */
@Configuration
public class DataSourceConfig {

    private static final Logger log = LoggerFactory.getLogger(DataSourceConfig.class);
    private static final String SCHEMA = "NAV";

    @Bean
    @ConfigurationProperties("spring.datasource.hikari")
    public DataSource dataSource(DataSourceProperties props) {
        ensureSchema(props);
        HikariDataSource ds = props.initializeDataSourceBuilder().type(HikariDataSource.class).build();
        ds.setSchema(SCHEMA);
        return ds;
    }

    /** 用一条普通连接确保模式存在：已存在或没权限就忽略，不影响启动 */
    private void ensureSchema(DataSourceProperties props) {
        if (props.getUrl() == null || props.getUsername() == null) {
            return;
        }
        try (Connection c = DriverManager.getConnection(props.getUrl(), props.getUsername(), props.getPassword());
             Statement st = c.createStatement()) {
            st.execute("CREATE SCHEMA " + SCHEMA + " AUTHORIZATION " + props.getUsername());
            log.info("已创建模式 {}", SCHEMA);
        } catch (Exception e) {
            log.debug("模式 {} 已存在或无法创建（忽略）: {}", SCHEMA, e.getMessage());
        }
    }
}
