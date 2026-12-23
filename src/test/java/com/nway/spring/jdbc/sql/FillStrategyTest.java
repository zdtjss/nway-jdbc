package com.nway.spring.jdbc.sql;

import com.nway.spring.jdbc.H2TestDataSource;
import com.nway.spring.jdbc.SqlExecutor;
import com.nway.spring.jdbc.annotation.Column;
import com.nway.spring.jdbc.annotation.Table;
import com.nway.spring.jdbc.annotation.enums.ColumnType;
import com.nway.spring.jdbc.sql.fill.FillStrategy;
import com.nway.spring.jdbc.sql.fill.LocalDateTimeNow;
import com.nway.spring.jdbc.sql.fill.LocalDateTimeNowOnInsert;
import com.nway.spring.jdbc.sql.fill.NoneFillStrategy;
import com.nway.spring.jdbc.sql.fill.NumberIdStrategy;
import com.nway.spring.jdbc.sql.fill.StringIdStrategy;
import com.nway.spring.jdbc.sql.fill.UuidStrategy;
import com.nway.spring.jdbc.sql.permission.WhereCondition;
import lombok.Data;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.annotation.Rollback;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.time.LocalDateTime;


@Rollback
@Transactional
@SpringJUnitConfig(classes = com.nway.spring.jdbc.sql.FillStrategyTest.Config.class)
public class FillStrategyTest {

    @Autowired
    private SqlExecutor sqlExecutor;

    @Configuration
    @EnableTransactionManagement
    static class Config {

        @Bean("dataSource")
        public DataSource dataSource() {
            return H2TestDataSource.create();
        }

        @Bean
        public PlatformTransactionManager txManager(DataSource dataSource) {
            return new DataSourceTransactionManager(dataSource);
        }

        @Bean
        public SqlExecutor sqlExecutor(DataSource dataSource) {
            return new SqlExecutor(dataSource);
        }

    }

    @Test
    public void stringIdStrategyTest() {

        StringIdStrategy stringIdStrategy = new StringIdStrategy();

        Assertions.assertFalse(stringIdStrategy.isSupport(SqlType.DELETE));
        Assertions.assertFalse(stringIdStrategy.isSupport(SqlType.SELECT));
        Assertions.assertFalse(stringIdStrategy.isSupport(SqlType.UPDATE));
        Assertions.assertTrue(stringIdStrategy.isSupport(SqlType.INSERT));

        Object value = stringIdStrategy.getValue(SqlType.INSERT, null);
        Assertions.assertNotNull(value);

        value = stringIdStrategy.getValue(SqlType.INSERT, "");
        Assertions.assertNotNull(value);

        value = stringIdStrategy.getValue(SqlType.INSERT, FillStrategy.DEFAULT_NONE);
        Assertions.assertNotNull(value);

        value = stringIdStrategy.getValue(SqlType.INSERT, "abc");
        Assertions.assertEquals("abc", value);
    }


    @Test
    public void fillStrategiesApplyOnInsertSelectUpdateAndLogicDelete() {

        FillStrategyPojo pojo = new FillStrategyPojo();

        Assertions.assertEquals(1, sqlExecutor.insert(pojo));
        Assertions.assertNotNull(pojo.getId(), "插入时应生成主键");
        Assertions.assertNotNull(pojo.getWwInt(), "插入时应填充 w_int");

        Integer insertedValue = pojo.getWwInt();

        FillStrategyPojo queried = sqlExecutor.queryById(pojo.getId(), FillStrategyPojo.class);
        Assertions.assertNotNull(queried);
        Assertions.assertEquals(insertedValue + 10, queried.getWwInt(), "查询后应叠加 SELECT 填充值");

        Integer beforeUpdate = queried.getWwInt();
        Assertions.assertEquals(1, sqlExecutor.updateById(queried), "更新应命中 1 行");
        Assertions.assertEquals(beforeUpdate + 1, queried.getWwInt(), "UPDATE 填充值应回写到实体");
        Integer dbAfterUpdate = sqlExecutor.getJdbcTemplate().queryForObject(
                "select w_int from t_nway where pk_id = ?", Integer.class, pojo.getId());
        Assertions.assertEquals(queried.getWwInt(), dbAfterUpdate, "数据库中的值应与更新后的实体一致");

        FillStrategyPojo afterUpdate = sqlExecutor.queryById(pojo.getId(), FillStrategyPojo.class);
        Assertions.assertEquals(dbAfterUpdate + 10, afterUpdate.getWwInt());

        Assertions.assertEquals(1, sqlExecutor.deleteById(pojo.getId(), FillStrategyPojo.class), "逻辑删除应命中 1 行");
        Assertions.assertNull(sqlExecutor.queryById(pojo.getId(), FillStrategyPojo.class));

        FillStrategyPojo first = sqlExecutor.queryFirst(SQL.query(FillStrategyPojo.class));
        Assertions.assertNotNull(first, "种子数据中应存在可删除的记录");
        Assertions.assertEquals(1, sqlExecutor.deleteById(first.getId(), FillStrategyPojo.class));
        Assertions.assertNull(sqlExecutor.queryById(first.getId(), FillStrategyPojo.class));
    }


