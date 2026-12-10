package com.nway.spring.jdbc.sql;

import com.nway.spring.jdbc.ExampleEntity;
import com.nway.spring.jdbc.SqlExecutor;
import com.nway.spring.jdbc.annotation.Column;
import com.nway.spring.jdbc.annotation.Table;
import com.nway.spring.jdbc.annotation.enums.ColumnType;
import com.nway.spring.jdbc.performance.entity.Computer;
import com.nway.spring.jdbc.sql.builder.ISqlBuilder;
import com.nway.spring.jdbc.sql.builder.QueryBuilder;
import com.nway.spring.jdbc.sql.builder.UpdateBuilder;
import com.nway.spring.jdbc.sql.permission.WhereCondition;
import lombok.Data;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import javax.sql.DataSource;
import java.sql.SQLSyntaxErrorException;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;

@SpringJUnitConfig(classes = QueryBuilderTest.Config.class)
public class QueryBuilderTest {

    @Autowired
    private SqlExecutor sqlExecutor;

    @Configuration
    @EnableTransactionManagement
    static class Config {

        @Autowired
        private DataSource dataSource;

        @Bean("dataSource")
        public DataSource dataSource() {

            return com.nway.spring.jdbc.H2TestDataSource.create();
        }

        @Bean
        @DependsOn("dataSource")
        public SqlExecutor sqlExecutor() {
            return new SqlExecutor(dataSource);
        }

    }

    @Test
    public void getSqlTest() {

        Computer computer = new Computer();
        computer.setBrand("abc哈哈");
        computer.setModel("m1");

        QueryBuilder queryBuilder = SQL.query(Computer.class)
                .withColumn(Computer::getBrand)
                .like(computer::getBrand)
                .notLike(computer::getModel);
        queryBuilder.ignorePermission();

        Assertions.assertEquals(
                "select brand from t_computer where brand like ? escape '/' and model not like ? escape '/'",
                queryBuilder.getSql());
        Assertions.assertEquals(Arrays.asList("%abc哈哈%", "%m1%"), queryBuilder.getParam());

        Pure pure = new Pure();
        pure.setString("abc");
        ISqlBuilder insertBuilder = SQL.insert(Pure.class).use(pure);

        Assertions.assertEquals("insert into t_nway (string) values (?)", insertBuilder.getSql());
        Assertions.assertEquals(Collections.singletonList("abc"), insertBuilder.getParam());
    }

    @Test
    public void customColumn() {
        QueryBuilder queryBuilder = SQL.query(Computer.class);
        queryBuilder.withColumn("max(id)");
        Assertions.assertTrue(queryBuilder.getSql().contains("select max(id) from t_computer where "));
        assertPlaceholderCount(queryBuilder);
    }

    @Test
    public void customCondition() {
        QueryBuilder queryBuilder = SQL.query(Computer.class);
        WhereCondition condition = new WhereCondition();
        condition.setExpr(SqlBuilderUtils.getColumn(Computer::getProductionDate) + " >= now()");
        condition.setValue(Collections.emptyList());
        queryBuilder.appendCondition(condition);
        Assertions.assertTrue(queryBuilder.getSql().contains(" production_date >= now() "));
        assertPlaceholderCount(queryBuilder);
    }

    @Test
    public void orExpTest() {
        QueryBuilder queryBuilder = SQL.query(Computer.class);

        queryBuilder.or((sql) -> sql.eq(Computer::getBrand, "abc").like(Computer::getKeyboardId, "aa"));

        String sql = queryBuilder.getSql();
        Assertions.assertTrue(sql.contains(" from t_computer where ( brand = ? and keyboard_id like ?"));

        Assertions.assertEquals(countQuestionMark(sql), queryBuilder.getParam().size());
    }

    @Test
    public void orExpTest2() {
        QueryBuilder queryBuilder = SQL.query(Computer.class);

        queryBuilder.or((sql) -> sql.eq(Computer::getBrand, "abc").like(Computer::getMainframeId, "ddd")).eq(Computer::getModel, "123");

        Assertions.assertTrue(queryBuilder.getSql().contains(" from t_computer where ( brand = ? and mainframe_id like ?"));
        assertPlaceholderCount(queryBuilder);
    }

