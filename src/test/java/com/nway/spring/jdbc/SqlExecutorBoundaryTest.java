package com.nway.spring.jdbc;

import com.nway.spring.jdbc.annotation.Column;
import com.nway.spring.jdbc.annotation.MultiColumn;
import com.nway.spring.jdbc.annotation.Table;
import com.nway.spring.jdbc.annotation.enums.ColumnType;
import com.nway.spring.jdbc.bean.processor.asm.AsmBeanProcessor;
import com.nway.spring.jdbc.pagination.MysqlPaginationSupport;
import com.nway.spring.jdbc.pagination.Page;
import com.nway.spring.jdbc.sql.SQL;
import com.nway.spring.jdbc.sql.builder.QueryBuilder;
import com.nway.spring.jdbc.sql.builder.SqlBuilderException;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 基于 H2 内存库的边界回归测试，覆盖审查报告中的关键 P0/P1 场景。
 * H2 默认返回大写列标签，可同时验证列标签大小写归一化。
 */
public class SqlExecutorBoundaryTest {

    private SqlExecutor executor;

    @BeforeEach
    void setUp() {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:nway_" + UUID.randomUUID().toString().replace("-", "")
                + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        dataSource.setUser("sa");
        executor = new SqlExecutor(dataSource);
        executor.setPaginationSupport(new MysqlPaginationSupport());
        executor.afterPropertiesSet();
        executor.getJdbcTemplate().execute("create table t_user (id int primary key, name varchar(64), age int)");
        executor.getJdbcTemplate().execute("create table t_user_tag (id bigint primary key, fk bigint, tag varchar(64), idx int)");
        executor.getJdbcTemplate().execute("create table t_user_ext (id bigint primary key, fk bigint, ext_val varchar(64), idx int)");
    }

    private void seed() {
        for (int i = 1; i <= 5; i++) {
            User user = new User();
            user.setId(i);
            user.setName("name" + i);
            user.setAge(i % 2);
            executor.insert(user);
        }
    }

    @Test
    void mapsUpperCaseColumnLabels() {
        seed();
        User user = executor.queryById(1, User.class);
        assertNotNull(user);
        assertEquals("name1", user.getName());
        assertEquals(Integer.valueOf(1), user.getAge());
    }

    @Test
    void asmMapperHandlesDifferentColumnOrder() {
        seed();
        executor.setBeanProcessor(new AsmBeanProcessor());
        List<User> first = executor.queryList("select id,name from t_user where id = ?", User.class, 1);
        List<User> second = executor.queryList("select name,id from t_user where id = ?", User.class, 1);
        assertEquals(Integer.valueOf(1), first.get(0).getId());
        assertEquals("name1", first.get(0).getName());
        assertEquals(Integer.valueOf(1), second.get(0).getId());
        assertEquals("name1", second.get(0).getName());
    }

    @Test
    void paginationCountHandlesUppercaseFromOrderByGroupByDistinct() {
        seed();

        Page<Map<String, Object>> page = executor.queryPage("SELECT * FROM t_user ORDER BY id", null, 2, 2);
        assertEquals(5L, page.getTotal());
        assertEquals(2, page.getPageData().size());

        page = executor.queryPage("select age, count(*) from t_user group by age order by age", null, 1, 10);
        assertEquals(2L, page.getTotal());

        page = executor.queryPage("SELECT DISTINCT age FROM t_user", null, 1, 10);
        assertEquals(2L, page.getTotal());

        page = executor.queryPage("select id from t_user where name = ' order by x' ", null, 1, 10);
        assertEquals(0L, page.getTotal());

        page = executor.queryPage("select * from t_user order by lower(name)", null, 1, 3);
        assertEquals(5L, page.getTotal());
        assertEquals(3, page.getPageData().size());
    }

    @Test
    void queryAllWhenPageOrPageSizeNotPositive() {
        seed();
        Page<Map<String, Object>> page = executor.queryPage("select * from t_user", null, 0, 0);
        assertEquals(5L, page.getTotal());
        assertEquals(5, page.getPageData().size());
    }