    @Data
    @Table("t_nway")
    public static class FillStrategyPojo {

        @Column(name = "pk_id", type = ColumnType.ID, fillStrategy = NumberIdStrategy.class)
        private Long id;

        @Column(name = "w_int", fillStrategy = TestFillStrategy.class)
        private Integer wwInt;

        @Column(fillStrategy = LogicFieldStrategy.class, permissionStrategy = LogicFieldStrategy.class)
        private Boolean delFlag;
    }

    @Test
    public void uuidTest() {
        UuidStrategy uuidStrategy = new UuidStrategy();
        String value = (String) uuidStrategy.getValue(SqlType.INSERT, FillStrategy.DEFAULT_NONE);
        Assertions.assertNotNull(value);
        Assertions.assertEquals(32, value.length());
        Assertions.assertFalse(value.contains("-"));
    }

    @Test
    public void localDateTimeNowFillsInsertAndAlwaysOverwritesOnUpdate() {

        LocalDateTimeNow strategy = new LocalDateTimeNow();

        Assertions.assertTrue(strategy.isSupport(SqlType.INSERT));
        Assertions.assertTrue(strategy.isSupport(SqlType.UPDATE));
        Assertions.assertFalse(strategy.isSupport(SqlType.SELECT));
        Assertions.assertFalse(strategy.isSupport(SqlType.DELETE));

        Assertions.assertNotNull(strategy.getValue(SqlType.INSERT, null));
        Assertions.assertNotNull(strategy.getValue(SqlType.INSERT, FillStrategy.DEFAULT_NONE));

        LocalDateTime existing = LocalDateTime.of(2020, 1, 1, 0, 0);
        Assertions.assertEquals(existing, strategy.getValue(SqlType.INSERT, existing));

        LocalDateTime updated = (LocalDateTime) strategy.getValue(SqlType.UPDATE, existing);
        Assertions.assertNotNull(updated);
        Assertions.assertTrue(updated.isAfter(existing));
    }

    @Test
    public void localDateTimeNowOnInsertOnlyFillsInsert() {

        LocalDateTimeNowOnInsert strategy = new LocalDateTimeNowOnInsert();

        Assertions.assertTrue(strategy.isSupport(SqlType.INSERT));
        Assertions.assertFalse(strategy.isSupport(SqlType.UPDATE));
        Assertions.assertFalse(strategy.isSupport(SqlType.SELECT));

        Assertions.assertNotNull(strategy.getValue(SqlType.INSERT, null));
        LocalDateTime existing = LocalDateTime.of(2020, 1, 1, 0, 0);
        Assertions.assertEquals(existing, strategy.getValue(SqlType.INSERT, existing));
    }

    @Test
    public void logicFieldIntStrategyUsesZeroForNormalAndOneForDelete() {

        LogicFieldIntStrategy strategy = new LogicFieldIntStrategy();

        Assertions.assertTrue(strategy.isSupport(SqlType.INSERT));
        Assertions.assertTrue(strategy.isSupport(SqlType.UPDATE));
        Assertions.assertTrue(strategy.isSupport(SqlType.DELETE));
        Assertions.assertFalse(strategy.isSupport(SqlType.SELECT));

        Assertions.assertEquals(0, strategy.getValue(SqlType.INSERT, null));
        Assertions.assertEquals(0, strategy.getValue(SqlType.UPDATE, FillStrategy.DEFAULT_NONE));
        Assertions.assertEquals(1, strategy.getValue(SqlType.DELETE, null));
        Assertions.assertEquals(5, strategy.getValue(SqlType.UPDATE, 5));

        WhereCondition condition = strategy.getSqlSegment(SqlType.SELECT, "del_flag");
        Assertions.assertEquals("del_flag = ? ", condition.getExpr());
        Assertions.assertEquals(0, condition.getValue());
    }

