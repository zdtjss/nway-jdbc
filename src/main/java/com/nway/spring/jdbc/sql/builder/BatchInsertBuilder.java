package com.nway.spring.jdbc.sql.builder;

import com.nway.spring.jdbc.sql.SqlBuilderUtils;
import com.nway.spring.jdbc.sql.SqlType;
import com.nway.spring.jdbc.sql.meta.ColumnInfo;
import com.nway.spring.jdbc.sql.meta.EntityInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public class BatchInsertBuilder implements ISqlBuilder {

    private List<String> columnList = new ArrayList<>();
    private final List<Object> param = new ArrayList<>();
    private final Class beanClass;
    private String tableName;
    /**
     * getSql() 结果缓存，保证多次调用幂等
     */
    private String cachedSql;

    public BatchInsertBuilder(Class<?> beanClass) {
        this.beanClass = beanClass;
    }

    public BatchInsertBuilder use(List<?> objList) {
        if (objList == null || objList.isEmpty()) {
            throw new SqlBuilderException("批量插入的数据不能为空");
        }
        List<List<Object>> batchParam = new ArrayList<>(objList.size());
        for (int i = 0; i < objList.size(); i++) {
            batchParam.add(new ArrayList<>());
        }
        EntityInfo entityInfo = SqlBuilderUtils.getEntityInfo(beanClass);
        Map<String, ColumnInfo> columnMap = entityInfo.getColumnMap().values().stream().collect(Collectors.toMap(ColumnInfo::getColumnName, Function.identity()));
        for (String column : entityInfo.getColumnList()) {
            ColumnInfo columnInfo = columnMap.get(column);
            List<Object> columnValues = new ArrayList<>(objList.size());
            boolean hasValue = false;
            for (Object obj : objList) {
                if (obj == null) {
                    throw new IllegalArgumentException("批量插入的数据中不能包含 null");
                }
                Object columnValue = SqlBuilderUtils.getColumnValue(columnInfo, obj, SqlType.INSERT);
                columnValues.add(columnValue);
                if (columnValue != null) {
                    hasValue = true;
                }
            }
            // 所有对象该字段都为 null 时不写入该列，交由数据库默认值处理
            if (!hasValue) {
                continue;
            }
            columnList.add(column);
            for (int i = 0; i < objList.size(); i++) {
                batchParam.get(i).add(columnValues.get(i));
            }
        }
        if (columnList.isEmpty()) {
            throw new SqlBuilderException("批量插入失败，实体 " + beanClass.getName() + " 没有可写入的字段");
        }
        param.addAll(batchParam);
        return this;
    }

    @Override
    public String getSql() {
        if (cachedSql != null) {
            return cachedSql;
        }
        if (columnList.isEmpty()) {
            throw new SqlBuilderException("批量插入失败，实体 " + beanClass.getName() + " 没有可写入的字段");
        }
        StringBuilder sql = new StringBuilder(128);
        sql.append("insert into ")
                .append(getTableName()).append(" (")
                .append(String.join(",", columnList))
                .append(") values (")
                .append(columnList.stream().map(e -> "?").collect(Collectors.joining(",")))
                .append(")");
        cachedSql = sql.toString();
        return cachedSql;
    }

    @Override
    public <T> Class<T> getBeanClass() {
        return this.beanClass;
    }

    @Override
    public List<Object> getParam() {
        return this.param.stream().map(e -> ((List) e).toArray()).collect(Collectors.toList());
    }

    public String getTableName() {
        return tableName == null ? SqlBuilderUtils.getTableNameFromCache(beanClass) : tableName;
    }

    @Override
    public void setTableName(String tableName) {
        SqlBuilderUtils.checkIdentifier(tableName);
        this.tableName = tableName;
    }
}
