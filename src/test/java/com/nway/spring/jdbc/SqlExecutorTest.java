package com.nway.spring.jdbc;

import com.nway.spring.jdbc.annotation.Column;
import com.nway.spring.jdbc.annotation.MultiColumn;
import com.nway.spring.jdbc.annotation.Table;
import com.nway.spring.jdbc.annotation.enums.ColumnType;
import com.nway.spring.jdbc.bean.processor.asm.AsmBeanProcessor;
import com.nway.spring.jdbc.pagination.MysqlPaginationSupport;
import com.nway.spring.jdbc.pagination.Page;
import com.nway.spring.jdbc.sql.LogicFieldStrategy;
import com.nway.spring.jdbc.sql.SQL;
import com.nway.spring.jdbc.sql.builder.BatchUpdateBuilder;
import com.nway.spring.jdbc.sql.builder.QueryBuilder;
import com.nway.spring.jdbc.sql.builder.SqlBuilderException;
import com.nway.spring.jdbc.sql.builder.SqlOperator;

import lombok.Data;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.IncorrectResultSizeDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 直接通过 {@link SqlExecutor} 公开 API 验证真实 H2 落库、结果映射、多值字段和分页。
 */
class SqlExecutorTest {

    private DataSource dataSource;
    private SqlExecutor executor;
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        dataSource = H2TestDataSource.create();
        executor = new SqlExecutor(dataSource);
        executor.setLogParams(true);
        executor.afterPropertiesSet();
        jdbcTemplate = executor.getJdbcTemplate();