    @Test
    public void numberIdStrategyOnlyFillsInsertWhenIdMissing() {

        NumberIdStrategy strategy = new NumberIdStrategy();

        Assertions.assertTrue(strategy.isSupport(SqlType.INSERT));
        Assertions.assertFalse(strategy.isSupport(SqlType.UPDATE));
        Assertions.assertFalse(strategy.isSupport(SqlType.SELECT));
        Assertions.assertFalse(strategy.isSupport(SqlType.DELETE));

        Object generated = strategy.getValue(SqlType.INSERT, null);
        Assertions.assertTrue(generated instanceof Long);
        Assertions.assertTrue((Long) generated > 0);
        Assertions.assertEquals(123L, strategy.getValue(SqlType.INSERT, 123L));
    }

    @Test
    public void uuidStrategyOnlyFillsInsertAndKeepsExistingValue() {

        UuidStrategy strategy = new UuidStrategy();
        Assertions.assertTrue(strategy.isSupport(SqlType.INSERT));
        Assertions.assertFalse(strategy.isSupport(SqlType.UPDATE));
        Assertions.assertFalse(strategy.isSupport(SqlType.SELECT));
        Assertions.assertFalse(strategy.isSupport(SqlType.DELETE));

        Assertions.assertEquals("keep-me", strategy.getValue(SqlType.INSERT, "keep-me"));
        String generated = (String) strategy.getValue(SqlType.INSERT, "");
        Assertions.assertNotNull(generated);
        Assertions.assertEquals(32, generated.length());
        Assertions.assertFalse(generated.contains("-"));
        Assertions.assertNotNull(strategy.getValue(SqlType.INSERT, null));
    }

    @Test
    public void logicFieldStrategyBooleanValuesAndCondition() {

        LogicFieldStrategy strategy = new LogicFieldStrategy();
        Assertions.assertTrue(strategy.isSupport(SqlType.INSERT));
        Assertions.assertTrue(strategy.isSupport(SqlType.UPDATE));
        Assertions.assertTrue(strategy.isSupport(SqlType.DELETE));
        Assertions.assertFalse(strategy.isSupport(SqlType.SELECT));

        Assertions.assertEquals(Boolean.FALSE, strategy.getValue(SqlType.INSERT, null));
        Assertions.assertEquals(Boolean.FALSE, strategy.getValue(SqlType.UPDATE, FillStrategy.DEFAULT_NONE));
        Assertions.assertEquals(Boolean.TRUE, strategy.getValue(SqlType.DELETE, null));
        Assertions.assertEquals(Boolean.TRUE, strategy.getValue(SqlType.DELETE, FillStrategy.DEFAULT_NONE));
        Assertions.assertEquals(Boolean.TRUE, strategy.getValue(SqlType.UPDATE, Boolean.TRUE));

        WhereCondition condition = strategy.getSqlSegment(SqlType.SELECT, "del_flag");
        Assertions.assertEquals("del_flag = ? ", condition.getExpr());
        Assertions.assertEquals(Boolean.FALSE, condition.getValue());
    }

    @Test
    public void logicFieldIntStrategyDefaultsOnInsertAndUpdate() {

        LogicFieldIntStrategy strategy = new LogicFieldIntStrategy();
        Assertions.assertEquals(0, strategy.getValue(SqlType.INSERT, FillStrategy.DEFAULT_NONE));
        Assertions.assertEquals(0, strategy.getValue(SqlType.UPDATE, FillStrategy.DEFAULT_NONE));
        Assertions.assertEquals(1, strategy.getValue(SqlType.DELETE, FillStrategy.DEFAULT_NONE));
    }

    @Test
    public void noneFillStrategyNeverSupportsAndReturnsEmptyString() {

        NoneFillStrategy strategy = new NoneFillStrategy();
        for (SqlType sqlType : SqlType.values()) {
            Assertions.assertFalse(strategy.isSupport(sqlType));
        }
        Assertions.assertEquals("", strategy.getValue(SqlType.INSERT, null));
    }
}
