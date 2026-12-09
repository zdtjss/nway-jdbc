package com.nway.spring.jdbc.sql.builder;

import com.nway.spring.jdbc.sql.SqlBuilderUtils;
import com.nway.spring.jdbc.sql.SqlType;
import com.nway.spring.jdbc.sql.fill.NoneFillStrategy;
import com.nway.spring.jdbc.sql.function.SFunction;
import com.nway.spring.jdbc.sql.function.SSupplier;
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

public class BatchUpdateByIdBuilder implements ISqlBuilder {

    protected List<?> data;
    protected List<Object> param = new ArrayList<>();
    private final List<String> columnNameList = new ArrayList<>();
    protected Class beanClass;
    private String tableName;
    /**
     * getSql()/getParam() 共用一次初始化，保证 SQL 与参数始终匹配
     */
    private boolean inited = false;
    private boolean hasUpdateColumns = false;
    private String sql;

    public BatchUpdateByIdBuilder(Class<?> beanClass) {
        this.beanClass = beanClass;
    }

    public BatchUpdateByIdBuilder use(List<?> data) {
        this.data = data;
        return this;
    }

    public BatchUpdateByIdBuilder columns(String... columns) {
        columnNameList.addAll(Arrays.asList(columns));
        return this;
    }

    @SafeVarargs
    public final <T> BatchUpdateByIdBuilder columns(SSupplier<T>... columns) {
        for (SSupplier<T> column : columns) {
            columnNameList.add(SqlBuilderUtils.getColumn(this.beanClass, column));
        }
        return this;
    }

    @SafeVarargs
    public final <T, R> BatchUpdateByIdBuilder columns(SFunction<T, R>... columns) {
        for (SFunction<T, R> column : columns) {
            columnNameList.add(SqlBuilderUtils.getColumn(this.beanClass, column));
        }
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

        List<List<Object>> batchParam = new ArrayList<>(data.size());
        for (int i = 0; i < data.size(); i++) {
            batchParam.add(new ArrayList<>());
        }
        Map<String, ColumnInfo> columnMap = entityInfo.getColumnMap().values().stream()
                .collect(Collectors.toMap(ColumnInfo::getColumnName, Function.identity()));
        for (String column : columnList) {
            ColumnInfo columnInfo = columnMap.get(column);
            if (columnInfo == null) {
                throw new SqlBuilderException("批量更新失败，字段 " + column + " 未映射到实体 " + beanClass.getName() + " 的属性");
            }
            for (int i = 0; i < data.size(); i++) {
                Object columnValue = SqlBuilderUtils.getColumnValue(columnInfo, data.get(i), SqlType.UPDATE);
                batchParam.get(i).add(columnValue);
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
        sqlBuilder.append(" where ").append(entityInfo.getId().getColumnName()).append(" = ?");

        for (int i = 0; i < batchParam.size(); i++) {
            Object idVal = SqlBuilderUtils.getColumnValue(entityInfo.getId(), data.get(i), SqlType.UPDATE);
            if (idVal == null) {
                throw new SqlBuilderException("更新失败，批量更新时存在主键为空的数据。");
            }
            batchParam.get(i).add(idVal);
        }

        for (ColumnInfo columnInfo : entityInfo.getColumnMap().values()) {
            if (columnInfo.getPermissionStrategy().getClass() == NonePermissionStrategy.class) {
                continue;
            }
            WhereCondition whereCondition = SqlBuilderUtils.getWhereCondition(SqlType.UPDATE, columnInfo);
            if (whereCondition != null && whereCondition.getExpr().length() > 0) {
                sqlBuilder.append(" and ").append(whereCondition.getExpr()).append(' ');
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

    private List<String> getColumnNameList(EntityInfo entityInfo) {
        List<String> columnList;
        if (!columnNameList.isEmpty()) {
            // 显式列清单：不自动追加填充列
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
        // 主键与多值字段不参与主表 SET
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
}