    @Test
    public void orExpTest3() {
        QueryBuilder queryBuilder = SQL.query(Computer.class);

        queryBuilder.eq(Computer::getId, 11).or((sql) -> sql.eq(Computer::getBrand, "abc")).eq(Computer::getModel, "aa");

        Assertions.assertTrue(queryBuilder.getSql().contains(" from t_computer where id = ? or ( brand = ?) and model = ?"));
        assertPlaceholderCount(queryBuilder);
    }

    @Test
    public void orExpTest4() {
        QueryBuilder queryBuilder = SQL.query(Computer.class);

        queryBuilder.or((sql) -> sql.eq(Computer::getBrand, "abc")).or().eq(Computer::getModel, "aa");

        Assertions.assertTrue(queryBuilder.getSql().contains(" from t_computer where ( brand = ?) or model = ?"));
        assertPlaceholderCount(queryBuilder);
    }

    @Test
    public void orExpTest5() {
        QueryBuilder queryBuilder = SQL.query(Computer.class);

        queryBuilder.or((sql) -> sql.eq(Computer::getBrand, "abc")).or((sql) -> sql.eq(Computer::getModel, "aa"));

        Assertions.assertTrue(queryBuilder.getSql().contains(" from t_computer where ( brand = ?) or ( model = ?)"));
        assertPlaceholderCount(queryBuilder);
    }

    @Test
    public void orTest() {
        QueryBuilder queryBuilder = SQL.query(Computer.class);
        queryBuilder.eq(Computer::getId, 123).or().eq(Computer::getBrand, "abc").eq(Computer::getModel, "aa");
        Assertions.assertTrue(queryBuilder.getSql().contains(" from t_computer where id = ? or brand = ? and model = ?"));
        assertPlaceholderCount(queryBuilder);
    }

    @Test
    public void andExpTest() {
        QueryBuilder queryBuilder = SQL.query(Computer.class);

        queryBuilder.and((sql) -> sql.eq(Computer::getBrand, "abc"));

        Assertions.assertTrue(queryBuilder.getSql().contains(" from t_computer where ( brand = ?)"));
        assertPlaceholderCount(queryBuilder);
    }

    @Test
    public void andExpTest2() {
        QueryBuilder queryBuilder = SQL.query(Computer.class);

        queryBuilder.and((sql) -> sql.eq(Computer::getBrand, "abc")).like(Computer::getKeyboardId, "dd");

        Assertions.assertTrue(queryBuilder.getSql().contains(" from t_computer where ( brand = ?) and keyboard_id like ?"));
        assertPlaceholderCount(queryBuilder);
    }

    @Test
    public void andExpTest3() {
        QueryBuilder queryBuilder = SQL.query(Computer.class);

        queryBuilder.eq(Computer::getId, 11).and((sql) -> sql.eq(Computer::getBrand, "abc")).eq(Computer::getModel, "aa");

        Assertions.assertTrue(queryBuilder.getSql().contains(" from t_computer where id = ? and ( brand = ?) and model = ?"));
        assertPlaceholderCount(queryBuilder);
    }

    @Test
    public void ignoreInvalidTest() {

        QueryBuilder queryBuilder = SQL.query(Computer.class);
        queryBuilder.le(Computer::getModel, null).eq(Computer::getBrand, "").eq(Computer::getId, "abc");

        String sql = queryBuilder.getSql();
        String where = sql.substring(sql.indexOf(" where "));

        Assertions.assertTrue(where.contains(" " + SqlBuilderUtils.getColumn(Computer.class, Computer::getModel) + " "));
        Assertions.assertTrue(where.contains(" " + SqlBuilderUtils.getColumn(Computer.class, Computer::getBrand) + " "));
        Assertions.assertTrue(where.contains(" " + SqlBuilderUtils.getColumn(Computer.class, Computer::getId) + " "));
        assertPlaceholderCount(queryBuilder);
    }

