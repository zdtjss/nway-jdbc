package com.nway.spring.jdbc.sql.builder;

import com.nway.spring.jdbc.sql.SqlBuilderUtils;
import com.nway.spring.jdbc.sql.SqlType;
import com.nway.spring.jdbc.sql.function.SFunction;
import com.nway.spring.jdbc.sql.meta.EntityInfo;
import com.nway.spring.jdbc.sql.meta.MultiValueColumnInfo;
import com.nway.spring.jdbc.sql.permission.WhereCondition;

import java.util.*;
import java.util.function.Consumer;
import java.util.stream.Collectors;

public class QueryBuilder extends SqlBuilder<QueryBuilder> implements MultiValQueryBuilder {

    private String distinct = "";
    private final List<String> columns = new ArrayList<>();
    private final List<String> excludeColumns = new ArrayList<>();
    private final List<String> multiValColumn = new ArrayList<>();
    private final Map<String, Collection<?>> selectMultiParamMap = new LinkedHashMap<>();
    /**
     * mvIn 生成的 exists 条件是否已追加（getSql 可多次调用）
     */
    private boolean multiConditionInited = false;

    public QueryBuilder(Class<?> beanClass) {
        super(beanClass);
    }

    @Override
    protected SqlType getSqlType() {
        return SqlType.SELECT;
    }

    public QueryBuilder distinct() {
        this.distinct = " distinct ";
        return this;
    }

    @SafeVarargs
    public final <T> QueryBuilder withColumn(SFunction<T, ?>... fields) {
        for (SFunction<T, ?> field : fields) {
            columns.add(SqlBuilderUtils.getColumn(beanClass, field));
        }
        return this;
    }

    public QueryBuilder withColumn(String... columnNames) {
        columns.addAll(Arrays.asList(columnNames));
        return this;
    }

    public QueryBuilder excludeColumn(String... columnNames) {
        excludeColumns.addAll(Arrays.asList(columnNames));
        return this;
    }

    @SafeVarargs
    public final <T> QueryBuilder excludeColumn(SFunction<T, ?>... fields) {
        for (SFunction<T, ?> field : fields) {
            excludeColumns.add(SqlBuilderUtils.getColumn(beanClass, field));
        }
        return this;
    }

    @SafeVarargs
    public final <T> QueryBuilder withMVColumn(SFunction<T, ?>... fields) {
        for (SFunction<T, ?> field : fields) {
            multiValColumn.add(SqlBuilderUtils.getColumn(beanClass, field));
        }
        return this;
    }

    public QueryBuilder withMVColumn(String... columnNames) {
        multiValColumn.addAll(Arrays.asList(columnNames));
        return this;
    }

    public <T> QueryBuilder mvIn(SFunction<T, ?> field, Collection<?> params) {
        String column = SqlBuilderUtils.getColumn(beanClass, field);
        MultiValueColumnInfo multiValueColumnInfo = findMultiValueColumn(column);
        if (multiValueColumnInfo == null) {
            throw new SqlBuilderException("字段 " + column + " 不是单字段多值字段，不能使用 mvIn");
        }
        if (isInvalid(params)) {
            return this;
        }
        if (params == null) {
            throw new IllegalArgumentException("字段 " + column + " 的 mvIn 集合参数不能为 null");
        }
        if (params.isEmpty()) {
            // 空集合表示没有匹配值
            appendCondition(new WhereCondition("1 = 0", Collections.emptyList()));
            return this;
        }
        selectMultiParamMap.put(column, params);
        multiConditionInited = false;
        return this;
    }

    private MultiValueColumnInfo findMultiValueColumn(String column) {
        for (MultiValueColumnInfo columnInfo : SqlBuilderUtils.getEntityInfo(beanClass).getMultiValue()) {
            if (columnInfo.getColumnName().equals(column)) {
                return columnInfo;
            }
        }
        return null;
    }

    public List<String> getColumns() {
        return Collections.unmodifiableList(columns);
    }

    @Override
    public List<String> getMultiValColumn() {
        return Collections.unmodifiableList(multiValColumn);
    }

    public QueryBuilder groupBy(String... column) {
        if (column == null || column.length == 0) {
            return this;
        }
        afterWhere.append(" group by ").append(String.join(",", column));
        return this;
    }

    @SafeVarargs
    public final <T, R> QueryBuilder groupBy(SFunction<T, R>... columns) {
        if (columns == null || columns.length == 0) {
            return this;
        }
        afterWhere.append(" group by ");
        for (int i = 0; i < columns.length; i++) {
            if (i > 0) {
                afterWhere.append(',');
            }
            afterWhere.append(SqlBuilderUtils.getColumn(beanClass, columns[i]));
        }
        return this;
    }

    @SafeVarargs
    public final <T, R> QueryBuilder orderBy(SFunction<T, R>... columns) {
        if (columns == null || columns.length == 0) {
            return this;
        }
        appendOrderByPrefix();
        for (int i = 0; i < columns.length; i++) {
            if (i > 0) {
                afterWhere.append(',');
            }
            afterWhere.append(SqlBuilderUtils.getColumn(beanClass, columns[i]));
        }
        return this;
    }

    public QueryBuilder orderBy(String... columns) {
        if (columns == null || columns.length == 0) {
            return this;
        }
        appendOrderByPrefix();
        afterWhere.append(String.join(",", columns));
        return this;
    }

    public <T, R> QueryBuilder andOrderByAsc(SFunction<T, R> column) {
        appendOrderColumn(SqlBuilderUtils.getColumn(beanClass, column), true);
        return this;
    }