    @Test
    void emptyIdsReturnEmptyResultOrZero() {
        seed();
        assertTrue(executor.queryList(Collections.<Integer>emptyList(), User.class).isEmpty());
        assertEquals(0, executor.batchDeleteById(Collections.<Integer>emptyList(), User.class));

        assertThrows(IllegalArgumentException.class,
                () -> SQL.query(User.class).in(User::getId, null));

        QueryBuilder emptyIn = SQL.query(User.class).in(User::getId, Collections.<Integer>emptyList());
        assertTrue(emptyIn.getSql().contains("1 = 0"));
        assertEquals(0L, executor.count(emptyIn));
    }

    @Test
    void missingPrimaryKeyIsRejected() {
        seed();
        assertThrows(SqlBuilderException.class, () -> executor.updateById(new User()));
        assertThrows(SqlBuilderException.class, () -> executor.deleteById(null, User.class));
        assertThrows(SqlBuilderException.class, () -> executor.queryById(null, User.class));
    }

    @Test
    void emptyUpdateAndFullTableOperationAreRejected() {
        seed();
        User user = new User();
        user.setId(1);
        assertThrows(SqlBuilderException.class, () -> executor.updateById(user, User::getName));

        assertThrows(SqlBuilderException.class, () -> SQL.delete(User.class).getSql());
        assertThrows(SqlBuilderException.class,
                () -> SQL.update(User.class).set(User::getName, "x").getSql());
    }

    @Test
    void multiValueSaveWithPartialColumnsDoesNotFail() {
        seed();
        User first = new User();
        first.setId(1);
        first.setTagList(Arrays.asList("a", "b"));

        User second = new User();
        second.setId(2);
        second.setExtList(Collections.singletonList("x"));

        executor.batchUpdateById(Arrays.asList(first, second));

        User firstDb = executor.queryById(1, User.class, "tag", "ext_val");
        assertEquals(Arrays.asList("a", "b"), firstDb.getTagList());

        User secondDb = executor.queryById(2, User.class, "tag", "ext_val");
        assertEquals(Collections.singletonList("x"), secondDb.getExtList());
    }

    @Test
    void multiValueBackfillMatchesIntegerIdAndBigintForeignKey() {
        seed();
        User user = new User();
        user.setId(3);
        user.setTagList(Arrays.asList("t1", "t2"));
        executor.updateById(user);

        User db = executor.queryById(3, User.class, "tag");
        assertEquals(Arrays.asList("t1", "t2"), db.getTagList());
    }

    @Test
    void mvInRejectsNonMultiValueColumn() {
        assertThrows(SqlBuilderException.class,
                () -> SQL.query(User.class).mvIn(User::getName, Collections.singletonList("a")));
    }

    @Test
    void likeEscapesWildcards() {
        seed();
        QueryBuilder builder = SQL.query(User.class).like(User::getName, "a%b");
        assertTrue(builder.getSql().contains("like ? escape '/'"));
        assertEquals("%a/%b%", builder.getParam().get(0));

        QueryBuilder plain = SQL.query(User.class).likeEscape(false).like(User::getName, "a%b");
        assertFalse(plain.getSql().contains("escape"));
        assertEquals("%a%b%", plain.getParam().get(0));
    }

    @Test
    void trailingOrDoesNotProduceInvalidSql() {
        QueryBuilder builder = SQL.query(User.class).eq(User::getId, 1).or();
        assertFalse(builder.getSql().contains(" or "));
    }

    @Table("t_user")
    public static class User {

        @Column(name = "id", type = ColumnType.ID)
        private Integer id;

        private String name;

        private Integer age;

        @Column(name = "tag", type = ColumnType.MULTI_VALUE)
        private List<String> tagList;

        @Column(name = "ext_val", type = ColumnType.MULTI_VALUE)
        @MultiColumn(table = "t_user_ext")
        private List<String> extList;

        public Integer getId() {
            return id;
        }

        public void setId(Integer id) {
            this.id = id;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public Integer getAge() {
            return age;
        }

        public void setAge(Integer age) {
            this.age = age;
        }

        public List<String> getTagList() {
            return tagList;
        }

        public void setTagList(List<String> tagList) {
            this.tagList = tagList;
        }

        public List<String> getExtList() {
            return extList;
        }

        public void setExtList(List<String> extList) {
            this.extList = extList;
        }
    }
}