    @Test
    public void ignoreInvalidDeepTest2() {

        QueryBuilder queryBuilder = SQL.query(Computer.class);
        queryBuilder.ignoreInvalidDeep(true)
                .le(Computer::getModel, null)
                .eq(Computer::getBrand, "")
                .eq(Computer::getId, "abc")
                .in(Computer::getMainframeId, Arrays.asList(null, null))
                .in(Computer::getMouseId, Collections.singleton(""));

        String sql = queryBuilder.getSql();
        String where = sql.substring(sql.indexOf(" where "));

        Assertions.assertFalse(where.contains(" " + SqlBuilderUtils.getColumn(Computer.class, Computer::getModel) + " "));
        Assertions.assertFalse(where.contains(" " + SqlBuilderUtils.getColumn(Computer.class, Computer::getBrand) + " "));
        Assertions.assertTrue(where.contains(" " + SqlBuilderUtils.getColumn(Computer.class, Computer::getId) + " "));
        Assertions.assertFalse(where.contains(" " + SqlBuilderUtils.getColumn(Computer.class, Computer::getMainframeId) + " "));
        Assertions.assertTrue(where.contains(" " + SqlBuilderUtils.getColumn(Computer.class, Computer::getMouseId) + " "));
        assertPlaceholderCount(queryBuilder);
    }

    @Test
    public void ignoreInvalidTest2() {

        QueryBuilder queryBuilder = SQL.query(Computer.class);
        queryBuilder.ignoreInvalid(true).le(Computer::getModel, null).eq(Computer::getBrand, "").eq(Computer::getId, "abc");

        String sql = queryBuilder.getSql();
        String where = sql.substring(sql.indexOf(" where "));

        Assertions.assertFalse(where.contains(" " + SqlBuilderUtils.getColumn(Computer.class, Computer::getModel) + " "));
        Assertions.assertTrue(where.contains(" " + SqlBuilderUtils.getColumn(Computer.class, Computer::getBrand) + " "));
        Assertions.assertTrue(where.contains(" " + SqlBuilderUtils.getColumn(Computer.class, Computer::getId) + " "));
        assertPlaceholderCount(queryBuilder);
    }

    @Test
    public void permissionTest() {
        QueryBuilder queryBuilder = SQL.query(Computer.class);
        String sql = queryBuilder.getSql();
        String where = sql.substring(sql.indexOf(" where "));
        List<Object> params = queryBuilder.getParam();

        Assertions.assertTrue(where.contains("( production_date <> ? or keyboard_id <> ? )"));
        Assertions.assertEquals(2, params.size());
        Assertions.assertTrue(Date.class.isAssignableFrom(params.get(0).getClass()));
        Assertions.assertTrue(String.class.isAssignableFrom(params.get(1).getClass()));

        queryBuilder = SQL.query(Computer.class);
        queryBuilder.ignorePermission();
        sql = queryBuilder.getSql();
        params = queryBuilder.getParam();

        Assertions.assertEquals(-1, sql.indexOf(" where "));
        Assertions.assertEquals(0, params.size());

    }

    @Test
    public void permissionUpdateTest() {
        UpdateBuilder queryBuilder = SQL.update(Computer.class).set(Computer::getBrand, "aa");
        String sql = queryBuilder.getSql();
        String where = sql.substring(sql.indexOf(" where "));
        List<Object> params = queryBuilder.getParam();

        Assertions.assertTrue(where.contains("( production_date <> ? or keyboard_id <> ? )"));
        Assertions.assertEquals(3, params.size());
        Assertions.assertTrue(Date.class.isAssignableFrom(params.get(1).getClass()));
        Assertions.assertTrue(String.class.isAssignableFrom(params.get(2).getClass()));

        queryBuilder = SQL.update(Computer.class).set(Computer::getBrand, "aa").allowFullTable(true);
        queryBuilder.ignorePermission();
        sql = queryBuilder.getSql();
        params = queryBuilder.getParam();

        Assertions.assertEquals(-1, sql.indexOf(" where "));
        Assertions.assertEquals(1, params.size());

    }

