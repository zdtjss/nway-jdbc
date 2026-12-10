package com.nway.spring.jdbc;

import org.h2.jdbcx.JdbcDataSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import javax.sql.DataSource;
import java.util.UUID;

/**
 * 每个测试上下文使用独立的 H2 内存库，并初始化统一表结构与种子数据。
 */
public final class H2TestDataSource {

    private H2TestDataSource() {
    }

    public static DataSource create() {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:nway_" + UUID.randomUUID().toString().replace("-", "")
                + ";MODE=MySQL;DB_CLOSE_DELAY=-1;NON_KEYWORDS=USER");
        dataSource.setUser("sa");

        ResourceDatabasePopulator populator = new ResourceDatabasePopulator(
                new ClassPathResource("schema-h2.sql"),
                new ClassPathResource("data-h2.sql"));
        populator.execute(dataSource);
        return dataSource;
    }
}
