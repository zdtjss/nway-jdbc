/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.nway.spring.jdbc;

import com.nway.spring.jdbc.bean.BeanHandler;
import com.nway.spring.jdbc.bean.BeanListHandler;
import com.nway.spring.jdbc.bean.processor.BeanProcessor;
import com.nway.spring.jdbc.bean.processor.ColumnMapRowMapper;
import com.nway.spring.jdbc.bean.processor.DefaultBeanProcessor;
import com.nway.spring.jdbc.pagination.*;
import com.nway.spring.jdbc.sql.SQL;
import com.nway.spring.jdbc.sql.SqlBuilderUtils;
import com.nway.spring.jdbc.sql.SqlType;
import com.nway.spring.jdbc.sql.builder.*;
import com.nway.spring.jdbc.sql.fill.incrementer.IdWorker;
import com.nway.spring.jdbc.sql.function.SFunction;
import com.nway.spring.jdbc.sql.meta.MultiValueColumnInfo;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.IncorrectResultSizeDataAccessException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.jdbc.InvalidResultSetAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.SqlTypeValue;
import org.springframework.jdbc.core.StatementCreatorUtils;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.util.ClassUtils;
import org.springframework.util.CollectionUtils;
import org.springframework.util.ConcurrentReferenceHashMap;
import org.springframework.util.ObjectUtils;

import javax.sql.DataSource;
import java.io.Serializable;
import java.lang.reflect.Array;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 注意：
 * <p>
 * &nbsp;&nbsp;查询不到数据时：
 * <ul>
 * <li>queryBean 返回 null；</li>
 * <li>queryList 返回 size() == 0 的 List；</li>
 * <li>queryPage 返回 getTotal() == 0 的 Page。</li>
 * </ul>
 * <p>
 * 事务：本类不主动开启事务，insert/update/delete 及其多值字段的读写依赖调用方的事务边界
 * （与 JdbcTemplate 一致，会加入调用方已有事务）。为保证主表与多值子表的一致性，
 * 请在调用方通过 Spring 事务（如 @Transactional 或 TransactionTemplate）包裹。
 *
 * @author zdtjss@163.com
 * @since 2014-03-28
 */
public class SqlExecutor implements InitializingBean {

    private final Log logger = LogFactory.getLog(getClass());
    private volatile PaginationSupport paginationSupport;
    private JdbcTemplate jdbcTemplate;
    private DataSource dataSource;
    private BeanProcessor beanProcessor;

    private static final ColumnMapRowMapper COLUMN_MAP_ROW_MAPPER = new ColumnMapRowMapper();

    /**
     * 单次 IN 查询的最大 id 数量，超过时拆分查询，兼容 Oracle 的 1000 项限制
     */
    private static final int IN_BATCH_SIZE = 1000;

    /**
     * 是否在 debug 日志中输出参数值，默认 false（仅输出参数个数），避免敏感数据泄露
     */
    private boolean logParams = false;

    /**
     * Fast-path cache for Java class to JDBC SQL type mapping.
     * Uses soft references to avoid class loader leaks in hot-deploy environments.
     */
    private static final Map<Class<?>, Integer> SQL_TYPE_CACHE = new ConcurrentReferenceHashMap<>(32);

    public SqlExecutor() {
    }