    @Test
    public void excludeColumnTest() {
        QueryBuilder queryBuilder = SQL.query(Computer.class).excludeColumn(Computer::getMainframeId);
        String sql = queryBuilder.getSql();
        String selectColumn = sql.substring(0, sql.indexOf(" from "));
        String excludeColumn = SqlBuilderUtils.getColumn(Computer::getMainframeId);
        Assertions.assertFalse(selectColumn.contains(excludeColumn));
        assertPlaceholderCount(queryBuilder);
    }

    @Test
    public void withMVColumnTest() {

        String mvColumn = SqlBuilderUtils.getColumn(Computer::getUserList);

        QueryBuilder queryBuilder = SQL.query(Computer.class);
        String sql = queryBuilder.getSql();
        String selectColumn = sql.substring(0, sql.indexOf(" from "));
        Assertions.assertFalse(selectColumn.contains(mvColumn));

        queryBuilder = SQL.query(Computer.class).withMVColumn(Computer::getUserList);
        sql = queryBuilder.getSql();
        selectColumn = sql.substring(0, sql.indexOf(" from "));
        Assertions.assertFalse(selectColumn.contains(mvColumn));
        Assertions.assertTrue(queryBuilder.getMultiValColumn().size() == 1 && queryBuilder.getMultiValColumn().contains(mvColumn));
        assertPlaceholderCount(queryBuilder);
    }

    @Test
    public void groupByTest() {

        QueryBuilder queryBuilder = SQL.query(Computer.class).groupBy(Computer::getBrand);
        String sql = queryBuilder.getSql();
        int groupByIdx = sql.indexOf(" group by ");
        Assertions.assertTrue(groupByIdx > 0);

        String groupExp = sql.substring(groupByIdx);
        String groupColumn = SqlBuilderUtils.getColumn(Computer::getBrand);

        Assertions.assertTrue(groupExp.contains(groupColumn));
        assertPlaceholderCount(queryBuilder);
    }

    @Test
    public void havingTest() {
        QueryBuilder queryBuilder = SQL.query(Computer.class)
                .having(builder -> builder.eq(Computer::getBrand, "0").ne(Computer::getMainframeId, "b"));
        String sql = queryBuilder.getSql();
        int havingByIdx = sql.indexOf(" having ");
        Assertions.assertTrue(havingByIdx > 0);

        String havingExp = sql.substring(havingByIdx);

        Assertions.assertEquals(havingExp, " having brand = ? and mainframe_id <> ?");
        assertPlaceholderCount(queryBuilder);
    }

    @Test
    public void orderByTest() {

        QueryBuilder queryBuilder = SQL.query(Computer.class).orderBy(Computer::getBrand);
        String sql = queryBuilder.getSql();
        int orderByIdx = sql.indexOf(" order by ");
        Assertions.assertTrue(orderByIdx > 0);

        String orderExp = sql.substring(orderByIdx);
        String orderColumn = SqlBuilderUtils.getColumn(Computer::getBrand);

        Assertions.assertTrue(orderExp.contains(orderColumn));
        assertPlaceholderCount(queryBuilder);
    }

    @Test
    public void orderByTest2() {

        QueryBuilder queryBuilder = SQL.query(Computer.class).orderBy(Computer::getBrand).andOrderByAsc(Computer::getModel);
        String sql = queryBuilder.getSql();
        int orderByIdx = sql.indexOf(" order by ");
        Assertions.assertTrue(orderByIdx > 0);

        String orderExp = sql.substring(orderByIdx);

        Assertions.assertEquals(orderExp, " order by brand,model asc");
        assertPlaceholderCount(queryBuilder);
    }