    public QueryBuilder andOrderByAsc(String... columns) {
        if (columns != null) {
            for (String column : columns) {
                appendOrderColumn(column, true);
            }
        }
        return this;
    }

    @SafeVarargs
    public final <T, R> QueryBuilder orderByDesc(SFunction<T, R>... columns) {
        if (columns == null || columns.length == 0) {
            return this;
        }
        appendOrderByPrefix();
        for (int i = 0; i < columns.length; i++) {
            if (i > 0) {
                afterWhere.append(',');
            }
            afterWhere.append(SqlBuilderUtils.getColumn(beanClass, columns[i])).append(" desc");
        }
        return this;
    }

    public QueryBuilder orderByDesc(String... columns) {
        if (columns == null || columns.length == 0) {
            return this;
        }
        appendOrderByPrefix();
        for (int i = 0; i < columns.length; i++) {
            if (i > 0) {
                afterWhere.append(',');
            }
            afterWhere.append(columns[i]).append(" desc");
        }
        return this;
    }

    public <T, R> QueryBuilder andOrderByDesc(SFunction<T, R> column) {
        appendOrderColumn(SqlBuilderUtils.getColumn(beanClass, column), false);
        return this;
    }

    public QueryBuilder andOrderByDesc(String... columns) {
        if (columns != null) {
            for (String column : columns) {
                appendOrderColumn(column, false);
            }
        }
        return this;
    }

    private void appendOrderByPrefix() {
        if (afterWhere.indexOf(" order by ") < 0) {
            afterWhere.append(" order by ");
        } else {
            afterWhere.append(',');
        }
    }

    private void appendOrderColumn(String column, boolean asc) {
        appendOrderByPrefix();
        afterWhere.append(column).append(asc ? " asc" : " desc");
    }

    public QueryBuilder having(Consumer<QueryBuilder> whereBuilder) {
        QueryBuilder lq = new QueryBuilder(beanClass);
        whereBuilder.accept(lq);
        StringBuilder sql = lq.getWhere();
        // where 的长度
        if (sql.length() > 7) {
            afterWhere.append(" having ").append(lq.getWhere().substring(7));
            // 使用子构建器的原始参数，避免触发子构建器的权限条件初始化
            param.addAll(lq.param);
        }
        return thisObj;
    }

    @Override
    public String getSql() {
        // 不缓存 SQL：保证 getSql() 之后新增的条件、排序等仍能生效
        discardPendingOr();
        if (!this.ignorePower) {
            initPermission();
        }
        return getSelectStmt() + super.getSql();
    }

    @Override
    public List<Object> getParam() {
        // 确保 mvIn 等条件参数先于参数读取初始化
        getSql();
        return super.getParam();
    }

    private String getSelectStmt() {
        StringBuilder sql = new StringBuilder(64);
        if (getColumns().size() > 0) {
            sql.append("select ") .append(this.distinct).append(String.join(",", getColumns()))
                    .append(" from ").append(getTableName());
        } else {
            EntityInfo entityInfo = SqlBuilderUtils.getEntityInfo(beanClass);
            String columnStr;
            if (excludeColumns.isEmpty()) {
                // Fast path: use pre-built column string when no exclusions
                columnStr = entityInfo.getAllColumnStr();
            } else {
                List<String> columnList = entityInfo.getColumnList();
                columnStr = columnList.stream()
                        .filter(column -> !excludeColumns.contains(column))
                        .collect(Collectors.joining(","));
            }
            sql.append("select ").append(this.distinct).append(columnStr)
                    .append(" from ").append(getTableName());
        }

        if (!selectMultiParamMap.isEmpty()) {
            // 主表别名，exists 子查询中引用；每次生成 SELECT 都必须输出，与已追加的 exists 条件保持一致
            sql.append(" t0");
            appendMultiValueConditions();
        }

        return sql.toString();
    }

    /**
     * 追加 mvIn 生成的 exists 条件，只追加一次，避免 getSql 多次调用时重复累积条件与参数
     */
    private void appendMultiValueConditions() {
        if (multiConditionInited) {
            return;
        }
        multiConditionInited = true;
        Map<String, MultiValueColumnInfo> mvColMap = new HashMap<>();
        for (MultiValueColumnInfo columnInfo : SqlBuilderUtils.getEntityInfo(getBeanClass()).getMultiValue()) {
            mvColMap.put(columnInfo.getColumnName(), columnInfo);
        }

        String mainIdColumn = SqlBuilderUtils.getIdName(getBeanClass());
        int aliasIdx = 1;
        for (Map.Entry<String, Collection<?>> entry : selectMultiParamMap.entrySet()) {
            String alias = "t" + aliasIdx++;
            MultiValueColumnInfo multiValueColumnInfo = mvColMap.get(entry.getKey());
            if (multiValueColumnInfo == null) {
                throw new SqlBuilderException("字段 " + entry.getKey() + " 不是单字段多值字段，不能使用 mvIn");
            }
            StringBuilder exists = new StringBuilder(64)
                    .append("exists (select 1 from ").append(multiValueColumnInfo.getTable()).append(' ').append(alias)
                    .append(" where ").append(alias).append('.').append(multiValueColumnInfo.getFk())
                    .append(" = t0.").append(mainIdColumn)
                    .append(" and ").append(alias).append('.').append(entry.getKey()).append(" in (");
            int paramSize = entry.getValue().size();
            for (int i = 0; i < paramSize; i++) {
                exists.append('?');
                if (i < paramSize - 1) {
                    exists.append(',');
                }
            }
            exists.append("))");
            appendCondition(new WhereCondition(exists.toString(), entry.getValue()));
        }
    }

}
