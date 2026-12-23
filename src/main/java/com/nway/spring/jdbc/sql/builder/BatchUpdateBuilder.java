package com.nway.spring.jdbc.sql.builder;

import com.nway.spring.jdbc.sql.SqlBuilderUtils;
import com.nway.spring.jdbc.sql.SqlType;
import com.nway.spring.jdbc.sql.fill.NoneFillStrategy;
import com.nway.spring.jdbc.sql.function.SFunction;
import com.nway.spring.jdbc.sql.meta.ColumnInfo;
import com.nway.spring.jdbc.sql.meta.EntityInfo;
import com.nway.spring.jdbc.sql.meta.MultiValueColumnInfo;
import com.nway.spring.jdbc.sql.permission.NonePermissionStrategy;
import com.nway.spring.jdbc.sql.permission.WhereCondition;
import org.springframework.util.CollectionUtils;
import org.springframework.util.ObjectUtils;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 请谨慎使用此类，因为where条件约束的数据可能是一个范围，此范围可能包含非预期数据。
 */
public class BatchUpdateBuilder implements ISqlBuilder {

    private final Class beanClass;
    protected List<?> data;
    private String tableName;
    private final List<Object> param = new ArrayList<>();
    protected final List<String> columnNameList = new ArrayList<>();
    protected final List<CondExp> whereCondList = new ArrayList<>();
    /**
     * 是否允许无 where 条件的全表更新，默认 false
     */
    private boolean allowFullTable = false;
    /**
     * getSql()/getParam() 共用一次初始化
     */
    private boolean inited = false;
    private boolean hasUpdateColumns = false;
    private String sql;

    public BatchUpdateBuilder(Class<?> beanClass) {
        this.beanClass = beanClass;
    }

    @SafeVarargs
    public final <T, R> BatchUpdateBuilder columns(SFunction<T, R>... columns) {
        for (SFunction<T, R> column : columns) {
            columnNameList.add(SqlBuilderUtils.getColumn(beanClass, column));
        }
        return this;
    }

    public BatchUpdateBuilder use(List<?> params) {
        this.data = params;
        return this;
    }

    /**
     * 是否允许无 where 条件的全表更新，默认 false
     */
    public BatchUpdateBuilder allowFullTable(boolean allowFullTable) {
        this.allowFullTable = allowFullTable;
        return this;
    }

    /**
     * 只支持and连接，对于SqlOperator建议慎重使用范围类，最好只使用SqlOperator.EQ类型
     *
     * @return
     */
    public <T, R> BatchUpdateBuilder addCondition(SFunction<T, R> column, SqlOperator operator) {
        this.whereCondList.add(new CondExp(SqlBuilderUtils.getColumn(beanClass, column), operator));
        return this;
    }

    private void init() {
        if (inited) {
            return;
        }
        inited = true;
        if (data == null || data.isEmpty()) {
            throw new SqlBuilderException("批量更新失败，批量更新的数据不能为空");
        }

        EntityInfo entityInfo = SqlBuilderUtils.getEntityInfo(beanClass);
        List<String> columnList = getColumnNameList(entityInfo);
        this.hasUpdateColumns = !columnList.isEmpty();
        if (!this.hasUpdateColumns) {
            // 仅更新多值字段时，主表无可 SET 字段，由调用方直接保存子表
            return;
        }
        Map<String, ColumnInfo> columnMap = entityInfo.getColumnMap().values().stream()
                .collect(Collectors.toMap(ColumnInfo::getColumnName, Function.identity()));

        // 组织sql参数：SET 值 -> where 条件值 -> 权限条件值
        List<List<Object>> batchParam = new ArrayList<>(data.size());
        for (int i = 0; i < data.size(); i++) {
            batchParam.add(new ArrayList<>());
        }
        for (String column : columnList) {
            ColumnInfo columnInfo = columnMap.get(column);
            if (columnInfo == null) {
                throw new SqlBuilderException("批量更新失败，字段 " + column + " 未映射到实体 " + beanClass.getName() + " 的属性");
            }
            for (int i = 0; i < data.size(); i++) {
                batchParam.get(i).add(SqlBuilderUtils.getColumnValue(columnInfo, data.get(i), SqlType.UPDATE));
            }
        }

        StringBuilder sqlBuilder = new StringBuilder(128);
        sqlBuilder.append("update ").append(getTableName()).append(" set ");
        for (int i = 0; i < columnList.size(); i++) {
            if (i > 0) {
                sqlBuilder.append(',');
            }
            sqlBuilder.append(columnList.get(i)).append(" = ?");
        }

        StringBuilder whereSql = new StringBuilder(64);
        for (CondExp condExp : whereCondList) {
            if (whereSql.length() > 0) {
                whereSql.append(" and ");
            }
            whereSql.append(condExp.column).append(' ').append(condExp.operator);
            if (!(SqlOperator.IS_NULL.getOperator().equals(condExp.operator)
                    || SqlOperator.IS_NOT_NULL.getOperator().equals(condExp.operator))) {
                whereSql.append(' ').append('?');
                ColumnInfo columnInfo = columnMap.get(condExp.column);
                if (columnInfo == null) {
                    throw new SqlBuilderException("批量更新失败，条件字段 " + condExp.column + " 未映射到实体 " + beanClass.getName() + " 的属性");
                }
                for (int i = 0; i < data.size(); i++) {
                    batchParam.get(i).add(SqlBuilderUtils.getColumnValue(columnInfo, data.get(i), SqlType.UPDATE));
                }
            }
        }

        for (ColumnInfo columnInfo : entityInfo.getColumnMap().values()) {
            if (columnInfo.getPermissionStrategy().getClass() == NonePermissionStrategy.class) {
                continue;
            }
            WhereCondition whereCondition = SqlBuilderUtils.getWhereCondition(SqlType.UPDATE, columnInfo);
            if (whereCondition != null && whereCondition.getExpr().length() > 0) {
                whereSql.append(whereSql.length() == 0 ? "" : " and ").append(whereCondition.getExpr());
                for (List<Object> rowParam : batchParam) {
                    if (whereCondition.getValue() instanceof Collection) {
                        rowParam.addAll((Collection) whereCondition.getValue());
                    } else if (ObjectUtils.isArray(whereCondition.getValue())) {
                        rowParam.addAll(CollectionUtils.arrayToList(whereCondition.getValue()));
                    } else {
                        rowParam.add(whereCondition.getValue());
                    }
                }
            }
        }

        if (whereSql.length() == 0) {
            if (!allowFullTable) {
                throw new SqlBuilderException("批量更新必须指定 where 条件；如确需全表更新，请调用 allowFullTable(true)");
            }
        } else {
            sqlBuilder.append(" where ").append(whereSql);
        }

        this.param.addAll(batchParam);
        this.sql = sqlBuilder.toString();
    }