    @Test
    public void comparisonAndRangeOperatorsProduceExpectedSql() {

        ExampleEntity exampleEntity = new ExampleEntity();
        exampleEntity.setId(1L);
        exampleEntity.setString("str");

        QueryBuilder builder = SQL.query(ExampleEntity.class)
                .eq(ExampleEntity::getId, 1L)
                .eq(exampleEntity::getId)
                .eq("pk_id", 2L)
                .ne(ExampleEntity::getString, "ne")
                .ne(exampleEntity::getString)
                .ne("string", "str")
                .ge(ExampleEntity::getId, 11L)
                .ge(exampleEntity::getId)
                .ge("pk_id", 12L)
                .gt(ExampleEntity::getId, 11L)
                .gt(exampleEntity::getId)
                .gt("pk_id", 12L)
                .lt(ExampleEntity::getId, 11L)
                .lt(exampleEntity::getId)
                .lt("pk_id", 12L)
                .le(ExampleEntity::getId, 11L)
                .le(exampleEntity::getId)
                .le("pk_id", 12L)
                .isNull(ExampleEntity::getString)
                .isNull(exampleEntity::getString)
                .isNull("pk_id")
                .isNotNull(ExampleEntity::getString)
                .isNotNull(exampleEntity::getString)
                .isNotNull("string")
                .between(ExampleEntity::getId, 1L, 2L)
                .between(exampleEntity::getId, () -> 3L, () -> 4L)
                .between("pk_id", 5L, 6L)
                .notBetween(ExampleEntity::getId, 7L, 8L)
                .notBetween("pk_id", 9L, 10L);
        builder.ignorePermission();

        String sql = builder.getSql();
        String where = sql.substring(sql.indexOf(" where "));

        Assertions.assertEquals(" where pk_id = ? and pk_id = ? and pk_id = ?"
                + " and string <> ? and string <> ? and string <> ?"
                + " and pk_id >= ? and pk_id >= ? and pk_id >= ?"
                + " and pk_id > ? and pk_id > ? and pk_id > ?"
                + " and pk_id < ? and pk_id < ? and pk_id < ?"
                + " and pk_id <= ? and pk_id <= ? and pk_id <= ?"
                + " and string is null and string is null and pk_id is null"
                + " and string is not null and string is not null and string is not null"
                + " and pk_id between ? and ? and pk_id between ? and ? and pk_id between ? and ?"
                + " and pk_id not between ? and ? and pk_id not between ? and ?", where);
        Assertions.assertEquals(28, builder.getParam().size());
        assertPlaceholderCount(builder);
    }

    @Test
    public void betweenDegradesWhenOnlyOneBoundIsPresent() {

        QueryBuilder builder = SQL.query(ExampleEntity.class)
                .between(ExampleEntity::getId, null, 10L)
                .notBetween(ExampleEntity::getId, 10L, null)
                .between(ExampleEntity::getId, (Object) null, (Object) null);
        builder.ignorePermission();

        String sql = builder.getSql();
        String where = sql.substring(sql.indexOf(" where "));

        Assertions.assertEquals(" where pk_id <= ? and pk_id < ?", where);
        Assertions.assertEquals(Arrays.asList(10L, 10L), builder.getParam());
        assertPlaceholderCount(builder);
    }

    @Test
    public void likeAndInOperatorsProduceExpectedSql() {

        ExampleEntity exampleEntity = new ExampleEntity();
        exampleEntity.setString("str_column");

        QueryBuilder builder = SQL.query(ExampleEntity.class)
                .like(ExampleEntity::getString, "a%b")
                .notLike("string", "c_d")
                .likeLeft(exampleEntity::getString)
                .likeRight(exampleEntity::getString)
                .notLike(ExampleEntity::getString, exampleEntity::getString)
                .like(ExampleEntity::getString, exampleEntity::getString)
                .in(ExampleEntity::getString, Arrays.asList("a", "b"))
                .notIn("string", Collections.singletonList("c"));
        builder.ignorePermission();

        String sql = builder.getSql();
        String where = sql.substring(sql.indexOf(" where "));

        Assertions.assertEquals(" where string like ? escape '/' and string not like ? escape '/'"
                + " and string like ? escape '/' and string like ? escape '/'"
                + " and string not like ? escape '/' and string like ? escape '/'"
                + " and string in (?,?) and string not in (?)", where);
        Assertions.assertEquals(Arrays.asList("%a/%b%", "%c/_d%", "%str/_column", "str/_column%",
                "%str/_column%", "%str/_column%", "a", "b", "c"), builder.getParam());
        assertPlaceholderCount(builder);
    }