        for (int i = 1; i <= 5; i++) {
            jdbcTemplate.update("insert into t_user "
                            + "(id,name,age,email,status,score,created_at,del_flag) values (?,?,?,?,?,?,?,false)",
                    (long) i, "name" + i, 20 + i, "user" + i + "@example.com", i % 2,
                    BigDecimal.valueOf(10 + i, 2), Timestamp.valueOf("2026-01-0" + i + " 10:00:00"));
        }
    }

    @Test
    void initializesTemplateAndDetectsH2PaginationDialect() {
        assertNotNull(executor.getJdbcTemplate());
        assertNotNull(executor.getBeanProcessor());
        assertInstanceOf(MysqlPaginationSupport.class, executor.getPaginationSupport());

        SqlExecutor custom = new SqlExecutor();
        JdbcTemplate template = new JdbcTemplate(dataSource);
        custom.setJdbcTemplate(template);
        custom.setBeanProcessor(new AsmBeanProcessor());
        custom.afterPropertiesSet();
        assertEquals(template, custom.getJdbcTemplate());
        assertInstanceOf(AsmBeanProcessor.class, custom.getBeanProcessor());
        assertNotNull(custom.queryById(1L, UserAccount.class));
    }

    @Test
    void insertQueryUpdateAndDeleteThroughPublicApi() {
        UserAccount user = newUser(10L, "new-user");
        user.setEmail("new@example.com");
        user.setTags(Arrays.asList("a", "b"));
        user.setExtValues(Collections.singletonList("ext-a"));

        assertEquals(1, executor.insert(user));
        UserAccount db = executor.queryById(10L, UserAccount.class);
        assertEquals("new-user", db.getName());
        assertEquals(Integer.valueOf(30), db.getAge());
        assertEquals("new@example.com", db.getEmail());
        assertEquals(new BigDecimal("10.50"), db.getScore());
        assertNotNull(db.getCreatedAt());
        assertNull(db.getTags(), "未显式指定多值列时不应查询子表");

        UserAccount withTags = executor.queryById(10L, UserAccount.class, "tag", "ext_val");
        assertEquals(Arrays.asList("a", "b"), withTags.getTags());
        assertEquals(Collections.singletonList("ext-a"), withTags.getExtValues());
        assertNull(executor.queryById(999L, UserAccount.class));

        assertEquals(1, executor.update(SQL.update(UserAccount.class)
                .set(UserAccount::getName, "updated")
                .increase(UserAccount::getAge)
                .eq(UserAccount::getId, 10L)));
        assertEquals("updated", executor.queryById(10L, UserAccount.class).getName());
        assertEquals(Integer.valueOf(31), executor.queryById(10L, UserAccount.class).getAge());

        UserAccount partial = new UserAccount();
        partial.setId(10L);
        partial.setName("partial");
        assertEquals(1, executor.updateById(partial, UserAccount::getName));
        UserAccount updated = executor.queryById(10L, UserAccount.class);
        assertEquals("partial", updated.getName());
        assertEquals(Integer.valueOf(31), updated.getAge());
        assertEquals("new@example.com", updated.getEmail());

        assertEquals(1, executor.delete(SQL.delete(UserAccount.class).eq(UserAccount::getId, 10L)));
        assertNull(executor.queryById(10L, UserAccount.class));
    }

    @Test
    void rawSqlQueriesAndBeanMapping() {
        UserAccount user = executor.queryBean(
                "select id,name,age,email,status,score,created_at from t_user where id = ?",
                UserAccount.class, 1L);
        assertEquals("name1", user.getName());
        assertEquals(Integer.valueOf(21), user.getAge());
        assertNull(executor.queryBean("select * from t_user where id = ?", UserAccount.class, 999L));

        List<UserAccount> users = executor.queryList(
                "select * from t_user where id in (?,?) order by id", UserAccount.class, 1L, 2L);
        assertEquals(2, users.size());
        assertEquals("name2", users.get(1).getName());

        Page<Map<String, Object>> page = executor.queryPage(
                "select id,name,created_at from t_user where id = ?", new Object[]{1L}, 1, 10);
        assertEquals(1, page.getPageData().size());
        assertEquals(1L, page.getPageData().get(0).get("id"));
        assertEquals("name1", page.getPageData().get(0).get("name"));
    }

    @Test
    void updateByIdRejectsNullObjectAndMissingPrimaryKey() {
        assertThrows(IllegalArgumentException.class, () -> executor.insert(null));
        assertThrows(IllegalArgumentException.class, () -> executor.updateById(null));
        assertThrows(SqlBuilderException.class, () -> executor.updateById(new UserAccount()));
        assertThrows(SqlBuilderException.class, () -> executor.deleteById(null, UserAccount.class));
        assertThrows(SqlBuilderException.class, () -> executor.queryById(null, UserAccount.class));

        UserAccount noValue = new UserAccount();
        noValue.setId(1L);
        assertThrows(SqlBuilderException.class,
                () -> executor.updateById(noValue, UserAccount::getEmail));
        assertThrows(SqlBuilderException.class, () -> SQL.delete(UserAccount.class).getSql());
        assertThrows(SqlBuilderException.class,
                () -> SQL.update(UserAccount.class).set(UserAccount::getName, "x").getSql());
    }

    @Test
    void batchInsertAndBatchUpdateById() {
        assertEquals(0, executor.batchInsert(null));
        assertEquals(0, executor.batchInsert(Collections.emptyList()));
        assertEquals(0, executor.batchUpdateById(null));
        assertEquals(0, executor.batchUpdateById(Collections.emptyList()));

        UserAccount first = newUser(20L, "batch-1");
        first.setTags(Collections.singletonList("tag-1"));
        UserAccount second = newUser(21L, "batch-2");
        second.setTags(Collections.singletonList("tag-2"));
        assertEquals(2, executor.batchInsert(Arrays.asList(first, second)));
        assertEquals(2, executor.count(SQL.query(UserAccount.class).in(UserAccount::getId, Arrays.asList(20L, 21L))));

        first.setName("batch-updated-1");
        first.setAge(41);
        second.setName("batch-updated-2");
        second.setAge(42);
        assertEquals(2, executor.batchUpdateById(Arrays.asList(first, second),
                UserAccount::getName, UserAccount::getAge));

        UserAccount firstDb = executor.queryById(20L, UserAccount.class, "tag");
        assertEquals("batch-updated-1", firstDb.getName());
        assertEquals(Integer.valueOf(41), firstDb.getAge());
        assertEquals("user20@example.com", firstDb.getEmail());
        assertEquals(Collections.singletonList("tag-1"), firstDb.getTags());

        UserAccount missingId = new UserAccount();
        missingId.setName("no-id");
        assertThrows(SqlBuilderException.class,
                () -> executor.batchUpdateById(Collections.singletonList(missingId), UserAccount::getName));
    }

    @Test
    void batchUpdateUsesPerRowConditionsAndSupportsMultiValueOnly() {
        UserAccount first = new UserAccount();
        first.setId(1L);
        first.setName("batch-sql-1");
        first.setAge(31);
        UserAccount second = new UserAccount();
        second.setId(2L);
        second.setName("batch-sql-2");
        second.setAge(32);

        BatchUpdateBuilder builder = SQL.batchUpdate(UserAccount.class)
                .columns(UserAccount::getName, UserAccount::getAge)
                .addCondition(UserAccount::getId, SqlOperator.EQ)
                .use(Arrays.asList(first, second));
        assertEquals(2, executor.batchUpdate(builder));
        assertEquals("batch-sql-1", executor.queryById(1L, UserAccount.class).getName());
        assertEquals(Integer.valueOf(32), executor.queryById(2L, UserAccount.class).getAge());

        UserAccount tagsOnly = new UserAccount();
        tagsOnly.setId(1L);
        tagsOnly.setTags(Arrays.asList("replace-1", "replace-2"));
        BatchUpdateBuilder mvOnly = SQL.batchUpdate(UserAccount.class)
                .columns(UserAccount::getTags)
                .use(Collections.singletonList(tagsOnly));
        assertFalse(mvOnly.hasUpdateColumns());
        assertEquals(0, executor.batchUpdate(mvOnly));
        assertEquals(Arrays.asList("replace-1", "replace-2"),
                executor.queryById(1L, UserAccount.class, UserAccount::getTags).getTags());
        assertEquals("batch-sql-1", executor.queryById(1L, UserAccount.class).getName());
    }

    @Test
    void deleteByIdAndBatchDeleteById() {
        assertEquals(0, executor.batchDeleteById(null, UserAccount.class));
        assertEquals(0, executor.batchDeleteById(Collections.emptyList(), UserAccount.class));
        assertEquals(2, executor.batchDeleteById(Arrays.asList(1L, 2L), UserAccount.class));
        assertEquals(0L, executor.count(SQL.query(UserAccount.class)
                .in(UserAccount::getId, Arrays.asList(1L, 2L))));
        assertEquals(1, executor.deleteById(3L, UserAccount.class));
        assertNull(executor.queryById(3L, UserAccount.class));
        assertEquals(0, executor.deleteById(999L, UserAccount.class));
    }

    @Test
    void queryListsMapsAndIdCollections() {
        QueryBuilder builder = SQL.query(UserAccount.class)
                .ge(UserAccount::getId, 2L)
                .orderBy(UserAccount::getId);
        List<UserAccount> users = executor.queryList(builder);
        assertEquals(4, users.size());
        assertEquals(Long.valueOf(2L), users.get(0).getId());

        Map<Long, UserAccount> byId = executor.queryListMap(builder, UserAccount::getId);
        assertEquals(4, byId.size());
        assertEquals("name3", byId.get(3L).getName());

        Map<Integer, UserAccount> byStatus = executor.queryListMap(
                SQL.query(UserAccount.class).orderBy(UserAccount::getId), UserAccount::getStatus);
        assertEquals(2, byStatus.size());
        assertEquals("name1", byStatus.get(1).getName(), "重复 key 保留先出现的记录");

        List<Long> ids = Arrays.asList(1L, 2L, 3L);
        assertEquals(3, executor.queryList(ids, UserAccount.class).size());
        assertEquals(3, executor.queryListMap(ids, UserAccount.class, UserAccount::getId).size());
        assertTrue(executor.queryList(Collections.emptyList(), UserAccount.class).isEmpty());
        assertTrue(executor.queryList((Collection<Long>) null, UserAccount.class).isEmpty());
        assertTrue(executor.queryListMap(Collections.emptyList(), UserAccount.class, UserAccount::getId).isEmpty());
    }

    @Test
    void queryFirstQueryOneAndExistDoNotPolluteBuilder() {
        QueryBuilder builder = SQL.query(UserAccount.class)
                .eq(UserAccount::getId, 1L)
                .orderBy(UserAccount::getId);
        builder.getSql();
        String sqlBefore = builder.getSql();
        int paramCountBefore = builder.getParam().size();

        UserAccount first = executor.queryFirst(builder);
        UserAccount one = executor.queryOne(builder);
        assertEquals("name1", first.getName());
        assertEquals("name1", one.getName());
        assertTrue(executor.exist(builder));
        assertEquals(sqlBefore, builder.getSql());
        assertEquals(paramCountBefore, builder.getParam().size());

        QueryBuilder missing = SQL.query(UserAccount.class).eq(UserAccount::getId, 999L);
        assertNull(executor.queryFirst(missing));
        assertNull(executor.queryOne(missing));
        assertFalse(executor.exist(missing));

        assertThrows(IncorrectResultSizeDataAccessException.class, () -> executor.queryOne(
                SQL.query(UserAccount.class).in(UserAccount::getId, Arrays.asList(1L, 2L))));
    }

    @Test
    void countExistAndEmptyInConditions() {
        assertEquals(5L, executor.count(SQL.query(UserAccount.class)));
        assertEquals(3L, executor.count(SQL.query(UserAccount.class).eq(UserAccount::getStatus, 1)));
        assertTrue(executor.exist(SQL.query(UserAccount.class).eq(UserAccount::getName, "name1")));

        QueryBuilder emptyIn = SQL.query(UserAccount.class)
                .in(UserAccount::getId, Collections.emptyList());
        assertTrue(emptyIn.getSql().contains("1 = 0"));
        assertEquals(0L, executor.count(emptyIn));
        assertThrows(IllegalArgumentException.class,
                () -> SQL.query(UserAccount.class).in(UserAccount::getId, null));
    }

    @Test
    void beanColumnsAndAsmProcessorRespectSelection() {
        UserAccount user = executor.queryFirst(SQL.query(UserAccount.class)
                .withColumn(UserAccount::getId, UserAccount::getName)
                .eq(UserAccount::getId, 1L));
        assertEquals(Long.valueOf(1L), user.getId());
        assertEquals("name1", user.getName());
        assertNull(user.getEmail());
        assertNull(user.getAge());

        SqlExecutor asmExecutor = new SqlExecutor(dataSource);
        asmExecutor.setBeanProcessor(new AsmBeanProcessor());
        asmExecutor.afterPropertiesSet();
        List<UserAccount> reversed = asmExecutor.queryList(
                "select name,id,age from t_user where id = ?", UserAccount.class, 1L);
        assertEquals(Long.valueOf(1L), reversed.get(0).getId());
        assertEquals("name1", reversed.get(0).getName());
        assertEquals(Integer.valueOf(21), reversed.get(0).getAge());
    }

    @Test
    void asmProcessorMapsRichJdbcTypesAndNullableWrappers() {
        SqlExecutor asmExecutor = new SqlExecutor(dataSource);
        asmExecutor.setBeanProcessor(new AsmBeanProcessor());
        asmExecutor.afterPropertiesSet();

        ExampleEntity rich = asmExecutor.queryById(1L, ExampleEntity.class);
        assertNotNull(rich);
        assertEquals("seed-1", rich.getString());
        assertTrue(rich.isPpBoolean());
        assertEquals(1, rich.getPpByte());
        assertEquals(1, rich.getPpShort());
        assertEquals(101, rich.getPpInt());
        assertEquals(1001L, rich.getPpLong());
        assertEquals(1.5F, rich.getPpFloat());
        assertEquals(10.25D, rich.getPpDouble());
        assertArrayEquals(new byte[]{1, 2}, rich.getPpByteArr());
        assertTrue(rich.getWwBoolean());
        assertEquals(Byte.valueOf((byte) 1), rich.getWwByte());
        assertEquals(Short.valueOf((short) 1), rich.getWwShort());
        assertEquals(Integer.valueOf(11), rich.getWwInt());
        assertEquals(Long.valueOf(2001L), rich.getWwLong());
        assertEquals(2.5F, rich.getWwFloat());
        assertEquals(20.25D, rich.getWwDouble());
        assertEquals(0, new BigDecimal("11.11").compareTo(rich.getBigDecimal()));
        assertEquals(java.time.LocalDate.of(2026, 1, 1), rich.getLocalDate());
        assertEquals(LocalDateTime.of(2026, 1, 1, 10, 0), rich.getLocalDateTime());
        assertNotNull(rich.getUtilDate());
        assertEquals(java.sql.Date.valueOf("2026-01-01"), rich.getSqlDate());
        assertNotNull(rich.getTimestamp());
        assertNull(rich.getClob());
        assertNull(rich.getBlob());

        jdbcTemplate.update("insert into t_nway(pk_id) values (?)", 200L);

        NullableEntity nullable = asmExecutor.queryById(200L, NullableEntity.class);
        assertNull(nullable.getWwInt());
        assertNull(nullable.getWwBoolean());
        assertNull(nullable.getSqlDate());
        assertNull(nullable.getLocalDate());

        assertThrows(NullPointerException.class, () -> asmExecutor.queryById(200L, ExampleEntity.class));
    }

    @Test
    void asmProcessorFallsBackToReflectionWhenSetterIsMissing() {
        SqlExecutor asmExecutor = new SqlExecutor(dataSource);
        asmExecutor.setBeanProcessor(new AsmBeanProcessor());
        asmExecutor.afterPropertiesSet();

        FluentEntity entity = asmExecutor.queryById(1L, FluentEntity.class);

        assertEquals(Long.valueOf(1L), entity.getId());
        assertEquals("seed-1", entity.getValue());
    }

    @Test
    void entityPaginationReturnsTotalPagesAndParameters() {
        Page<UserAccount> page = executor.queryPage(
                SQL.query(UserAccount.class).orderBy(UserAccount::getId), 2, 2);
        assertEquals(5L, page.getTotal());
        assertEquals(3, page.getPageCount());
        assertEquals(2, page.getCurrentPage());
        assertEquals(2, page.getPageSize());
        assertEquals(Arrays.asList(3L, 4L), page.getPageData().stream()
                .map(UserAccount::getId).collect(Collectors.toList()));

        Page<UserAccount> beyond = executor.queryPage(
                SQL.query(UserAccount.class).orderBy(UserAccount::getId), 10, 2);
        assertEquals(5L, beyond.getTotal());
        assertTrue(beyond.getPageData().isEmpty());

        Page<UserAccount> all = executor.queryPage(SQL.query(UserAccount.class), 0, 0);
        assertEquals(5L, all.getTotal());
        assertEquals(5, all.getPageData().size());

        Page<UserAccount> raw = executor.queryPage(
                "select * from t_user where status = ? order by id", new Object[]{1}, 1, 1, UserAccount.class);
        assertEquals(3L, raw.getTotal());
        assertEquals(1, raw.getPageData().size());
        assertEquals(Long.valueOf(1L), raw.getPageData().get(0).getId());
    }

    @Test
    void queryPageRejectsOffsetOverflow() {
        assertThrows(IllegalArgumentException.class,
                () -> executor.queryPage(SQL.query(UserAccount.class), Integer.MAX_VALUE, 2));
    }

    @Test
    void countThrowsWhenTotalExceedsIntRange() {
        SqlExecutor hugeCountExecutor = new SqlExecutor(dataSource);
        hugeCountExecutor.setJdbcTemplate(new JdbcTemplate(dataSource) {
            @Override
            @SuppressWarnings("unchecked")
            public <T> T query(String sql, Object[] args, int[] argTypes, ResultSetExtractor<T> rse) {
                if (sql.startsWith("select count(*)")) {
                    return (T) Long.valueOf((long) Integer.MAX_VALUE + 1L);
                }
                return super.query(sql, args, argTypes, rse);
            }
        });
        hugeCountExecutor.afterPropertiesSet();

        assertThrows(SqlBuilderException.class, () -> hugeCountExecutor.count(SQL.query(UserAccount.class)));
        assertThrows(SqlBuilderException.class,
                () -> hugeCountExecutor.queryPage(SQL.query(UserAccount.class), 1, 10));
    }

    @Test
    void mapPaginationCountSupportsGroupDistinctAndOrderByFunctions() {
        Page<Map<String, Object>> ordered = executor.queryPage(
                "select * from t_user order by lower(name)", null, 1, 2);
        assertEquals(5L, ordered.getTotal());
        assertEquals(2, ordered.getPageData().size());

        Page<Map<String, Object>> grouped = executor.queryPage(
                "select status,count(*) as cnt from t_user group by status order by status", null, 1, 10);
        assertEquals(2L, grouped.getTotal());

        Page<Map<String, Object>> distinct = executor.queryPage(
                "select distinct status from t_user", null, 1, 10);
        assertEquals(2L, distinct.getTotal());

        Page<Map<String, Object>> literal = executor.queryPage(
                "select id from t_user where name = ' order by fake' order by id;", null, 1, 10);
        assertEquals(0L, literal.getTotal());
        assertTrue(literal.getPageData().isEmpty());

        Page<Map<String, Object>> noParams = executor.queryPage(
                "select * from t_user", null, -1, -1);
        assertEquals(5L, noParams.getTotal());
        assertEquals(5, noParams.getPageData().size());
    }

    @Test
    void multiValueInsertQueryReplaceIgnoreNullAndClearWithEmptyList() {
        UserAccount user = newUser(30L, "mv");
        user.setTags(Arrays.asList("tag-a", "tag-b"));
        user.setExtValues(Arrays.asList("ext-a", "ext-b"));
        executor.insert(user);

        UserAccount db = executor.queryById(30L, UserAccount.class,  UserAccount::getTags, UserAccount::getExtValues);
        assertEquals(Arrays.asList("tag-a", "tag-b"), db.getTags());
        assertEquals(Arrays.asList("ext-a", "ext-b"), db.getExtValues());

        UserAccount update = new UserAccount();
        update.setId(30L);
        update.setName("mv-updated");
        update.setTags(Collections.singletonList("tag-c"));
        assertEquals(1, executor.updateById(update));
        UserAccount updated = executor.queryById(30L, UserAccount.class, "tag", "ext_val");
        assertEquals(Collections.singletonList("tag-c"), updated.getTags());
        assertEquals(Arrays.asList("ext-a", "ext-b"), updated.getExtValues(), "未选择的多值列不能被删除");

        UserAccount ignoreNull = new UserAccount();
        ignoreNull.setId(30L);
        ignoreNull.setName("ignore-null-tags");
        ignoreNull.setTags(null);
        executor.updateById(ignoreNull, UserAccount::getName, UserAccount::getTags);
        assertEquals(Collections.singletonList("tag-c"),
                executor.queryById(30L, UserAccount.class, "tag").getTags());

        UserAccount clear = new UserAccount();
        clear.setId(30L);
        clear.setTags(Collections.emptyList());
        assertEquals(0, executor.updateById(clear, UserAccount::getTags),
                "仅多值字段更新时主表影响行数为 0");
        UserAccount cleared = executor.queryById(30L, UserAccount.class, "tag");
        assertNull(cleared.getTags());
        assertEquals(Arrays.asList("ext-a", "ext-b"),
                executor.queryById(30L, UserAccount.class, "ext_val").getExtValues());
    }

    @Test
    void multiValueListQueryGroupsByEntityAndSupportsMvIn() {
        UserAccount first = newUser(40L, "mv-list-1");
        first.setTags(Arrays.asList("shared", "first-only"));
        UserAccount second = newUser(41L, "mv-list-2");
        second.setTags(Arrays.asList("shared", "second-only"));
        executor.batchInsert(Arrays.asList(first, second));

        List<UserAccount> users = executor.queryList(SQL.query(UserAccount.class)
                .withMVColumn(UserAccount::getTags)
                .in(UserAccount::getId, Arrays.asList(40L, 41L))
                .orderBy(UserAccount::getId));
        assertEquals(2, users.size());
        assertEquals(Arrays.asList("shared", "first-only"), users.get(0).getTags());
        assertEquals(Arrays.asList("shared", "second-only"), users.get(1).getTags());

        List<UserAccount> matched = executor.queryList(SQL.query(UserAccount.class)
                .withMVColumn(UserAccount::getTags)
                .mvIn(UserAccount::getTags, Collections.singletonList("second-only")));
        assertEquals(1, matched.size());
        assertEquals(Long.valueOf(41L), matched.get(0).getId());

        assertThrows(SqlBuilderException.class, () -> SQL.query(UserAccount.class)
                .mvIn(UserAccount::getName, Collections.singletonList("x")));
    }

    @Test
    void failedMainUpdateDoesNotChangeMultiValueRows() {
        jdbcTemplate.update("insert into t_user_tag(id,fk,tag,idx) values(9999,999,'old-tag',1)");
        UserAccount missing = newUser(999L, "missing");
        missing.setTags(Collections.singletonList("new-tag"));

        assertEquals(0, executor.updateById(missing));
        List<String> tags = jdbcTemplate.queryForList(
                "select tag from t_user_tag where fk = 999 order by idx", String.class);
        assertEquals(Collections.singletonList("old-tag"), tags);
    }

    @Test
    void updateByIdSavesMultiValueWhenAffectedRowsZeroButRowExists() {
        SqlExecutor zeroAffectedExecutor = new SqlExecutor(dataSource);
        zeroAffectedExecutor.setJdbcTemplate(new JdbcTemplate(dataSource) {
            @Override
            public int update(String sql, Object... args) {
                int rows = super.update(sql, args);
                // 模拟 MySQL useAffectedRows=true：值未变化时返回 0
                return sql.startsWith("update t_user ") ? 0 : rows;
            }
        });
        zeroAffectedExecutor.afterPropertiesSet();

        UserAccount existing = newUser(1L, "name1");
        existing.setTags(Collections.singletonList("no-change-tag"));
        assertEquals(0, zeroAffectedExecutor.updateById(existing));

        assertEquals(Collections.singletonList("no-change-tag"),
                zeroAffectedExecutor.queryById(1L, UserAccount.class, "tag").getTags());
    }

    @Test
    void batchUpdateByIdSkipsMultiValueForMissingMainRows() {
        UserAccount existing = newUser(1L, "exists-batch");
        existing.setTags(Collections.singletonList("existing-tag"));
        UserAccount missing = newUser(999L, "missing-batch");
        missing.setTags(Collections.singletonList("missing-tag"));

        assertEquals(1, executor.batchUpdateById(Arrays.asList(existing, missing)));

        assertEquals(Collections.singletonList("existing-tag"),
                executor.queryById(1L, UserAccount.class, "tag").getTags());
        assertEquals(0, jdbcTemplate.queryForObject(
                "select count(*) from t_user_tag where fk = 999", Integer.class));
    }

    @Test
    void batchUpdateByIdVerifiesSuccessNoInfoRowsByPrimaryKey() {
        SqlExecutor noInfoExecutor = new SqlExecutor(dataSource);
        noInfoExecutor.setJdbcTemplate(new JdbcTemplate(dataSource) {
            @Override
            public int[] batchUpdate(String sql, List<Object[]> batchArgs, int[] argTypes) {
                int[] results = super.batchUpdate(sql, batchArgs, argTypes);
                int[] noInfo = new int[results.length];
                Arrays.fill(noInfo, Statement.SUCCESS_NO_INFO);
                return noInfo;
            }
        });
        noInfoExecutor.afterPropertiesSet();

        UserAccount existing = newUser(1L, "noinfo-exists");
        existing.setTags(Collections.singletonList("noinfo-tag"));
        UserAccount missing = newUser(999L, "noinfo-missing");
        missing.setTags(Collections.singletonList("noinfo-orphan"));

        assertEquals(2, noInfoExecutor.batchUpdateById(Arrays.asList(existing, missing)));

        assertEquals(Collections.singletonList("noinfo-tag"),
                noInfoExecutor.queryById(1L, UserAccount.class, "tag").getTags());
        assertEquals(0, jdbcTemplate.queryForObject(
                "select count(*) from t_user_tag where fk = 999", Integer.class));
    }

    @Test
    void batchUpdateWithNonIdConditionDoesNotRewriteUnmatchedMultiValue() {
        UserAccount matched = newUser(1L, "cond-matched");
        matched.setStatus(1);
        matched.setTags(Collections.singletonList("matched-tag"));
        UserAccount unmatched = newUser(2L, "cond-unmatched");
        unmatched.setStatus(9);
        unmatched.setTags(Collections.singletonList("unmatched-tag"));

        BatchUpdateBuilder builder = SQL.batchUpdate(UserAccount.class)
                .addCondition(UserAccount::getStatus, SqlOperator.EQ)
                .use(Arrays.asList(matched, unmatched));
        assertTrue(executor.batchUpdate(builder) > 0);

        assertEquals(Collections.singletonList("matched-tag"),
                executor.queryById(1L, UserAccount.class, "tag").getTags());
        assertEquals(0, jdbcTemplate.queryForObject(
                "select count(*) from t_user_tag where fk = 2", Integer.class));
    }

    @Test
    void batchUpdateByIdConditionSkipsOrphanMultiValue() {
        UserAccount missing = newUser(999L, "missing-batch");
        missing.setTags(Collections.singletonList("orphan-tag"));
        BatchUpdateBuilder builder = SQL.batchUpdate(UserAccount.class)
                .columns(UserAccount::getName)
                .addCondition(UserAccount::getId, SqlOperator.EQ)
                .use(Collections.singletonList(missing));

        assertEquals(0, executor.batchUpdate(builder));
        assertEquals(0, jdbcTemplate.queryForObject(
                "select count(*) from t_user_tag where fk = 999", Integer.class));
    }

    @Test
    void mainAndMultiValueChangesRollbackTogetherInCallerTransaction() {
        TransactionTemplate transaction = new TransactionTemplate(
                new DataSourceTransactionManager(dataSource));
        assertThrows(IllegalStateException.class, () -> transaction.execute(status -> {
            UserAccount user = newUser(50L, "tx");
            user.setTags(Collections.singletonList("tx-tag"));
            executor.insert(user);
            throw new IllegalStateException("rollback");
        }));

        assertEquals(0, executor.count(SQL.query(UserAccount.class).eq(UserAccount::getId, 50L)));
        assertEquals(0, jdbcTemplate.queryForObject(
                "select count(*) from t_user_tag where fk = 50", Integer.class));
    }

    @Test
    void logicDeleteAddsPermissionConditionAndHidesDeletedRow() {
        assertEquals(1, executor.deleteById(1L, LogicUser.class));
        assertNull(executor.queryById(1L, LogicUser.class));
        assertEquals(1, jdbcTemplate.queryForObject(
                "select count(*) from t_user where id = 1 and del_flag = true", Integer.class));
        assertEquals(5L, executor.count(SQL.query(UserAccount.class)),
                "未配置逻辑删除的实体仍可读取该行");
    }

    @Test
    void moreThanOneThousandIdsAreChunkedForInQueryAndMultiValueFill() {
        List<Object[]> rows = new ArrayList<>();
        for (int i = 0; i < 1005; i++) {
            long id = 1000 + i;
            rows.add(new Object[]{id, "bulk-" + id, 20});
        }
        jdbcTemplate.batchUpdate("insert into t_user(id,name,age) values(?,?,?)", rows);
        jdbcTemplate.update("insert into t_user_tag(id,fk,tag,idx) values(900001,1000,'first',1)");
        jdbcTemplate.update("insert into t_user_tag(id,fk,tag,idx) values(900002,1500,'middle',1)");
        jdbcTemplate.update("insert into t_user_tag(id,fk,tag,idx) values(900003,2004,'last',1)");

        List<Long> ids = rows.stream().map(row -> (Long) row[0]).collect(Collectors.toList());
        List<UserAccount> idQuery = executor.queryList(ids, UserAccount.class);
        assertEquals(1005, idQuery.size());

        List<UserAccount> users = executor.queryList(SQL.query(UserAccount.class)
                .ge(UserAccount::getId, 1000L)
                .withMVColumn(UserAccount::getTags)
                .orderBy(UserAccount::getId));
        assertEquals(1005, users.size());
        assertEquals(Collections.singletonList("first"), users.get(0).getTags());
        assertEquals(Collections.singletonList("middle"), users.get(500).getTags());
        assertEquals(Collections.singletonList("last"), users.get(1004).getTags());
    }

    @Test
    void legacyExampleEntityMapsJdbcTypesAndSupportsSupplierConditions() throws Exception {
        ExampleEntity entity = new ExampleEntity();
        entity.setId(100L);
        entity.setString("legacy");
        entity.setPpBoolean(true);
        entity.setPpByte((byte) 1);
        entity.setPpShort((short) 2);
        entity.setPpInt(3);
        entity.setPpLong(4L);
        entity.setPpFloat(5.5F);
        entity.setPpDouble(6.5D);
        entity.setPpByteArr(new byte[]{1, 2, 3});
        entity.setWwBoolean(true);
        entity.setWwByte((byte) 7);
        entity.setWwShort((short) 8);
        entity.setWwInt(9);
        entity.setWwLong(10L);
        entity.setWwFloat(11.5F);
        entity.setWwDouble(12.5D);
        entity.setUtilDate(new java.util.Date(1767258000000L));
        entity.setSqlDate(new java.sql.Date(1767225600000L));
        entity.setTimestamp(Timestamp.valueOf("2026-01-01 10:00:00"));
        entity.setClob(new javax.sql.rowset.serial.SerialClob("clob-value".toCharArray()));
        entity.setBlob(new javax.sql.rowset.serial.SerialBlob("blob-value".getBytes()));
        entity.setLocalDate(java.time.LocalDate.of(2026, 1, 1));
        entity.setLocalDateTime(LocalDateTime.of(2026, 1, 1, 10, 0));
        entity.setBigDecimal(new BigDecimal("123.45"));

        assertEquals(1, executor.insert(entity));
        ExampleEntity db = executor.queryById(100L, ExampleEntity.class);
        assertEquals("legacy", db.getString());
        assertTrue(db.isPpBoolean());
        assertEquals(3, db.getPpInt());
        assertEquals(4L, db.getPpLong());
        assertArrayEquals(new byte[]{1, 2, 3}, db.getPpByteArr());
        assertEquals(new BigDecimal("123.4500"), db.getBigDecimal());
        assertEquals(java.time.LocalDate.of(2026, 1, 1), db.getLocalDate());
        assertEquals(LocalDateTime.of(2026, 1, 1, 10, 0), db.getLocalDateTime());
        assertEquals("clob-value", jdbcTemplate.queryForObject(
                "select cast(c_clob as varchar) from t_nway where pk_id = 100", String.class));
        assertArrayEquals("blob-value".getBytes(), jdbcTemplate.queryForObject(
                "select b_blob from t_nway where pk_id = 100", byte[].class));

        assertEquals(1, executor.update(SQL.update(ExampleEntity.class)
                .set(ExampleEntity::getString, "supplier-update")
                .eq(entity::getId)));
        assertEquals("supplier-update", executor.queryById(100L, ExampleEntity.class).getString());
    }

    @Test
    void legacyExampleEntitySupportsAllMultiValueMappingsAndQueryVariants() {
        ExampleEntity db = executor.queryById(1L, ExampleEntity.class,
                ExampleEntity::getMv, ExampleEntity::getMv2, ExampleEntity::getMv3);
        assertEquals(Arrays.asList("mv-1-a", "mv-1-b"), db.getMv());
        assertEquals(Arrays.asList("mv2-1-a", "mv2-1-b"), db.getMv2());
        assertEquals(Arrays.asList("mv3-1-a", "mv3-1-b"), db.getMv3());
        assertNull(executor.queryById(1L, ExampleEntity.class).getMv());

        ExampleEntity byStringId = executor.queryById("1", ExampleEntity.class, "mv");
        assertEquals(Arrays.asList("mv-1-a", "mv-1-b"), byStringId.getMv());

        List<ExampleEntity> list = executor.queryList(SQL.query(ExampleEntity.class)
                .withMVColumn(ExampleEntity::getMv, ExampleEntity::getMv2)
                .in(ExampleEntity::getId, Arrays.asList(1L, 2L))
                .orderBy(ExampleEntity::getId));
        assertEquals(2, list.size());
        assertEquals(Arrays.asList("mv-1-a", "mv-1-b"), list.get(0).getMv());
        assertEquals(Arrays.asList("mv2-1-a", "mv2-1-b"), list.get(0).getMv2());
        assertEquals(Collections.singletonList("mv-2-a"), list.get(1).getMv());
        assertEquals(Collections.singletonList("mv2-2-a"), list.get(1).getMv2());

        List<ExampleEntity> matched = executor.queryList(SQL.query(ExampleEntity.class)
                .withMVColumn(ExampleEntity::getMv3)
                .mvIn(ExampleEntity::getMv3, Collections.singletonList("mv3-2-a")));
        assertEquals(1, matched.size());
        assertEquals(Long.valueOf(2L), matched.get(0).getId());
    }

    @Test
    void legacyExampleEntityPaginationAndMapColumnNames() {
        Page<ExampleEntity> page = executor.queryPage(SQL.query(ExampleEntity.class)
                .distinct()
                .withColumn(ExampleEntity::getId, ExampleEntity::getUtilDate, ExampleEntity::getString)
                .eq(ExampleEntity::getId, 1L)
                .orderBy(ExampleEntity::getUtilDate, ExampleEntity::getString), 1, 1);
        assertEquals(1L, page.getTotal());
        assertEquals(1, page.getPageData().size());
        assertEquals(Long.valueOf(1L), page.getPageData().get(0).getId());
        assertEquals(0, page.getPageData().get(0).getPpInt());

        Page<Map<String, Object>> mapPage = executor.queryPage(
                "select * from t_nway where pk_id = ?", new Object[]{1L}, 1, 1);
        assertEquals(1, mapPage.getPageData().size());
        assertEquals(1L, mapPage.getPageData().get(0).get("pkId"));
    }

    @Test
    void integerPrimaryKeyMatchesBigintForeignKeyAndPartialBatchColumns() {
        IntegerUser first = new IntegerUser();
        first.setId(1);
        first.setTags(Arrays.asList("a", "b"));
        IntegerUser second = new IntegerUser();
        second.setId(2);
        second.setExtValues(Collections.singletonList("x"));

        assertEquals(0, executor.batchUpdateById(Arrays.asList(first, second), "tag", "ext_val"),
                "两个对象均只更新多值字段，主表没有需要 SET 的列");
        assertEquals(Arrays.asList("a", "b"),
                executor.queryById(1, IntegerUser.class, "tag", "ext_val").getTags());
        assertEquals(Collections.singletonList("x"),
                executor.queryById(2, IntegerUser.class, "tag", "ext_val").getExtValues());

        IntegerUser third = new IntegerUser();
        third.setId(3);
        third.setTags(Arrays.asList("t1", "t2"));
        executor.updateById(third);
        assertEquals(Arrays.asList("t1", "t2"),
                executor.queryById(3, IntegerUser.class, "tag").getTags());
    }

    @Test
    void likeEscapesWildcardsAndTrailingOrDoesNotBreakQuery() {
        jdbcTemplate.update("update t_user set name = 'a%b' where id = 1");
        jdbcTemplate.update("update t_user set name = 'axb' where id = 2");

        QueryBuilder like = SQL.query(UserAccount.class).like(UserAccount::getName, "a%b");
        assertTrue(like.getSql().contains("like ? escape '/'"));
        assertEquals("%a/%b%", like.getParam().get(0));
        List<UserAccount> matched = executor.queryList(like);
        assertEquals(1, matched.size());
        assertEquals(Long.valueOf(1L), matched.get(0).getId());

        QueryBuilder trailingOr = SQL.query(UserAccount.class).eq(UserAccount::getId, 1L).or();
        assertFalse(trailingOr.getSql().contains(" or "));
        assertEquals(1, executor.queryList(trailingOr).size());
    }

    private static UserAccount newUser(Long id, String name) {
        UserAccount user = new UserAccount();
        user.setId(id);
        user.setName(name);
        user.setAge(30);
        user.setEmail("user" + id + "@example.com");
        user.setStatus(1);
        user.setScore(new BigDecimal("10.50"));
        user.setCreatedAt(LocalDateTime.of(2026, 1, 1, 10, 0));
        return user;
    }

    @Data
    @Table("t_user")
    public static class UserAccount {

        @Column(name = "id", type = ColumnType.ID)
        private Long id;
        private String name;
        private Integer age;
        private String email;
        private Integer status;
        private BigDecimal score;
        @Column(name = "created_at")
        private LocalDateTime createdAt;

        @Column(name = "tag", type = ColumnType.MULTI_VALUE)
        private List<String> tags;

        @Column(name = "ext_val", type = ColumnType.MULTI_VALUE)
        @MultiColumn(table = "t_user_ext")
        private List<String> extValues;

    }

    @Data
    @Table("t_user")
    public static class IntegerUser {

        @Column(name = "id", type = ColumnType.ID)
        private Integer id;
        private String name;
        private Integer age;

        @Column(name = "tag", type = ColumnType.MULTI_VALUE)
        private List<String> tags;

        @Column(name = "ext_val", type = ColumnType.MULTI_VALUE)
        @MultiColumn(table = "t_user_ext")
        private List<String> extValues;
    }

    @Data 
    @Table("t_user")
    public static class LogicUser extends UserAccount {

        @Column(name = "del_flag", fillStrategy = LogicFieldStrategy.class, permissionStrategy = LogicFieldStrategy.class)
        private Boolean deleted;
    }

    @Data
    @Table("t_nway")
    public static class NullableEntity {

        @Column(name = "pk_id", type = ColumnType.ID)
        private Long id;

        @Column(name = "w_int")
        private Integer wwInt;

        @Column(name = "w_boolean")
        private Boolean wwBoolean;

        @Column(name = "sql_date")
        private java.sql.Date sqlDate;

        @Column(name = "local_date")
        private java.time.LocalDate localDate;
    }

    @Table("t_nway")
    public static class FluentEntity {

        @Column(name = "pk_id", type = ColumnType.ID)
        private Long id;

        @Column(name = "string")
        private String value;

        public Long getId() {
            return id;
        }

        public void setId(Long id) {
            this.id = id;
        }

        public String getValue() {
            return value;
        }

        public FluentEntity value(String value) {
            this.value = value;
            return this;
        }
    }
}
