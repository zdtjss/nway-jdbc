package com.nway.spring.jdbc.sql;

import com.nway.spring.jdbc.ExampleEntity;
import com.nway.spring.jdbc.SqlExecutor;
import com.nway.spring.jdbc.annotation.Column;
import com.nway.spring.jdbc.annotation.Table;
import com.nway.spring.jdbc.annotation.enums.ColumnType;
import com.nway.spring.jdbc.performance.entity.Computer;
import com.nway.spring.jdbc.sql.builder.BatchInsertBuilder;
import com.nway.spring.jdbc.sql.builder.BatchUpdateByIdBuilder;
import com.nway.spring.jdbc.sql.builder.BatchUpdateBuilder;
import com.nway.spring.jdbc.sql.builder.DeleteBuilder;
import com.nway.spring.jdbc.sql.builder.ISqlBuilder;
import com.nway.spring.jdbc.sql.builder.InsertBuilder;
import com.nway.spring.jdbc.sql.builder.QueryBuilder;
import com.nway.spring.jdbc.sql.builder.SqlBuilderException;
import com.nway.spring.jdbc.sql.builder.SqlOperator;
import com.nway.spring.jdbc.sql.builder.UpdateBeanBuilder;
import com.nway.spring.jdbc.sql.builder.UpdateBuilder;
import com.nway.spring.jdbc.sql.fill.LocalDateTimeNow;
import com.nway.spring.jdbc.sql.function.SFunction;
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
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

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

    @Test
    public void updateBuilderValidatesAndBuildsSql() {
        Assertions.assertThrows(SqlBuilderException.class,
                () -> SQL.update(Plain.class).eq(Plain::getId, 1L).getSql());
        Assertions.assertThrows(SqlBuilderException.class,
                () -> SQL.update(Plain.class).ignoreInvalid(true).set(Plain::getName, null)
                        .eq(Plain::getId, 1L).getSql());

        SqlBuilderException noWhere = Assertions.assertThrows(SqlBuilderException.class,
                () -> SQL.update(Plain.class).set(Plain::getName, "x").getSql());
        Assertions.assertTrue(noWhere.getMessage().contains("必须指定 where 条件"));

        UpdateBuilder full = SQL.update(Plain.class).set(Plain::getName, "x").allowFullTable(true);
        Assertions.assertEquals("update t_plain set name = ?", full.getSql());
        Assertions.assertEquals(Collections.singletonList("x"), full.getParam());

        UpdateBuilder builder = SQL.update(Plain.class)
                .set(Plain::getName, "x")
                .set(Plain::getAge, 3)
                .increase(Plain::getAge)
                .eq(Plain::getId, 1L);
        Assertions.assertEquals("update t_plain set name = ?,age = ?,age = age + 1 where pk_id = ?", builder.getSql());
        Assertions.assertEquals(Arrays.asList("x", 3, 1L), builder.getParam());
        assertPlaceholderCount(builder);

        UpdateBuilder setNull = SQL.update(Plain.class).set(Plain::getName, null).eq(Plain::getId, 1L);
        Assertions.assertEquals("update t_plain set name = ? where pk_id = ?", setNull.getSql());
        Assertions.assertNull(setNull.getParam().get(0));

        Plain supplierBean = new Plain();
        supplierBean.setName("supplier-set");
        UpdateBuilder supplierSet = SQL.update(Plain.class).set(supplierBean::getName).eq(Plain::getId, 1L);
        Assertions.assertEquals("update t_plain set name = ? where pk_id = ?", supplierSet.getSql());
        Assertions.assertEquals(Arrays.asList("supplier-set", 1L), supplierSet.getParam());

        Assertions.assertThrows(SqlBuilderException.class, () -> SQL.update(Plain.class).setTableName("bad name"));
        UpdateBuilder renamed = SQL.update(Plain.class).set(Plain::getName, "x").eq(Plain::getId, 1L);
        renamed.setTableName("t_other");
        Assertions.assertEquals("update t_other set name = ? where pk_id = ?", renamed.getSql());
    }

    @Test
    public void updateBuilderAppliesUpdateFillColumns() {
        UpdateBuilder builder = SQL.update(FillPlain.class)
                .set(FillPlain::getName, "filled")
                .eq(FillPlain::getId, 5L);
        Assertions.assertEquals("update t_plain set update_time = ?,name = ? where pk_id = ?", builder.getSql());
        List<Object> params = builder.getParam();
        Assertions.assertEquals(3, params.size());
        Assertions.assertInstanceOf(LocalDateTime.class, params.get(0));
        Assertions.assertEquals("filled", params.get(1));
        Assertions.assertEquals(5L, params.get(2));
        assertPlaceholderCount(builder);
    }

    @Test
    public void deleteBuilderValidatesWhereAndSupportsLogicDelete() {
        SqlBuilderException noWhere = Assertions.assertThrows(SqlBuilderException.class,
                () -> SQL.delete(Plain.class).getSql());
        Assertions.assertTrue(noWhere.getMessage().contains("必须指定 where 条件"));

        DeleteBuilder full = SQL.delete(Plain.class).allowFullTable(true);
        Assertions.assertEquals("delete from t_plain", full.getSql());
        Assertions.assertTrue(full.getParam().isEmpty());

        DeleteBuilder plain = SQL.delete(Plain.class).eq(Plain::getId, 2L);
        Assertions.assertEquals("delete from t_plain where pk_id = ?", plain.getSql());
        Assertions.assertEquals(Collections.singletonList(2L), plain.getParam());

        DeleteBuilder logic = SQL.delete(LogicPlain.class).eq(LogicPlain::getId, 3L);
        Assertions.assertTrue(logic.getSql().startsWith("update t_plain set del_flag = ? where pk_id = ?"));
        List<Object> params = logic.getParam();
        Assertions.assertEquals(3, params.size());
        Assertions.assertEquals(Boolean.TRUE, params.get(0));
        Assertions.assertEquals(3L, params.get(1));
        Assertions.assertEquals(Boolean.FALSE, params.get(2));
        assertPlaceholderCount(logic);

        DeleteBuilder ignored = SQL.delete(LogicPlain.class).eq(LogicPlain::getId, 3L);
        ignored.ignorePermission();
        Assertions.assertTrue(ignored.getSql().startsWith("update t_plain set del_flag = ? where pk_id = ?"));
        Assertions.assertEquals(Arrays.asList(Boolean.TRUE, 3L), ignored.getParam());

        Assertions.assertThrows(SqlBuilderException.class, () -> SQL.delete(Plain.class).setTableName("bad;drop"));
    }

    @Test
    public void insertAndBatchInsertBuildersValidateInput() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> SQL.insert(Plain.class).use(null));
        Assertions.assertThrows(SqlBuilderException.class, () -> SQL.insert(Plain.class).getSql());
        SqlBuilderException empty = Assertions.assertThrows(SqlBuilderException.class,
                () -> SQL.insert(Plain.class).use(new Plain()).getSql());
        Assertions.assertTrue(empty.getMessage().contains("没有可写入的字段"));

        Plain plain = new Plain();
        plain.setId(10L);
        plain.setName("n");
        InsertBuilder insert = SQL.insert(Plain.class).use(plain);
        Assertions.assertEquals("insert into t_plain (pk_id,name) values (?,?)", insert.getSql());
        Assertions.assertEquals(insert.getSql(), insert.getSql());
        Assertions.assertEquals(Arrays.asList(10L, "n"), insert.getParam());
        assertPlaceholderCount(insert);

        Assertions.assertThrows(SqlBuilderException.class, () -> insert.setTableName("bad;table"));
        InsertBuilder renamed = SQL.insert(Plain.class).use(plain);
        renamed.setTableName("t_other");
        Assertions.assertEquals("insert into t_other (pk_id,name) values (?,?)", renamed.getSql());

        Assertions.assertThrows(SqlBuilderException.class, () -> SQL.batchInsert(Plain.class).use(null));
        Assertions.assertThrows(SqlBuilderException.class, () -> SQL.batchInsert(Plain.class).use(Collections.emptyList()));
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> SQL.batchInsert(Plain.class).use(Arrays.asList(new Plain(), null)));
        Assertions.assertThrows(SqlBuilderException.class,
                () -> SQL.batchInsert(Plain.class).use(Collections.singletonList(new Plain())));
        Assertions.assertThrows(SqlBuilderException.class, () -> SQL.batchInsert(Plain.class).getSql());

        Plain first = new Plain();
        first.setId(1L);
        first.setName("a");
        Plain second = new Plain();
        second.setId(2L);
        BatchInsertBuilder batch = SQL.batchInsert(Plain.class).use(Arrays.asList(first, second));
        Assertions.assertEquals("insert into t_plain (pk_id,name) values (?,?)", batch.getSql());
        Assertions.assertEquals(batch.getSql(), batch.getSql());
        List<Object> rows = batch.getParam();
        Assertions.assertEquals(2, rows.size());
        Assertions.assertArrayEquals(new Object[]{1L, "a"}, (Object[]) rows.get(0));
        Assertions.assertArrayEquals(new Object[]{2L, null}, (Object[]) rows.get(1));

        Assertions.assertThrows(SqlBuilderException.class, () -> batch.setTableName("bad table"));
        BatchInsertBuilder renamedBatch = SQL.batchInsert(Plain.class).use(Arrays.asList(first, second));
        renamedBatch.setTableName("t_other");
        Assertions.assertEquals("insert into t_other (pk_id,name) values (?,?)", renamedBatch.getSql());
    }

    @Test
    public void batchUpdateBuilderValidatesAndBuildsSql() {
        Plain row = new Plain();
        row.setId(1L);
        row.setName("n");
        row.setAge(2);

        Assertions.assertThrows(SqlBuilderException.class,
                () -> SQL.batchUpdate(Plain.class).columns(Plain::getName).getSql());
        Assertions.assertThrows(SqlBuilderException.class,
                () -> SQL.batchUpdate(Plain.class).columns(Plain::getName)
                        .use(Collections.emptyList()).getSql());
        SqlBuilderException noWhere = Assertions.assertThrows(SqlBuilderException.class,
                () -> SQL.batchUpdate(Plain.class).columns(Plain::getName)
                        .use(Collections.singletonList(row)).getSql());
        Assertions.assertTrue(noWhere.getMessage().contains("必须指定 where 条件"));

        BatchUpdateBuilder full = SQL.batchUpdate(Plain.class).columns(Plain::getName)
                .use(Collections.singletonList(row)).allowFullTable(true);
        Assertions.assertEquals("update t_plain set name = ?", full.getSql());
        Assertions.assertArrayEquals(new Object[]{"n"}, (Object[]) full.getParam().get(0));

        BatchUpdateBuilder byId = SQL.batchUpdate(Plain.class).columns(Plain::getName, Plain::getAge)
                .addCondition(Plain::getId, SqlOperator.EQ).use(Collections.singletonList(row));
        Assertions.assertEquals("update t_plain set name = ?,age = ? where pk_id = ?", byId.getSql());
        Assertions.assertEquals(1, byId.getParam().size());
        Assertions.assertArrayEquals(new Object[]{"n", 2, 1L}, (Object[]) byId.getParam().get(0));

        BatchUpdateBuilder nullConditions = SQL.batchUpdate(Plain.class).columns(Plain::getName)
                .addCondition(Plain::getAge, SqlOperator.IS_NULL)
                .addCondition(Plain::getName, SqlOperator.IS_NOT_NULL)
                .use(Collections.singletonList(row));
        Assertions.assertEquals("update t_plain set name = ? where age is null and name is not null",
                nullConditions.getSql());
        Assertions.assertArrayEquals(new Object[]{"n"}, (Object[]) nullConditions.getParam().get(0));

        Assertions.assertThrows(SqlBuilderException.class,
                () -> SQL.batchUpdate(Plain.class).setTableName("bad name"));
        BatchUpdateBuilder renamed = SQL.batchUpdate(Plain.class).columns(Plain::getName)
                .use(Collections.singletonList(row)).allowFullTable(true);
        renamed.setTableName("t_other");
        Assertions.assertEquals("update t_other set name = ?", renamed.getSql());

        Assertions.assertFalse(SQL.batchUpdate(Plain.class).columns(Plain::getName)
                .use(Collections.singletonList(row)).allowFullTable(true).isConditionOnId());
        Assertions.assertTrue(byId.isConditionOnId());
        Assertions.assertFalse(SQL.batchUpdate(Plain.class).columns(Plain::getName)
                .addCondition(Plain::getId, SqlOperator.GE).use(Collections.singletonList(row)).isConditionOnId());
        Assertions.assertFalse(SQL.batchUpdate(Plain.class).columns(Plain::getName)
                .addCondition(Plain::getName, SqlOperator.EQ).use(Collections.singletonList(row)).isConditionOnId());
    }

    @Test
    public void batchUpdateBuilderHandlesDefaultColumnsFillPermissionAndMultiValueOnly() {
        FillPlain fillRow = new FillPlain();
        fillRow.setId(1L);
        fillRow.setName("f");
        BatchUpdateBuilder defaultColumns = SQL.batchUpdate(FillPlain.class)
                .addCondition(FillPlain::getId, SqlOperator.EQ).use(Collections.singletonList(fillRow));
        Assertions.assertEquals("update t_plain set name = ?,update_time = ? where pk_id = ?", defaultColumns.getSql());
        Object[] defaultParams = (Object[]) defaultColumns.getParam().get(0);
        Assertions.assertEquals(3, defaultParams.length);
        Assertions.assertEquals("f", defaultParams[0]);
        Assertions.assertInstanceOf(LocalDateTime.class, defaultParams[1]);
        Assertions.assertEquals(1L, defaultParams[2]);

        BatchUpdateBuilder explicitColumns = SQL.batchUpdate(FillPlain.class).columns(FillPlain::getName)
                .addCondition(FillPlain::getId, SqlOperator.EQ).use(Collections.singletonList(fillRow));
        Assertions.assertEquals("update t_plain set name = ? where pk_id = ?", explicitColumns.getSql());
        Assertions.assertArrayEquals(new Object[]{"f", 1L}, (Object[]) explicitColumns.getParam().get(0));

        LogicPlain logicRow = new LogicPlain();
        logicRow.setId(1L);
        logicRow.setName("l");
        BatchUpdateBuilder logic = SQL.batchUpdate(LogicPlain.class).columns(LogicPlain::getName)
                .addCondition(LogicPlain::getId, SqlOperator.EQ).use(Collections.singletonList(logicRow));
        Assertions.assertTrue(logic.getSql().startsWith("update t_plain set name = ? where pk_id = ? and del_flag = ?"));
        Assertions.assertArrayEquals(new Object[]{"l", 1L, Boolean.FALSE},
                (Object[]) logic.getParam().get(0));

        MvPlain mvRow = new MvPlain();
        mvRow.setId(1L);
        mvRow.setTags(Arrays.asList("a"));
        BatchUpdateBuilder mvOnly = SQL.batchUpdate(MvPlain.class).columns(MvPlain::getTags)
                .addCondition(MvPlain::getId, SqlOperator.EQ).use(Collections.singletonList(mvRow));
        Assertions.assertEquals(Collections.singletonList("tag"), mvOnly.getColumns());
        Assertions.assertFalse(mvOnly.hasUpdateColumns());
        Assertions.assertThrows(SqlBuilderException.class, mvOnly::getSql);
        Assertions.assertEquals(Collections.singletonList(mvRow), mvOnly.getData());
    }

    @Test
    public void batchUpdateByIdBuilderValidatesAndBuildsSql() {
        Plain row = new Plain();
        row.setId(1L);
        row.setName("n");
        row.setAge(2);

        Assertions.assertThrows(SqlBuilderException.class,
                () -> new BatchUpdateByIdBuilder(Plain.class).columns(Plain::getName).getSql());
        Assertions.assertThrows(SqlBuilderException.class,
                () -> new BatchUpdateByIdBuilder(Plain.class).columns(Plain::getName)
                        .use(Collections.emptyList()).getSql());

        BatchUpdateByIdBuilder builder = new BatchUpdateByIdBuilder(Plain.class)
                .columns(Plain::getName, Plain::getAge).use(Collections.singletonList(row));
        Assertions.assertEquals("update t_plain set name = ?,age = ? where pk_id = ?", builder.getSql());
        Assertions.assertEquals(1, builder.getParam().size());
        Assertions.assertArrayEquals(new Object[]{"n", 2, 1L}, (Object[]) builder.getParam().get(0));

        BatchUpdateByIdBuilder supplierColumns = new BatchUpdateByIdBuilder(Plain.class)
                .columns(row::getName).use(Collections.singletonList(row));
        Assertions.assertEquals("update t_plain set name = ? where pk_id = ?", supplierColumns.getSql());
        Assertions.assertArrayEquals(new Object[]{"n", 1L}, (Object[]) supplierColumns.getParam().get(0));

        Plain missingId = new Plain();
        missingId.setName("no-id");
        BatchUpdateByIdBuilder noId = new BatchUpdateByIdBuilder(Plain.class)
                .columns(Plain::getName).use(Collections.singletonList(missingId));
        SqlBuilderException noIdEx = Assertions.assertThrows(SqlBuilderException.class, noId::getSql);
        Assertions.assertTrue(noIdEx.getMessage().contains("主键为空"));

        BatchUpdateByIdBuilder badColumn = new BatchUpdateByIdBuilder(Plain.class)
                .columns("not_exist").use(Collections.singletonList(row));
        SqlBuilderException badColumnEx = Assertions.assertThrows(SqlBuilderException.class, badColumn::getSql);
        Assertions.assertTrue(badColumnEx.getMessage().contains("未映射"));

        MvPlain mvRow = new MvPlain();
        mvRow.setId(1L);
        mvRow.setName("m");
        mvRow.setTags(Arrays.asList("a"));
        BatchUpdateByIdBuilder defaultColumns = new BatchUpdateByIdBuilder(MvPlain.class)
                .use(Collections.singletonList(mvRow));
        Assertions.assertEquals("update t_plain set name = ? where pk_id = ?", defaultColumns.getSql());
        Assertions.assertArrayEquals(new Object[]{"m", 1L}, (Object[]) defaultColumns.getParam().get(0));

        BatchUpdateByIdBuilder onlyMv = new BatchUpdateByIdBuilder(MvPlain.class)
                .columns(MvPlain::getTags).use(Collections.singletonList(mvRow));
        Assertions.assertFalse(onlyMv.hasUpdateColumns());
        Assertions.assertThrows(SqlBuilderException.class, onlyMv::getSql);

        LogicPlain logicRow = new LogicPlain();
        logicRow.setId(1L);
        logicRow.setName("l");
        BatchUpdateByIdBuilder logic = new BatchUpdateByIdBuilder(LogicPlain.class)
                .columns(LogicPlain::getName).use(Collections.singletonList(logicRow));
        Assertions.assertTrue(logic.getSql().startsWith("update t_plain set name = ? where pk_id = ? and del_flag = ?"));
        Assertions.assertArrayEquals(new Object[]{"l", 1L, Boolean.FALSE},
                (Object[]) logic.getParam().get(0));

        Assertions.assertThrows(SqlBuilderException.class,
                () -> new BatchUpdateByIdBuilder(Plain.class).setTableName("bad name"));
        BatchUpdateByIdBuilder renamed = new BatchUpdateByIdBuilder(Plain.class)
                .columns(Plain::getName).use(Collections.singletonList(row));
        renamed.setTableName("t_other");
        Assertions.assertEquals("update t_other set name = ? where pk_id = ?", renamed.getSql());
    }

    @Test
    public void updateBeanBuilderValidatesColumnsAndIsIdempotent() {
        Plain bean = new Plain();
        bean.setId(1L);
        bean.setName("n");

        UpdateBeanBuilder builder = new UpdateBeanBuilder(Plain.class, bean).columns(Plain::getName);
        builder.eq(Plain::getId, 1L);
        Assertions.assertTrue(builder.hasUpdateColumns());
        Assertions.assertEquals("update t_plain set name = ? where pk_id = ?", builder.getSql());
        Assertions.assertEquals("update t_plain set name = ? where pk_id = ?", builder.getSql());
        Assertions.assertEquals(Arrays.asList("n", 1L), builder.getParam());

        UpdateBeanBuilder unknown = new UpdateBeanBuilder(Plain.class, bean).columns("not_exist");
        Assertions.assertThrows(SqlBuilderException.class, unknown::getSql);

        Plain empty = new Plain();
        empty.setId(1L);
        UpdateBeanBuilder noColumns = new UpdateBeanBuilder(Plain.class, empty).columns(Plain::getName);
        Assertions.assertFalse(noColumns.hasUpdateColumns());
        Assertions.assertThrows(SqlBuilderException.class, noColumns::getSql);

        UpdateBeanBuilder byObject = new UpdateBeanBuilder(bean);
        byObject.eq(Plain::getId, 1L);
        Assertions.assertTrue(byObject.hasUpdateColumns());
        Assertions.assertEquals("update t_plain set name = ? where pk_id = ?", byObject.getSql());
        Assertions.assertEquals(Arrays.asList("n", 1L), byObject.getParam());
    }

    @Test
    public void stringAndSupplierConditionOverloadsProduceExpectedSql() {
        ExampleEntity exampleEntity = new ExampleEntity();
        exampleEntity.setString("abc");

        QueryBuilder builder = SQL.query(ExampleEntity.class)
                .like("string", "a_b")
                .likeLeft("string", "left%")
                .likeRight("string", "right_")
                .notLike("string", 123)
                .like(ExampleEntity::getString, () -> "sup%")
                .notLike(ExampleEntity::getString, () -> "nsup_")
                .likeLeft(ExampleEntity::getString, () -> "lsup_")
                .likeRight(ExampleEntity::getString, () -> "rsup")
                .likeLeft(exampleEntity::getString)
                .likeRight(exampleEntity::getString)
                .notLike(exampleEntity::getString);
        builder.ignorePermission();

        String sql = builder.getSql();
        String where = sql.substring(sql.indexOf(" where "));
        Assertions.assertEquals(" where string like ? escape '/' and string like ? escape '/'"
                + " and string like ? escape '/' and string not like ? escape '/'"
                + " and string like ? escape '/' and string not like ? escape '/'"
                + " and string like ? escape '/' and string like ? escape '/'"
                + " and string like ? escape '/' and string like ? escape '/'"
                + " and string not like ? escape '/'", where);
        Assertions.assertEquals(Arrays.asList("%a/_b%", "%left/%", "right/_%", "%123%",
                "%sup/%%", "%nsup/_%", "%lsup/_", "rsup%", "%abc", "abc%", "%abc%"), builder.getParam());
        assertPlaceholderCount(builder);
    }

    @Test
    public void supplierBetweenOverloadsProduceExpectedSql() {
        ExampleEntity exampleEntity = new ExampleEntity();
        exampleEntity.setId(9L);

        QueryBuilder builder = SQL.query(ExampleEntity.class)
                .between(ExampleEntity::getId, () -> 1L, () -> 2L)
                .between("pk_id", () -> 3L, () -> 4L)
                .notBetween("pk_id", () -> 5L, () -> 6L)
                .notBetween(ExampleEntity::getId, () -> 7L, () -> 8L)
                .between(exampleEntity::getId, () -> 9L, () -> 10L)
                .notBetween(exampleEntity::getId, () -> 11L, () -> 12L);
        builder.ignorePermission();

        String sql = builder.getSql();
        String where = sql.substring(sql.indexOf(" where "));
        Assertions.assertEquals(" where pk_id between ? and ? and pk_id between ? and ?"
                + " and pk_id not between ? and ? and pk_id not between ? and ?"
                + " and pk_id between ? and ? and pk_id not between ? and ?", where);
        Assertions.assertEquals(Arrays.asList(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L, 11L, 12L),
                builder.getParam());
        assertPlaceholderCount(builder);
    }

    @Test
    public void appendConditionSupportsScalarCollectionAndArrayValues() {
        QueryBuilder builder = SQL.query(ExampleEntity.class);
        builder.appendCondition(null);
        builder.appendCondition(new WhereCondition("", "ignored"));
        builder.appendCondition(new WhereCondition("pk_id = ?", 1L));
        builder.appendCondition(new WhereCondition("pk_id in (?,?)", Arrays.asList(2L, 3L)));
        builder.appendCondition(new WhereCondition("pk_id in (?,?)", new Object[]{4L, 5L}));
        builder.ignorePermission();

        String sql = builder.getSql();
        Assertions.assertTrue(sql.contains("pk_id = ?"));
        Assertions.assertTrue(sql.contains("pk_id in (?,?)"));
        Assertions.assertEquals(Arrays.asList(1L, 2L, 3L, 4L, 5L), builder.getParam());
        assertPlaceholderCount(builder);
    }

    @Test
    public void getParamInitializesPermissionBeforeSql() {
        QueryBuilder builder = SQL.query(Computer.class);
        List<Object> params = builder.getParam();
        Assertions.assertEquals(2, params.size());
        String sql = builder.getSql();
        Assertions.assertTrue(sql.contains("( production_date <> ? or keyboard_id <> ? )"));
        Assertions.assertEquals(2, builder.getParam().size());
        Assertions.assertEquals(2, params.size());
        Assertions.assertEquals(sql, builder.getSql());
    }

    @Test
    public void mvInValidatesParamsAndMultipleConditionsAreIdempotent() {
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> SQL.query(ExampleEntity.class).mvIn(ExampleEntity::getMv, null));

        QueryBuilder builder = SQL.query(ExampleEntity.class)
                .mvIn(ExampleEntity::getMv, Arrays.asList("a", "b"))
                .mvIn(ExampleEntity::getMv2, Collections.singletonList("c"));
        builder.ignorePermission();
        String sql = builder.getSql();
        Assertions.assertEquals(sql, builder.getSql());
        Assertions.assertTrue(sql.contains(" from t_nway t0"));
        Assertions.assertTrue(sql.contains("exists (select 1 from t_nway_mv t1 where t1.fk = t0.pk_id and t1.mv in (?,?))"));
        Assertions.assertTrue(sql.contains("exists (select 1 from t_nway_mv2 t2 where t2.fk = t0.pk_id and t2.mv2 in (?))"));
        Assertions.assertEquals(Arrays.asList("a", "b", "c"), builder.getParam());
        assertPlaceholderCount(builder);

        QueryBuilder empty = SQL.query(ExampleEntity.class)
                .mvIn(ExampleEntity::getMv, Collections.emptyList());
        empty.ignorePermission();
        Assertions.assertTrue(empty.getSql().contains("1 = 0"));
        Assertions.assertEquals(0, empty.getParam().size());

        QueryBuilder ignored = SQL.query(ExampleEntity.class).ignoreInvalid(true)
                .mvIn(ExampleEntity::getMv, Collections.emptyList());
        ignored.ignorePermission();
        Assertions.assertFalse(ignored.getSql().contains("exists"));
        Assertions.assertEquals(0, ignored.getParam().size());
    }

    @Test
    public void queryBuilderOrderingGroupingAndColumnVariants() {
        QueryBuilder builder = SQL.query(ExampleEntity.class)
                .withColumn("pk_id", "string")
                .excludeColumn(ExampleEntity::getString)
                .groupBy("pk_id", "string")
                .orderBy("pk_id", "string")
                .andOrderByAsc("pk_id")
                .andOrderByDesc("string");
        builder.ignorePermission();
        Assertions.assertEquals("select pk_id,string from t_nway group by pk_id,string"
                + " order by pk_id,string,pk_id asc,string desc", builder.getSql());

        QueryBuilder excluded = SQL.query(ExampleEntity.class).excludeColumn(ExampleEntity::getString);
        excluded.ignorePermission();
        String excludedSql = excluded.getSql();
        Assertions.assertFalse(excludedSql.substring(0, excludedSql.indexOf(" from ")).contains("string"));

        QueryBuilder excludedByName = SQL.query(ExampleEntity.class).excludeColumn("string");
        excludedByName.ignorePermission();
        String excludedByNameSql = excludedByName.getSql();
        Assertions.assertFalse(excludedByNameSql.substring(0, excludedByNameSql.indexOf(" from ")).contains("string"));

        QueryBuilder descStrings = SQL.query(ExampleEntity.class).orderByDesc("pk_id", "string");
        descStrings.ignorePermission();
        Assertions.assertTrue(descStrings.getSql().endsWith(" order by pk_id desc,string desc"));

        QueryBuilder functionDesc = SQL.query(ExampleEntity.class)
                .orderBy(ExampleEntity::getId).andOrderByDesc(ExampleEntity::getString);
        functionDesc.ignorePermission();
        Assertions.assertTrue(functionDesc.getSql().endsWith(" order by pk_id,string desc"));

        QueryBuilder emptyClauses = SQL.query(ExampleEntity.class)
                .groupBy((String[]) null).groupBy(new String[0])
                .orderBy((String[]) null).orderBy(new String[0])
                .orderByDesc((String[]) null).orderByDesc(new String[0])
                .andOrderByAsc((String[]) null).andOrderByDesc((String[]) null);
        emptyClauses.ignorePermission();
        String emptySql = emptyClauses.getSql();
        Assertions.assertFalse(emptySql.contains(" group by "));
        Assertions.assertFalse(emptySql.contains(" order by "));

        @SuppressWarnings("unchecked")
        SFunction<ExampleEntity, Object>[] noFunctionColumns = new SFunction[0];
        QueryBuilder emptyFunctions = SQL.query(ExampleEntity.class)
                .groupBy(noFunctionColumns).orderBy(noFunctionColumns).orderByDesc(noFunctionColumns);
        emptyFunctions.ignorePermission();
        String emptyFunctionSql = emptyFunctions.getSql();
        Assertions.assertFalse(emptyFunctionSql.contains(" group by "));
        Assertions.assertFalse(emptyFunctionSql.contains(" order by "));

        QueryBuilder noHaving = SQL.query(ExampleEntity.class).having(e -> { });
        noHaving.ignorePermission();
        Assertions.assertFalse(noHaving.getSql().contains(" having "));
    }

    @Test
    public void inAndNotInSupportEmptyCollectionsNonListAndLargeBatches() {
        QueryBuilder emptyIn = SQL.query(ExampleEntity.class)
                .in(ExampleEntity::getId, Collections.emptyList());
        emptyIn.ignorePermission();
        Assertions.assertTrue(emptyIn.getSql().contains("1 = 0"));
        Assertions.assertEquals(0, emptyIn.getParam().size());

        QueryBuilder emptyNotIn = SQL.query(ExampleEntity.class)
                .notIn(ExampleEntity::getId, Collections.emptyList());
        emptyNotIn.ignorePermission();
        Assertions.assertTrue(emptyNotIn.getSql().contains("1 = 1"));
        Assertions.assertEquals(0, emptyNotIn.getParam().size());

        Set<Long> ids = new LinkedHashSet<>(Arrays.asList(1L, 2L, 3L));
        QueryBuilder setIn = SQL.query(ExampleEntity.class).in(ExampleEntity::getId, ids);
        setIn.ignorePermission();
        Assertions.assertTrue(setIn.getSql().contains("pk_id in (?,?,?)"));
        Assertions.assertEquals(Arrays.asList(1L, 2L, 3L), setIn.getParam());
        assertPlaceholderCount(setIn);

        List<Long> large = new ArrayList<>();
        for (long i = 0; i < 1001; i++) {
            large.add(i);
        }
        QueryBuilder largeNotIn = SQL.query(ExampleEntity.class).notIn(ExampleEntity::getId, large);
        largeNotIn.ignorePermission();
        String sql = largeNotIn.getSql();
        Assertions.assertTrue(sql.contains(") and pk_id not in (?)"));
        Assertions.assertEquals(1001, largeNotIn.getParam().size());
        assertPlaceholderCount(largeNotIn);
    }

    @Test
    public void ignoreInvalidSkipsAllConditionOverloads() {
        ExampleEntity entity = new ExampleEntity();
        QueryBuilder builder = SQL.query(ExampleEntity.class)
                .ignoreInvalid(true)
                .eq(entity::getId)
                .eq(ExampleEntity::getId, (Object) null)
                .eq("pk_id", null)
                .ne(entity::getId)
                .ne("pk_id", null)
                .ne(ExampleEntity::getId, (Object) null)
                .gt(entity::getId)
                .gt("pk_id", null)
                .gt(ExampleEntity::getId, (Object) null)
                .ge(entity::getId)
                .ge("pk_id", null)
                .ge(ExampleEntity::getId, (Object) null)
                .lt(entity::getId)
                .lt("pk_id", null)
                .lt(ExampleEntity::getId, (Object) null)
                .le(entity::getId)
                .le("pk_id", null)
                .le(ExampleEntity::getId, (Object) null)
                .like(() -> null)
                .like("string", null)
                .like(ExampleEntity::getString, (Object) null)
                .like(ExampleEntity::getString, () -> null)
                .notLike(() -> null)
                .notLike("string", (Object) null)
                .notLike(ExampleEntity::getString, (Object) null)
                .notLike(ExampleEntity::getString, () -> null)
                .likeLeft(() -> null)
                .likeLeft("string", null)
                .likeLeft(ExampleEntity::getString, (String) null)
                .likeLeft(ExampleEntity::getString, () -> null)
                .likeRight(() -> null)
                .likeRight("string", null)
                .likeRight(ExampleEntity::getString, (String) null)
                .likeRight(ExampleEntity::getString, () -> null)
                .between(ExampleEntity::getId, (Object) null, (Object) null)
                .between("pk_id", (Object) null, (Object) null)
                .between(ExampleEntity::getId, () -> null, () -> null)
                .between("pk_id", () -> null, () -> null)
                .notBetween(ExampleEntity::getId, (Object) null, (Object) null)
                .notBetween("pk_id", () -> null, () -> null)
                .in(ExampleEntity::getId, Collections.emptyList())
                .notIn(ExampleEntity::getId, Collections.emptyList())
                .in(ExampleEntity::getId, null)
                .notIn(ExampleEntity::getId, null)
                .in("pk_id", null)
                .notIn("pk_id", null)
                .mvIn(ExampleEntity::getMv, null);
        builder.ignorePermission();

        Assertions.assertFalse(builder.getSql().contains(" where "));
        Assertions.assertTrue(builder.getParam().isEmpty());
    }

    @Test
    public void inNullCollectionRespectsIgnoreInvalidDeepAndMessageContainsColumn() {
        IllegalArgumentException inEx = Assertions.assertThrows(IllegalArgumentException.class,
                () -> SQL.query(ExampleEntity.class).in(ExampleEntity::getId, null));
        Assertions.assertTrue(inEx.getMessage().contains("pk_id"));
        Assertions.assertTrue(inEx.getMessage().contains("in"));

        IllegalArgumentException notInEx = Assertions.assertThrows(IllegalArgumentException.class,
                () -> SQL.query(ExampleEntity.class).notIn(ExampleEntity::getId, null));
        Assertions.assertTrue(notInEx.getMessage().contains("pk_id"));
        Assertions.assertTrue(notInEx.getMessage().contains("notIn"));

        IllegalArgumentException mvInEx = Assertions.assertThrows(IllegalArgumentException.class,
                () -> SQL.query(ExampleEntity.class).mvIn(ExampleEntity::getMv, null));
        Assertions.assertTrue(mvInEx.getMessage().contains("mv"));
        Assertions.assertTrue(mvInEx.getMessage().contains("mvIn"));

        QueryBuilder ignored = SQL.query(ExampleEntity.class)
                .ignoreInvalidDeep(true)
                .in(ExampleEntity::getId, null)
                .notIn(ExampleEntity::getId, null)
                .in("pk_id", null)
                .notIn("pk_id", null)
                .mvIn(ExampleEntity::getMv, null);
        ignored.ignorePermission();
        Assertions.assertFalse(ignored.getSql().contains(" where "));
        Assertions.assertFalse(ignored.getSql().contains("exists"));
        Assertions.assertTrue(ignored.getParam().isEmpty());
    }

    @Test
    public void ignoreInvalidDeepFalseKeepsIgnoreInvalidSetting() {
        QueryBuilder builder = SQL.query(ExampleEntity.class)
                .ignoreInvalidDeep(true)
                .ignoreInvalidDeep(false)
                .eq(ExampleEntity::getString, null)
                .eq(ExampleEntity::getWwInt, "");
        builder.ignorePermission();
        String sql = builder.getSql();
        String where = sql.substring(sql.indexOf(" where "));
        Assertions.assertFalse(where.contains("string"));
        Assertions.assertTrue(where.contains("w_int"));
        assertPlaceholderCount(builder);
    }

    @Test
    public void buildersRejectInvalidTableName() {
        ISqlBuilder[] builders = {
                SQL.query(Plain.class),
                SQL.insert(Plain.class),
                SQL.batchInsert(Plain.class),
                SQL.update(Plain.class),
                new UpdateBeanBuilder(Plain.class, new Plain()),
                SQL.batchUpdate(Plain.class),
                new BatchUpdateByIdBuilder(Plain.class),
                SQL.delete(Plain.class)
        };
        for (ISqlBuilder builder : builders) {
            Assertions.assertThrows(SqlBuilderException.class,
                    () -> builder.setTableName("t_plain; drop table t_user"));
        }
    }

    @Data
    @Table("t_plain")
    public static class Plain {
        @Column(name = "pk_id", type = ColumnType.ID)
        private Long id;
        private String name;
        private Integer age;
    }

    @Data
    @Table("t_plain")
    public static class FillPlain {
        @Column(name = "pk_id", type = ColumnType.ID)
        private Long id;
        private String name;
        @Column(name = "update_time", fillStrategy = LocalDateTimeNow.class)
        private LocalDateTime updateTime;
    }

    @Data
    @Table("t_plain")
    public static class LogicPlain {
        @Column(name = "pk_id", type = ColumnType.ID)
        private Long id;
        private String name;
        @Column(name = "del_flag", fillStrategy = LogicFieldStrategy.class, permissionStrategy = LogicFieldStrategy.class)
        private Boolean deleted;
    }

    @Data
    @Table("t_plain")
    public static class MvPlain {
        @Column(name = "pk_id", type = ColumnType.ID)
        private Long id;
        private String name;
        @Column(name = "tag", type = ColumnType.MULTI_VALUE)
        private List<String> tags;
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