    public SqlExecutor(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /**
     * @param sqlBuilder sqlBuilder
     * @return 受影响的行数
     */
    public int update(ISqlBuilder sqlBuilder) {
        String sql = sqlBuilder.getSql();
        Object[] params = sqlBuilder.getParam().toArray();
        logSql(sql);
        logParams(params);
        int update = jdbcTemplate.update(sql, params);
        if (logger.isDebugEnabled()) {
            logger.debug("update = " + update);
        }
        return update;
    }

    /**
     * 注意：多值字段遵循null忽略、empty清空的策略
     *
     * @param obj bean
     * @return 受影响的行数
     */
    public int updateById(Object obj) {
        return updateById(obj, new String[0]);
    }

    /**
     * 注意：多值字段遵循null忽略、empty清空的策略
     *
     * @param obj     bean
     * @param columns 需要更新的字段
     * @return 受影响的行数
     */
    @SafeVarargs
    public final <T, R> int updateById(Object obj, SFunction<T, R>... columns) {
        if (obj == null) {
            throw new IllegalArgumentException("更新对象不能为 null");
        }
        Class<?> beanClass = ClassUtils.getUserClass(obj);
        String[] columnArr = Arrays.stream(columns)
                .map(column -> SqlBuilderUtils.getColumn(beanClass, column)).toArray(String[]::new);
        return updateById(obj, columnArr);
    }

    /**
     * 注意：多值字段遵循null忽略、empty清空的策略
     *
     * @param obj     bean
     * @param columns 需要更新的字段
     * @return 受影响的行数
     */
    private int updateById(Object obj, String... columns) {
        if (obj == null) {
            throw new IllegalArgumentException("更新对象不能为 null");
        }
        Class<?> beanClass = ClassUtils.getUserClass(obj);
        Object id = SqlBuilderUtils.getIdValue(beanClass, obj);
        if (id == null) {
            throw new SqlBuilderException("更新失败：实体 " + beanClass.getName() + " 的主键不能为空");
        }
        UpdateBeanBuilder sqlBuilder = new UpdateBeanBuilder(beanClass, obj).columns(columns);
        sqlBuilder.eq(SqlBuilderUtils.getIdName(beanClass), id);
        if (!sqlBuilder.hasUpdateColumns()) {
            // 仅更新多值字段：主表没有需要 SET 的字段
            checkMultiValueOnlyUpdate(beanClass, columns);
            saveMultiValue(beanClass, Collections.singletonList(obj), columns, true);
            return 0;
        }
        int count = update(sqlBuilder);
        // 主表未更新成功时不写子表，避免产生孤儿数据；
        // 受影响行数为 0 还可能是数据未变化（如 MySQL useAffectedRows=true），需要用主键存在性兜底
        if (count > 0 || (hasSelectedMultiValue(beanClass, columns) && existById(beanClass, id))) {
            saveMultiValue(beanClass, Collections.singletonList(obj), columns, true);
        }
        return count;
    }

    /**
     * 按主键判断数据是否存在，用于区分「主表行不存在」与「更新未改变任何值」。
     * <p>
     * 直接走 count 查询，不依赖分页方言，避免未配置分页的数据库在 0 行更新时报错
     */
    private boolean existById(Class<?> beanClass, Object id) {
        String idName = SqlBuilderUtils.getIdName(beanClass);
        QueryBuilder queryBuilder = SQL.query(beanClass).withColumn(idName).eq(idName, id);
        return queryCount(buildPaginationCountSql(queryBuilder.getSql()), queryBuilder.getParam().toArray()) > 0;
    }

    private void checkMultiValueOnlyUpdate(Class<?> beanClass, String[] columns) {
        if (!hasSelectedMultiValue(beanClass, columns)) {
            throw new SqlBuilderException("更新失败，实体 " + beanClass.getName() + " 没有可更新的字段");
        }
    }

    private boolean hasSelectedMultiValue(Class<?> beanClass, String[] columns) {
        List<MultiValueColumnInfo> multiValueList = SqlBuilderUtils.getEntityInfo(beanClass).getMultiValue();
        if (multiValueList.isEmpty()) {
            return false;
        }
        if (columns == null || columns.length == 0) {
            return true;
        }
        Set<String> selected = new HashSet<>(Arrays.asList(columns));
        for (MultiValueColumnInfo columnInfo : multiValueList) {
            if (selected.contains(columnInfo.getColumnName())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 注意：此方法将更新所有字段，多值字段遵循null忽略、empty清空的策略
     *
     * @param objs beans
     * @return 实际成功的行数
     */
    public <T> int batchUpdateById(List<?> objs) {
        return batchUpdateById(objs, new String[0]);
    }

    /**
     * 注意：多值字段遵循null忽略、empty清空的策略
     *
     * @param objs    beans
     * @param columns 需要更新的字段
     * @return 实际成功的行数
     */
    @SafeVarargs
    public final <T, R> int batchUpdateById(List<?> objs, SFunction<T, R>... columns) {
        if (objs == null || objs.isEmpty()) {
            return 0;
        }
        Class<?> beanClass = ClassUtils.getUserClass(objs.get(0));
        String[] columnArr = Arrays.stream(columns)
                .map(column -> SqlBuilderUtils.getColumn(beanClass, column)).toArray(String[]::new);
        return batchUpdateById(objs, columnArr);
    }

    /**
     * 注意：多值字段遵循null忽略、empty清空的策略
     *
     * @param objs    beans
     * @param columns 需要更新的字段
     * @return 实际成功的行数
     */
    public int batchUpdateById(List<?> objs, String... columns) {
        if (objs == null || objs.isEmpty()) {
            return 0;
        }
        Class<?> beanClass = ClassUtils.getUserClass(objs.get(0));
        BatchUpdateByIdBuilder sqlBuilder = new BatchUpdateByIdBuilder(beanClass).columns(columns).use(objs);
        if (!sqlBuilder.hasUpdateColumns()) {
            // 仅更新多值字段：主表没有需要 SET 的字段
            checkMultiValueOnlyUpdate(beanClass, columns);
            saveMultiValue(beanClass, objs, columns, true);
            return 0;
        }
        String sql = sqlBuilder.getSql();
        List params = sqlBuilder.getParam();
        logSql(sql);
        logParams(params.toArray());
        // 先更新主表，再更新子表，避免主表失败后子表已被修改
        int[] effects = jdbcTemplate.batchUpdate(sql, params, params.isEmpty() ? new int[0] : getSqlType((Object[]) params.get(0)));
        int sum = sumEffect(effects);
        // 只为主表实际命中的行写子表，避免为不存在的记录写入孤儿子表数据
        List<?> updated = hasSelectedMultiValue(beanClass, columns)
                ? filterExisting(beanClass, objs, effects, true)
                : Collections.emptyList();
        if (!updated.isEmpty()) {
            saveMultiValue(beanClass, updated, columns, true);
        }
        if (logger.isDebugEnabled()) {
            logger.debug("rows: " + sum);
        }
        return sum;
    }

    /**
     * 注意：多值字段遵循null忽略、empty清空的策略。
     * 请谨慎使用本方法，因为where条件约束的数据可能是一个范围，此范围可能包含非预期数据。
     *
     * @param sqlBuilder sqlBuilder
     * @return 实际成功的行数
     */
    public int batchUpdate(ISqlBuilder sqlBuilder) {
        if (sqlBuilder instanceof BatchUpdateBuilder
                && !((BatchUpdateBuilder) sqlBuilder).hasUpdateColumns()) {
            BatchUpdateBuilder batchUpdateBuilder = (BatchUpdateBuilder) sqlBuilder;
            List<String> columns = batchUpdateBuilder.getColumns();
            checkMultiValueOnlyUpdate(batchUpdateBuilder.getBeanClass(),
                    columns.isEmpty() ? null : columns.toArray(new String[0]));
            saveMultiValue(batchUpdateBuilder.getBeanClass(), batchUpdateBuilder.getData(),
                    columns.isEmpty() ? null : columns.toArray(new String[0]), true);
            return 0;
        }
        String sql = sqlBuilder.getSql();
        List params = sqlBuilder.getParam();
        logSql(sql);
        logParams(params.toArray());
        int[] effects = jdbcTemplate.batchUpdate(sql, params, params.isEmpty() ? new int[0] : getSqlType((Object[]) params.get(0)));
        int sum = sumEffect(effects);
        if (sqlBuilder instanceof BatchUpdateBuilder) {
            BatchUpdateBuilder batchUpdateBuilder = (BatchUpdateBuilder) sqlBuilder;
            List<String> columns = batchUpdateBuilder.getColumns();
            String[] columnArr = columns.isEmpty() ? null : columns.toArray(new String[0]);
            if (hasSelectedMultiValue(batchUpdateBuilder.getBeanClass(), columnArr)) {
                // 只为主表实际命中的行写子表，避免为不存在的记录写入孤儿子表数据
                List<?> updated = filterExisting(batchUpdateBuilder.getBeanClass(), batchUpdateBuilder.getData(),
                        effects, batchUpdateBuilder.isConditionOnId());
                if (!updated.isEmpty()) {
                    saveMultiValue(batchUpdateBuilder.getBeanClass(), updated, columnArr, true);
                }
            }
        }
        if (logger.isDebugEnabled()) {
            logger.debug("rows: " + sum);
        }
        return sum;
    }

    /**
     * @param id        主键
     * @param beanClass 实体类型
     * @return 受影响的行数
     */
    public int deleteById(Serializable id, Class<?> beanClass) {
        if (id == null) {
            throw new SqlBuilderException("删除失败：主键不能为空");
        }
        DeleteBuilder sqlBuilder = new DeleteBuilder(beanClass);
        sqlBuilder.eq(SqlBuilderUtils.getIdName(beanClass), id);
        return update(sqlBuilder);
    }

    /**
     * @param sqlBuilder sqlBuilder
     * @return 受影响的行数
     */
    public int delete(ISqlBuilder sqlBuilder) {
        return update(sqlBuilder);
    }

    /**
     * @param ids       主键集合，为 null 或空集合时返回 0
     * @param beanClass 实体类型
     * @return 受影响的行数
     */
    public int batchDeleteById(Collection<? extends Serializable> ids, Class<?> beanClass) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        DeleteBuilder sqlBuilder = new DeleteBuilder(beanClass);
        sqlBuilder.in(SqlBuilderUtils.getIdName(beanClass), ids);
        return update(sqlBuilder);
    }

    public int insert(Object obj) {
        if (obj == null) {
            throw new IllegalArgumentException("插入对象不能为 null");
        }
        Class<?> beanClass = ClassUtils.getUserClass(obj);
        int count = update(SQL.insert(beanClass).use(obj));
        if (count > 0) {
            saveMultiValue(beanClass, Collections.singletonList(obj), null, false);
        }
        return count;
    }

    /**
     * @param objs 待插入的数据，为 null 或空集合时返回 0
     * @return 实际成功的行数（SUCCESS_NO_INFO 按 1 行统计，EXECUTE_FAILED 不计入）
     */
    public int batchInsert(List<?> objs) {
        if (objs == null || objs.isEmpty()) {
            return 0;
        }
        Class<?> beanClass = ClassUtils.getUserClass(objs.get(0));
        BatchInsertBuilder sqlBuilder = new BatchInsertBuilder(beanClass).use(objs);
        String sql = sqlBuilder.getSql();
        List params = sqlBuilder.getParam();
        logSql(sql);
        logParams(params.toArray());
        int count = sumEffect(jdbcTemplate.batchUpdate(sql, params));
        if (count > 0) {
            saveMultiValue(sqlBuilder.getBeanClass(), objs, null, false);
        }
        return count;
    }

    public <T> T queryById(Serializable id, Class<T> type) {
        if (id == null) {
            throw new SqlBuilderException("查询失败：主键不能为空");
        }
        ISqlBuilder queryBuilder = SQL.query(type).eq(SqlBuilderUtils.getIdName(type), id);
        String sql = queryBuilder.getSql();
        Object[] params = queryBuilder.getParam().toArray(new Object[0]);
        logSql(sql);
        logParams(params);
        return jdbcTemplate.query(sql, params, getSqlType(params), new BeanHandler<>(type, beanProcessor));
    }

    public <T> T queryById(Serializable id, Class<T> type, String... mvColNames) {
        QueryBuilder queryBuilder = SQL.query(type).eq(SqlBuilderUtils.getIdName(type), id);
        queryBuilder.withMVColumn(mvColNames);
        T bean = queryById(id, type);
        fillMultiValue(queryBuilder, Collections.singletonList(bean));
        return bean;
    }

    @SafeVarargs
    public final <T> T queryById(Serializable id, Class<T> type, SFunction<T, ?>... mvFields) {
        QueryBuilder queryBuilder = SQL.query(type).eq(SqlBuilderUtils.getIdName(type), id);
        queryBuilder.withMVColumn(mvFields);
        T bean = queryById(id, type);
        fillMultiValue(queryBuilder, Collections.singletonList(bean));
        return bean;
    }

    /**
     * @param sql   原生 SQL
     * @param type  实体类型
     * @param args  SQL 参数
     * @return 实体
     * @throws DataAccessException 数据访问异常
     */
    public <T> T queryBean(String sql, Class<T> type, Object... args) throws DataAccessException {
        logSql(sql);
        logParams(args);
        return jdbcTemplate.query(sql, args, getSqlType(args), new BeanHandler<>(type, beanProcessor));
    }

    /**
     * 基于分页原理减少数据扫描以提高查询性能，适用于从大量数据中通过非索引字段查询预期返回单行数据的情况。
     * <p>
     * 注意：但当满足查询条件的数据不止条时，返回的数据可能不是所预期的。适合用于查询最新的一条记录。
     *
     * @return 实体
     * @throws DataAccessException 数据访问异常
     */
    public <T> T queryFirst(ISqlBuilder sqlBuilder) throws DataAccessException {
        String sql = sqlBuilder.getSql();
        // 拷贝参数，避免分页参数污染 builder 内部的 param 列表
        List<Object> params = new ArrayList<>(Optional.ofNullable(sqlBuilder.getParam()).orElseGet(ArrayList::new));
        PageDialect pageDialect = getPaginationSupport().buildPaginationSql(sql, 1, 1);
        params.add(pageDialect.getFirstParam());
        params.add(pageDialect.getSecondParam());
        logSql(pageDialect.getSql());
        logParams(params);
        Object[] realParams = params.toArray();
        T bean = jdbcTemplate.query(pageDialect.getSql(), realParams, getSqlType(realParams), new BeanHandler<>(sqlBuilder.getBeanClass(), beanProcessor));
        fillMultiValue(sqlBuilder, Collections.singletonList(bean));
        return bean;
    }

    /**
     * 与{@link #queryFirst(ISqlBuilder)}的区别是，当查询到多条数据此方法将抛出异常
     *
     * @return 实体
     * @throws DataAccessException                    数据访问异常
     * @throws IncorrectResultSizeDataAccessException 查询到多条数据时
     */
    public <T> T queryOne(ISqlBuilder sqlBuilder) throws DataAccessException {
        String sql = sqlBuilder.getSql();
        // 拷贝参数，避免分页参数污染 builder 内部的 param 列表
        List<Object> params = new ArrayList<>(Optional.ofNullable(sqlBuilder.getParam()).orElseGet(ArrayList::new));
        // 最多查询2条  是为了提高性能的同时  当有多条符合条件时 程序可以抛出异常
        PageDialect pageDialect = getPaginationSupport().buildPaginationSql(sql, 1, 2);
        params.add(pageDialect.getFirstParam());
        params.add(pageDialect.getSecondParam());
        logSql(pageDialect.getSql());
        logParams(params);
        Object[] realParams = params.toArray();
        T bean = jdbcTemplate.query(pageDialect.getSql(), realParams, getSqlType(realParams), new BeanHandler<>(sqlBuilder.getBeanClass(), beanProcessor));
        fillMultiValue(sqlBuilder, Collections.singletonList(bean));
        return bean;
    }

    /**
     * @param <T>          实体类型
     * @param queryBuilder 查询构建器
     * @return 实体列表
     * @throws DataAccessException 数据访问异常
     */
    public <T> List<T> queryList(ISqlBuilder queryBuilder) throws DataAccessException {
        List<T> beanList = queryList(queryBuilder.getSql(), queryBuilder.getBeanClass(), queryBuilder.getParam().toArray());
        fillMultiValue(queryBuilder, beanList);
        return beanList;
    }

    /**
     * 查询列表数据后根据 key 的取值做map映射
     * <p>
     * 注意：当 key 重复时保留先出现的记录
     *
     * @param queryBuilder queryBuilder
     * @param key          返回值的key
     * @param <T>          实体类型
     * @param <R>          key 类型
     * @return Map
     */
    public <T, R> Map<R, T> queryListMap(ISqlBuilder queryBuilder, Function<T, R> key) {
        List<T> dataList = queryList(queryBuilder);
        return dataList.stream().collect(Collectors.toMap(key, Function.identity(), (first, second) -> first));
    }

    /**
     * @param ids  主键集合，为 null 或空集合时返回空列表
     * @param type 实体类型
     * @return 实体列表
     */
    public <T> List<T> queryList(Collection<? extends Serializable> ids, Class<T> type) {
        if (ids == null || ids.isEmpty()) {
            return new ArrayList<>(0);
        }
        ISqlBuilder queryBuilder = SQL.query(type).in(SqlBuilderUtils.getIdName(type), ids);
        return queryList(queryBuilder);
    }

    /**
     * 查询列表数据后根据 key 的取值做map映射
     * <p>
     * 注意：当 key 重复时保留先出现的记录
     *
     * @param ids   主键集合
     * @param type  实体类型
     * @param key   返回值的key
     * @param <T>   实体类型
     * @param <R>   key 类型
     * @return Map
     */
    public <T, R> Map<R, T> queryListMap(Collection<? extends Serializable> ids, Class<T> type, Function<T, R> key) {
        List<T> dataList = queryList(ids, type);
        return dataList.stream().collect(Collectors.toMap(key, Function.identity(), (first, second) -> first));
    }

    /**
     * @param <T>  实体类型
     * @param sql  原生 SQL
     * @param type 实体类型
     * @param args SQL 参数
     * @return 实体列表
     * @throws DataAccessException 数据访问异常
     */
    public <T> List<T> queryList(String sql, Class<T> type, Object... args) throws DataAccessException {
        logSql(sql);
        logParams(args);
        List<T> retVal = jdbcTemplate.query(sql, args, getSqlType(args), new BeanListHandler<>(type, beanProcessor));
        if (logger.isDebugEnabled()) {
            logger.debug("total = " + (retVal == null ? 0 : retVal.size()));
        }
        return retVal;
    }

    /**
     * @param <T>          实体类型
     * @param queryBuilder 查询构建器
     * @param page         当前页（&lt;=0 时查询全部）
     * @param pageSize     每页条数（&lt;=0 时查询全部）
     * @return 分页数据
     * @throws DataAccessException 数据访问异常
     */
    public <T> Page<T> queryPage(ISqlBuilder queryBuilder, int page, int pageSize)
            throws DataAccessException {
        Page<T> pageData = queryPage(queryBuilder.getSql(), queryBuilder.getParam().toArray(), page, pageSize, queryBuilder.getBeanClass());
        fillMultiValue(queryBuilder, pageData.getPageData());
        return pageData;
    }

    /**
     * @param <T>       实体类型
     * @param sql       原生 SQL
     * @param params    SQL 参数
     * @param page      当前页（&lt;=0 时查询全部）
     * @param pageSize  每页条数（&lt;=0 时查询全部）
     * @param beanClass 实体类型
     * @return 分页数据
     * @throws DataAccessException 数据访问异常
     */
    public <T> Page<T> queryPage(String sql, Object[] params, int page, int pageSize, Class<T> beanClass)
            throws DataAccessException {

        if (page <= 0 || pageSize <= 0) {
            List<T> all = queryList(sql, beanClass, params == null ? new Object[0] : params);
            return new Page<>(all, all.size(), 1, Math.max(all.size(), 1));
        }

        List<T> item = new ArrayList<>();

        String countSql = buildPaginationCountSql(sql);
        int totalCount = toIntCount(queryCount(countSql, params));

        if (totalCount != 0) {
            PageDialect pageDialect = getPaginationSupport().buildPaginationSql(sql, page, pageSize);
            int paramsLength = params == null ? 0 : params.length;
            Object[] realParam = new Object[paramsLength + 2];
            System.arraycopy(params == null ? new Object[0] : params, 0, realParam, 0, paramsLength);
            realParam[realParam.length - 2] = pageDialect.getFirstParam();
            realParam[realParam.length - 1] = pageDialect.getSecondParam();
            item = queryList(pageDialect.getSql(), beanClass, realParam);
        }

        return new Page<>(item, totalCount, page, pageSize);
    }

    /**
     * @param sql      查询数据的SQL
     * @param params   SQL参数
     * @param page     当前页（&lt;=0 时查询全部）
     * @param pageSize 每页条数（&lt;=0 时查询全部）
     * @return 分页数据
     * @throws DataAccessException 数据访问异常
     */
    public Page<Map<String, Object>> queryPage(String sql, Object[] params, int page, int pageSize)
            throws DataAccessException {

        if (page <= 0 || pageSize <= 0) {
            Object[] queryParams = params == null ? new Object[0] : params;
            List<Map<String, Object>> all = jdbcTemplate.query(sql, queryParams,
                    getSqlType(queryParams), COLUMN_MAP_ROW_MAPPER);
            return new Page<>(all, all.size(), 1, Math.max(all.size(), 1));
        }

        List<Map<String, Object>> item = new ArrayList<>();

        String countSql = buildPaginationCountSql(sql);

        int totalCount = toIntCount(queryCount(countSql, params));

        if (totalCount != 0) {
            PageDialect pageDialect = getPaginationSupport().buildPaginationSql(sql, page, pageSize);
            int paramsLength = params == null ? 0 : params.length;
            Object[] realParam = new Object[paramsLength + 2];
            System.arraycopy(params == null ? new Object[0] : params, 0, realParam, 0, paramsLength);
            realParam[realParam.length - 2] = pageDialect.getFirstParam();
            realParam[realParam.length - 1] = pageDialect.getSecondParam();
            logSql(pageDialect.getSql());
            logParams(realParam);
            item = jdbcTemplate.query(pageDialect.getSql(), realParam, getSqlType(realParam), COLUMN_MAP_ROW_MAPPER);
        }
        return new Page<>(item, totalCount, page, pageSize);
    }

    /**
     * @param queryBuilder lambda
     * @return 符合条件的数据量
     * @throws DataAccessException 数据访问异常
     */
    public int count(ISqlBuilder queryBuilder) throws DataAccessException {
        String sql = buildPaginationCountSql(queryBuilder.getSql());
        Object[] params = queryBuilder.getParam().toArray();
        logSql(sql);
        logParams(params);
        Long count = jdbcTemplate.query(sql, params, getSqlType(params), new LongResultSetExtractor(sql));
        return toIntCount(count == null ? 0L : count);
    }

    /**
     * 总数以 int 返回，超出 int 上限时明确提示，避免静默溢出成负数或错误页数
     *
     * @param count 数据库返回的总数
     * @return int 范围的总数
     */
    private int toIntCount(long count) {
        if (count > Integer.MAX_VALUE) {
            throw new SqlBuilderException("查询结果总数 " + count + " 超出 int 上限 " + Integer.MAX_VALUE
                    + "，分页总数无法表示，请缩小查询范围或改用原生 SQL 自行统计或优化表设计");
        }
        return (int) count;
    }

    /**
     * 基于分页原理，只查询符合条件的第1条数据，给数据库作为性能优化的提示
     *
     * @param queryBuilder queryBuilder
     * @return 是否存在
     */
    public boolean exist(ISqlBuilder queryBuilder) {
        // 不修改调用方传入的 builder，避免其后续复用查询时字段缺失
        PageDialect pageDialect = getPaginationSupport().buildPaginationSql(queryBuilder.getSql(), 1, 1);
        Object[] params = Optional.ofNullable(queryBuilder.getParam()).orElse(new ArrayList<>(0)).toArray();
        Object[] realParam = new Object[params.length + 2];
        System.arraycopy(params, 0, realParam, 0, params.length);
        realParam[realParam.length - 2] = pageDialect.getFirstParam();
        realParam[realParam.length - 1] = pageDialect.getSecondParam();
        String sql = pageDialect.getSql();
        logSql(sql);
        logParams(realParam);
        return Boolean.TRUE.equals(jdbcTemplate.query(sql, realParam, getSqlType(realParam), ResultSet::next));
    }

    /**
     * 采用“子查询包裹”的保守策略生成 count SQL，避免大小写、函数型 ORDER BY、
     * GROUP BY、DISTINCT、字符串字面量等场景下的字符串解析错误。
     *
     * @param sql 原SQL
     * @return count SQL
     */
    private String buildPaginationCountSql(String sql) {
        String countTarget = stripTrailingOrderBy(sql);
        return "select count(*) from (" + countTarget + ") nway_count";
    }

    /**
     * 去除最外层的 order by 子句（忽略引号、注释、括号内的内容），
     * 其他情况直接交给子查询包裹，保证 count 语义正确。
     */
    private String stripTrailingOrderBy(String sql) {
        if (sql == null || sql.trim().isEmpty()) {
            throw new SqlBuilderException("分页查询的 SQL 不能为空");
        }
        char[] chars = sql.toCharArray();
        int depth = 0;
        int orderByIndex = -1;
        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;
        boolean inBacktick = false;
        boolean inLineComment = false;
        boolean inBlockComment = false;
        for (int i = 0; i < chars.length; i++) {
            char c = chars[i];
            char next = i + 1 < chars.length ? chars[i + 1] : '\0';
            if (inLineComment) {
                if (c == '\n' || c == '\r') {
                    inLineComment = false;
                }
                continue;
            }
            if (inBlockComment) {
                if (c == '*' && next == '/') {
                    inBlockComment = false;
                    i++;
                }
                continue;
            }
            if (inSingleQuote) {
                if (c == '\'') {
                    if (next == '\'') {
                        i++;
                    } else {
                        inSingleQuote = false;
                    }
                }
                continue;
            }
            if (inDoubleQuote) {
                if (c == '"') {
                    if (next == '"') {
                        i++;
                    } else {
                        inDoubleQuote = false;
                    }
                }
                continue;
            }
            if (inBacktick) {
                if (c == '`') {
                    inBacktick = false;
                }
                continue;
            }
            if (c == '\'') {
                inSingleQuote = true;
            } else if (c == '"') {
                inDoubleQuote = true;
            } else if (c == '`') {
                inBacktick = true;
            } else if (c == '-' && next == '-') {
                inLineComment = true;
                i++;
            } else if (c == '/' && next == '*') {
                inBlockComment = true;
                i++;
            } else if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth = Math.max(0, depth - 1);
            } else if (depth == 0 && matchesKeyword(chars, i, "order")) {
                int byIndex = skipWhitespace(chars, i + "order".length());
                if (matchesKeyword(chars, byIndex, "by")) {
                    orderByIndex = i;
                }
            }
        }
        String result = orderByIndex >= 0 ? sql.substring(0, orderByIndex) : sql;
        result = result.trim();
        while (result.endsWith(";")) {
            result = result.substring(0, result.length() - 1).trim();
        }
        return result;
    }

    private boolean matchesKeyword(char[] chars, int index, String keyword) {
        if (index < 0 || index + keyword.length() > chars.length) {
            return false;
        }
        for (int i = 0; i < keyword.length(); i++) {
            if (Character.toLowerCase(chars[index + i]) != keyword.charAt(i)) {
                return false;
            }
        }
        int before = index - 1;
        int after = index + keyword.length();
        return (before < 0 || !isIdentifierChar(chars[before]))
                && (after >= chars.length || !isIdentifierChar(chars[after]));
    }

    private boolean isIdentifierChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '$';
    }

    private int skipWhitespace(char[] chars, int index) {
        while (index < chars.length && Character.isWhitespace(chars[index])) {
            index++;
        }
        return index;
    }

    private void initPaginationSupport() {
        Connection conn = null;
        String databaseProductName;
        try {
            conn = dataSource.getConnection();
            databaseProductName = conn.getMetaData().getDatabaseProductName().toUpperCase();
        } catch (SQLException e) {
            throw new CannotGetJdbcConnectionException("访问数据库失败", e);
        } finally {
            if (conn != null) {
                DataSourceUtils.releaseConnection(conn, dataSource);
            }
        }
        if (databaseProductName.contains("ORACLE")) {
            this.paginationSupport = new OraclePaginationSupport();
        } else if (databaseProductName.contains("MYSQL")
                || databaseProductName.contains("MARIADB")) {
            this.paginationSupport = new MysqlPaginationSupport();
        } else if (databaseProductName.contains("H2")) {
            // H2 支持 MySQL 的 LIMIT 语法，便于无外部依赖的测试
            this.paginationSupport = new MysqlPaginationSupport();
        } else {
            throw new UnsupportedOperationException("暂不支持本数据库的分页操作，请实现com.nway.spring.jdbc.pagination.PaginationSupport接口，通过本类setPaginationSupport方法引入。");
        }
    }

    private long queryCount(String countSql, Object[] params) {
        logSql(countSql);
        logParams(params);
        Long count = jdbcTemplate.query(countSql, params, getSqlType(params), new LongResultSetExtractor(countSql));
        return count == null ? 0L : count;
    }

    @Override
    public void afterPropertiesSet() {
        if (jdbcTemplate == null) {
            jdbcTemplate = new JdbcTemplate(dataSource);
            jdbcTemplate.afterPropertiesSet();
        }
        if (beanProcessor == null) {
            beanProcessor = new DefaultBeanProcessor();
        }
        // 分页方言延迟到首次使用分页时探测，避免启动时强制连接数据库
    }

    public void setDataSource(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public JdbcTemplate getJdbcTemplate() {
        return jdbcTemplate;
    }

    public void setJdbcTemplate(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 首次调用时才探测数据库分页方言；不支持的数据库只影响分页相关方法
     */
    public PaginationSupport getPaginationSupport() {
        if (paginationSupport == null) {
            synchronized (this) {
                if (paginationSupport == null) {
                    initPaginationSupport();
                }
            }
        }
        return paginationSupport;
    }

    public void setPaginationSupport(PaginationSupport paginationSupport) {
        this.paginationSupport = paginationSupport;
    }

    public void setBeanProcessor(BeanProcessor beanProcessor) {
        this.beanProcessor = beanProcessor;
    }

    public BeanProcessor getBeanProcessor() {
        return beanProcessor;
    }

    /**
     * 是否在 debug 日志中输出参数值，默认 false，仅输出参数个数。
     * 开启后需自行确保不会输出密码等敏感信息。
     */
    public void setLogParams(boolean logParams) {
        this.logParams = logParams;
    }

    private static class LongResultSetExtractor implements ResultSetExtractor<Long> {
        private final String sql;

        LongResultSetExtractor(String sql) {
            this.sql = sql;
        }

        @Override
        public Long extractData(ResultSet rs) {
            try {
                return rs.next() ? rs.getLong(1) : 0L;
            } catch (SQLException e) {
                throw new InvalidResultSetAccessException("获取总数据量失败", sql, e);
            }
        }
    }

    private <T> void fillMultiValue(ISqlBuilder queryBuilder, List<T> beanList) {
        if (beanList == null || beanList.isEmpty() || (beanList.size() == 1 && beanList.get(0) == null)) {
            return;
        }
        List<String> multiValColumn = null;
        if (queryBuilder instanceof MultiValQueryBuilder) {
            multiValColumn = ((MultiValQueryBuilder) queryBuilder).getMultiValColumn();
        }
        if (CollectionUtils.isEmpty(multiValColumn)) {
            return;
        }
        Class<T> type = queryBuilder.getBeanClass();
        List<MultiValueColumnInfo> multiValueList = SqlBuilderUtils.getEntityInfo(type).getMultiValue();
        if (multiValueList.isEmpty()) {
            return;
        }
        for (MultiValueColumnInfo columnInfo : multiValueList) {
            String columnName = columnInfo.getColumnName();
            if (!multiValColumn.contains(columnName)) {
                continue;
            }

            // key 统一转字符串，避免主表 Integer 与子表 BIGINT 的 Long 类型不等导致取不到数据
            Map<String, T> rows = new LinkedHashMap<>(beanList.size());
            Map<String, Object> idValues = new LinkedHashMap<>(beanList.size());
            for (T bean : beanList) {
                if (bean == null) {
                    continue;
                }
                Object id = SqlBuilderUtils.getIdValue(type, bean);
                if (id == null) {
                    continue;
                }
                String key = String.valueOf(id);
                rows.put(key, bean);
                idValues.put(key, id);
            }
            if (rows.isEmpty()) {
                continue;
            }

            Map<String, List<Object>> group = new LinkedHashMap<>();
            List<Map.Entry<String, Object>> idEntries = new ArrayList<>(idValues.entrySet());
            for (int start = 0; start < idEntries.size(); start += IN_BATCH_SIZE) {
                List<Map.Entry<String, Object>> chunk = idEntries.subList(start, Math.min(start + IN_BATCH_SIZE, idEntries.size()));
                Object[] idValueArr = new Object[chunk.size()];
                StringBuilder subSql = new StringBuilder(64)
                        .append("select ").append(columnInfo.getFk()).append(",").append(columnName)
                        .append(" from ")
                        .append(columnInfo.getTable())
                        .append(" where ").append(columnInfo.getFk()).append(" in (");
                for (int i = 0; i < chunk.size(); i++) {
                    idValueArr[i] = chunk.get(i).getValue();
                    subSql.append(i == 0 ? "?" : ",?");
                }
                subSql.append(") order by ").append(columnInfo.getIdx());
                logSql(subSql.toString());
                logParams(idValueArr);
                List<Map<String, Object>> subVal = jdbcTemplate.queryForList(subSql.toString(), idValueArr);
                for (Map<String, Object> map : subVal) {
                    Object foreignKey = getIgnoreCase(map, columnInfo.getFk());
                    if (foreignKey == null) {
                        continue;
                    }
                    Object value = getIgnoreCase(map, columnName);
                    group.computeIfAbsent(String.valueOf(foreignKey), k -> new ArrayList<>()).add(value);
                }
            }
            for (Map.Entry<String, List<Object>> entry : group.entrySet()) {
                T bean = rows.get(entry.getKey());
                if (bean == null) {
                    // 类型/精度不一致时不反射赋值 null，跳过并记录告警
                    if (logger.isWarnEnabled()) {
                        logger.warn("多值字段 " + columnName + " 回填时未找到主键为 " + entry.getKey() + " 的实体，已跳过");
                    }
                    continue;
                }
                try {
                    columnInfo.getField().set(bean, entry.getValue());
                } catch (IllegalAccessException | IllegalArgumentException e) {
                    throw new SqlBuilderException("多值字段 " + columnName + " 回填失败", e);
                }
            }
        }
    }

    private Object getIgnoreCase(Map<String, Object> map, String key) {
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(key)) {
                return entry.getValue();
            }
        }
        return null;
    }

    /**
     * 认为每次保存都是全量的
     * <p>
     * null 代表不修改，empty 代表清空
     *
     * @param type               实体类型
     * @param beanList           实体列表
     * @param expectColumns      需要保存的多值字段，null 或空数组表示全部
     * @param deleteBeforeInsert 是否先删除已有子表数据
     * @param <T>                实体类型
     */
    protected <T> void saveMultiValue(Class<?> type, List<T> beanList, String[] expectColumns, boolean deleteBeforeInsert) {
        if (beanList == null || beanList.isEmpty()) {
            return;
        }
        List<MultiValueColumnInfo> multiValueList = SqlBuilderUtils.getEntityInfo(type).getMultiValue();
        if (multiValueList.isEmpty()) {
            return;
        }
        List<String> columns = expectColumns == null ? Collections.emptyList() : Arrays.asList(expectColumns);
        SqlType sqlType = deleteBeforeInsert ? SqlType.UPDATE : SqlType.INSERT;
        for (MultiValueColumnInfo columnInfo : multiValueList) {
            String columnName = columnInfo.getColumnName();
            // !columns.isEmpty() 是指有指定需要更新的字段名  !columns.contains(columnName) 多值字段不包含在指定更新的列内
            if (!columns.isEmpty() && !columns.contains(columnName)) {
                continue;
            }
            // 仅收集当前列实际有值的对象，删除时绝不能使用其他列的累计主键
            Map<Object, List<Object>> data = new LinkedHashMap<>();
            for (T bean : beanList) {
                if (bean == null) {
                    continue;
                }
                Object value = SqlBuilderUtils.getColumnValue(columnInfo, bean, sqlType);
                if (value == null) {
                    continue;
                }
                if (!(value instanceof List)) {
                    throw new SqlBuilderException("多值字段 " + columnName + " 的类型必须是 java.util.List");
                }
                Object fk = SqlBuilderUtils.getIdValue(type, bean);
                if (fk == null) {
                    throw new SqlBuilderException("多值字段保存失败：实体 " + type.getName() + " 的主键不能为空");
                }
                data.put(fk, (List) value);
            }
            if (data.isEmpty()) {
                continue;
            }

            if (deleteBeforeInsert) {
                List<Object> idList = new ArrayList<>(data.keySet());
                for (int start = 0; start < idList.size(); start += IN_BATCH_SIZE) {
                    List<Object> chunk = idList.subList(start, Math.min(start + IN_BATCH_SIZE, idList.size()));
                    StringBuilder delSql = new StringBuilder(64)
                            .append("delete from ")
                            .append(columnInfo.getTable())
                            .append(" where ").append(columnInfo.getFk()).append(" in (");
                    for (int i = 0; i < chunk.size(); i++) {
                        delSql.append(i == 0 ? "?" : ",?");
                    }
                    delSql.append(")");
                    Object[] idValueArr = chunk.toArray();
                    logSql(delSql.toString());
                    logParams(idValueArr);
                    try {
                        jdbcTemplate.update(delSql.toString(), idValueArr);
                    } catch (DataAccessException e) {
                        throw new SqlBuilderException("多值字段保存失败，子表：" + columnInfo.getTable(), e);
                    }
                }
            }

            StringBuilder insertSql = new StringBuilder(64)
                    .append("insert into ").append(columnInfo.getTable())
                    .append(" (").append(columnInfo.getKey()).append(",").append(columnInfo.getFk())
                    .append(",").append(columnName).append(",").append(columnInfo.getIdx()).append(") values (?,?,?,?)");

            // 聚合所有分组的数据，一次 batchUpdate 提交，减少数据库往返
            List<Object[]> allRows = new ArrayList<>();
            for (Map.Entry<Object, List<Object>> entry : data.entrySet()) {
                Collection<Object> entryValue = entry.getValue();
                // 空集合不操作  意思是empty集合是被删除的字段
                if (entryValue.isEmpty()) {
                    continue;
                }
                int idx = 0;
                for (Object bizVal : entryValue) {
                    allRows.add(new Object[]{IdWorker.getId(), entry.getKey(), bizVal, ++idx});
                }
            }
            if (!allRows.isEmpty()) {
                logSql(insertSql.toString());
                logParams(allRows);
                try {
                    jdbcTemplate.batchUpdate(insertSql.toString(), allRows);
                } catch (DataAccessException e) {
                    throw new SqlBuilderException("多值字段保存失败，子表：" + columnInfo.getTable(), e);
                }
            }
        }
    }

    private int sumEffect(int[] effects) {
        if (effects == null) {
            return 0;
        }
        int sum = 0;
        for (int effect : effects) {
            if (effect == Statement.SUCCESS_NO_INFO) {
                sum++;
            } else if (effect == Statement.EXECUTE_FAILED) {
                continue;
            } else if (effect > 0) {
                sum += effect;
            }
        }
        return sum;
    }

    /**
     * 按批处理的逐行结果筛选出主表确实存在的对象。
     * <p>
     * 影响行数大于 0 直接保留；报告 0 行或 SUCCESS_NO_INFO（驱动未返回具体行数）时，
     * 若更新条件为主键则按主键存在性区分「行不存在」与「值未变化」；
     * 非主键条件无法用主键回查，0 行视为未命中，SUCCESS_NO_INFO 按旧行为保留；执行失败的行丢弃。
     */
    private List<Object> filterExisting(Class<?> beanClass, List<?> data, int[] effects, boolean conditionOnId) {
        List<Object> existing = new ArrayList<>(data.size());
        if (effects == null) {
            return existing;
        }
        List<Object> unknown = new ArrayList<>(data.size());
        int size = Math.min(data.size(), effects.length);
        for (int i = 0; i < size; i++) {
            int effect = effects[i];
            if (effect > 0) {
                existing.add(data.get(i));
            } else if (effect == 0) {
                if (conditionOnId) {
                    unknown.add(data.get(i));
                }
            } else if (effect == Statement.SUCCESS_NO_INFO) {
                if (conditionOnId) {
                    unknown.add(data.get(i));
                } else {
                    existing.add(data.get(i));
                }
            }
        }
        if (!unknown.isEmpty()) {
            Set<String> existingIds = queryExistingIds(beanClass, unknown);
            for (Object bean : unknown) {
                if (existingIds.contains(idKey(beanClass, bean))) {
                    existing.add(bean);
                }
            }
        }
        return existing;
    }

    /**
     * 一次查询判断这批数据的主键在表中是否存在
     */
    private Set<String> queryExistingIds(Class<?> beanClass, List<?> beans) {
        String idName = SqlBuilderUtils.getIdName(beanClass);
        List<Serializable> ids = new ArrayList<>(beans.size());
        for (Object bean : beans) {
            Object id = SqlBuilderUtils.getIdValue(beanClass, bean);
            if (id instanceof Serializable) {
                ids.add((Serializable) id);
            }
        }
        if (ids.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> existing = new HashSet<>(ids.size());
        for (Object row : queryList(SQL.query(beanClass).withColumn(idName).in(idName, ids))) {
            existing.add(idKey(beanClass, row));
        }
        return existing;
    }

    private String idKey(Class<?> beanClass, Object bean) {
        Object id = SqlBuilderUtils.getIdValue(beanClass, bean);
        return id == null ? "" : String.valueOf(id);
    }

    private void logSql(String sql) {
        if (logger.isDebugEnabled()) {
            logger.debug("sql = " + sql);
        }
    }

    private void logParams(Object params) {
        if (logger.isDebugEnabled()) {
            if (logParams) {
                logger.debug("params = " + objToStr(params));
            } else {
                logger.debug("params count = " + paramSize(params));
            }
        }
    }

    private int paramSize(Object params) {
        if (params == null) {
            return 0;
        }
        if (params.getClass().isArray()) {
            return Array.getLength(params);
        }
        if (params instanceof Collection) {
            return ((Collection) params).size();
        }
        return 1;
    }

    private String objToStr(Object obj) {
        if (ObjectUtils.isArray(obj)) {
            return Arrays.deepToString((Object[]) obj);
        } else if (obj instanceof List) {
            return Arrays.deepToString(((List) obj).toArray());
        }
        return ObjectUtils.nullSafeToString(obj);
    }

    private int[] getSqlType(Object[] objs) {
        if (objs == null) {
            return null;
        }
        int[] types = new int[objs.length];
        for (int i = 0; i < objs.length; i++) {
            if (objs[i] == null) {
                types[i] = SqlTypeValue.TYPE_UNKNOWN;
            } else {
                Class<?> clazz = objs[i].getClass();
                Integer cached = SQL_TYPE_CACHE.get(clazz);
                if (cached != null) {
                    types[i] = cached;
                } else {
                    int sqlType = StatementCreatorUtils.javaTypeToSqlParameterType(clazz);
                    SQL_TYPE_CACHE.put(clazz, sqlType);
                    types[i] = sqlType;
                }
            }
        }
        return types;
    }
}