    /**
     * 是否存在需要更新到主表的字段（多值字段只在子表保存）
     */
    public boolean hasUpdateColumns() {
        init();
        return hasUpdateColumns;
    }

    @Override
    public String getSql() {
        init();
        if (!hasUpdateColumns) {
            throw new SqlBuilderException("批量更新失败，实体 " + beanClass.getName() + " 没有可更新的字段");
        }
        return sql;
    }

    @Override
    public <T> Class<T> getBeanClass() {
        return beanClass;
    }

    @Override
    public List<Object> getParam() {
        init();
        return param.stream().map(e -> ((List<Object>) e).toArray()).collect(Collectors.toList());
    }

    public String getTableName() {
        return tableName == null ? SqlBuilderUtils.getTableNameFromCache(beanClass) : tableName;
    }

    @Override
    public void setTableName(String tableName) {
        SqlBuilderUtils.checkIdentifier(tableName);
        this.tableName = tableName;
    }

    public List<?> getData() {
        return data;
    }

    /**
     * 返回显式指定的列清单（可能为空，表示更新除主键外的全部字段）
     */
    public List<String> getColumns() {
        return Collections.unmodifiableList(columnNameList);
    }

    /**
     * 更新条件是否全部为主键等值条件，用于判断 0 行结果能否按主键回查区分「行不存在」与「值未变化」
     */
    public boolean isConditionOnId() {
        if (whereCondList.isEmpty()) {
            return false;
        }
        String idColumn = SqlBuilderUtils.getIdName(beanClass);
        for (CondExp condExp : whereCondList) {
            if (!idColumn.equals(condExp.column) || !SqlOperator.EQ.getOperator().equals(condExp.operator)) {
                return false;
            }
        }
        return true;
    }

    private List<String> getColumnNameList(EntityInfo entityInfo) {
        List<String> columnList;
        if (!columnNameList.isEmpty()) {
            columnList = new ArrayList<>(columnNameList);
        } else {
            columnList = new ArrayList<>(SqlBuilderUtils.getColumnsWithoutId(beanClass));
            for (ColumnInfo columnInfo : entityInfo.getColumnMap().values()) {
                if (!NoneFillStrategy.class.equals(columnInfo.getFillStrategy().getClass())
                        && columnInfo.getFillStrategy().isSupport(SqlType.UPDATE)
                        && !isMultiValueColumn(entityInfo, columnInfo.getColumnName())) {
                    if (!columnList.contains(columnInfo.getColumnName())) {
                        columnList.add(columnInfo.getColumnName());
                    }
                }
            }
        }
        columnList.remove(entityInfo.getId().getColumnName());
        for (int i = columnList.size() - 1; i >= 0; i--) {
            if (isMultiValueColumn(entityInfo, columnList.get(i))) {
                columnList.remove(i);
            }
        }
        return columnList;
    }

    private boolean isMultiValueColumn(EntityInfo entityInfo, String columnName) {
        for (MultiValueColumnInfo columnInfo : entityInfo.getMultiValue()) {
            if (columnInfo.getColumnName().equals(columnName)) {
                return true;
            }
        }
        return false;
    }

    private static class CondExp {

        private final String column;
        private final String operator;

        public CondExp(String column, SqlOperator operator) {
            this.column = column;
            this.operator = operator.getOperator();
        }
    }
}