    @Test
    public void likeEscapeCanBeDisabled() {

        QueryBuilder builder = SQL.query(ExampleEntity.class)
                .likeEscape(false)
                .like(ExampleEntity::getString, "a%b")
                .notLike(ExampleEntity::getString, "c_d");
        builder.ignorePermission();

        String sql = builder.getSql();
        String where = sql.substring(sql.indexOf(" where "));

        Assertions.assertEquals(" where string like ? and string not like ?", where);
        Assertions.assertEquals(Arrays.asList("%a%b%", "%c_d%"), builder.getParam());
        assertPlaceholderCount(builder);
    }

    @Test
    public void distinctAndOrderByProduceExpectedSql() {

        QueryBuilder builder = SQL.query(ExampleEntity.class)
                .distinct()
                .withColumn(ExampleEntity::getId)
                .orderByDesc(ExampleEntity::getId)
                .andOrderByDesc("pk_id")
                .andOrderByAsc("string");
        builder.ignorePermission();

        Assertions.assertEquals("select  distinct pk_id from t_nway order by pk_id desc,pk_id desc,string asc",
                builder.getSql());
        Assertions.assertEquals(0, builder.getParam().size());
        assertPlaceholderCount(builder);
    }

    @Test
    public void nestedOrAndConditionsProduceExpectedSql() {

        QueryBuilder builder = SQL.query(ExampleEntity.class)
                .eq(ExampleEntity::getId, 1L)
                .or(e -> e.eq(ExampleEntity::getId, 2L).ne(ExampleEntity::getId, 3L))
                .and(e -> e.eq(ExampleEntity::getId, 4L));
        builder.ignorePermission();

        String sql = builder.getSql();
        String where = sql.substring(sql.indexOf(" where "));

        Assertions.assertEquals(" where pk_id = ? or ( pk_id = ? and pk_id <> ?) and ( pk_id = ?)", where);
        Assertions.assertEquals(Arrays.asList(1L, 2L, 3L, 4L), builder.getParam());
        assertPlaceholderCount(builder);
    }

    @Test
    void groupSqlTest() {
        ExampleEntity exampleEntity = new ExampleEntity();

        exampleEntity.setString("strcolumn");

        QueryBuilder builder = SQL.query(ExampleEntity.class).withColumn(ExampleEntity::getString, ExampleEntity::getUtilDate)
                .isNull(ExampleEntity::getId)
                .groupBy(ExampleEntity::getString, ExampleEntity::getUtilDate)
//				.groupBy("string", "p_double")
                .having(e -> e.eq(exampleEntity::getString).isNotNull(exampleEntity::getUtilDate));
        ExampleEntity first = sqlExecutor.queryFirst(builder);
        Assertions.assertNull(first);
        assertPlaceholderCount(builder);
    }

    @Test
    public void noneParamQuery() {

        QueryBuilder queryBuilder = SQL.query(Pure.class)
                .isNull(Pure::getId)
                .isNotNull(Pure::getString);

        List<Pure> list = sqlExecutor.queryList(queryBuilder);
        Assertions.assertEquals(0, list.size());
        assertPlaceholderCount(queryBuilder);
    }

    @Test
    public void changeTable() {
        QueryBuilder queryBuilder = SQL.query(Pure.class)
                .isNull(Pure::getId)
                .isNotNull(Pure::getString);
        queryBuilder.setTableName(queryBuilder.getTableName()+ "_abc");

        try {
            sqlExecutor.queryList(queryBuilder);
            Assertions.fail("查询不存在的表应抛出 BadSqlGrammarException");
        } catch (BadSqlGrammarException e) {
            Assertions.assertTrue(e.getMessage().toLowerCase().contains("t_nway_abc"));
        }
    }

    @Data
    @Table("t_nway")
    public static class Pure {
        @Column(name = "pk_id", type = ColumnType.ID)
        private Integer id;
        private String string;
    }

    private int countQuestionMark(String str) {

        int count = 0;
        int length = str.length();

        for (int i = 0; i < length; i++) {
            if (str.charAt(i) == '?') {
                count++;
            }
        }
        return count;
    }

    private void assertPlaceholderCount(ISqlBuilder builder) {
        Assertions.assertEquals(countQuestionMark(builder.getSql()), builder.getParam().size(),
                "SQL 占位符数量应与参数数量一致");
    }
}
