package com.nway.spring.jdbc.sql.builder;

import com.nway.spring.jdbc.sql.SqlBuilderUtils;
import com.nway.spring.jdbc.sql.SqlType;
import com.nway.spring.jdbc.sql.fill.NoneFillStrategy;
import com.nway.spring.jdbc.sql.meta.ColumnInfo;
import com.nway.spring.jdbc.sql.meta.EntityInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public class InsertBuilder implements ISqlBuilder {

    private final List<String> columns = new ArrayList<>();
    private final List<Object> param = new ArrayList<>();
    private final Class beanClass;
    private String tableName;
    /**
     * getSql() 结果缓存，保证多次调用幂等
     */
    private String cachedSql;

    public InsertBuilder(Class<?> beanClass) {
        this.beanClass = beanClass;
    }

    public InsertBuilder use(Object obj) {
        if (obj == null) {
            throw new IllegalArgumentException("插入对象不能为 null");
        }
        EntityInfo entityInfo = SqlBuilderUtils.getEntityInfo(beanClass);
        List<String> columnList = entityInfo.getColumnList();
        Map<String, ColumnInfo> columnMap = entityInfo.getColumnMap().values().stream().collect(Collectors.toMap(ColumnInfo::getColumnName, Function.identity()));
        for (String column : columnList) {
            ColumnInfo columnInfo = columnMap.get(column);
            Object value = SqlBuilderUtils.getColumnValue(columnInfo, obj, SqlType.INSERT);
            if (value != null) {
                columns.add(columnInfo.getColumnName());
                param.add(value);
            }
        }
        return this;
    }

    @Override
    public String getSql() {
        if (cachedSql != null) {
            return cachedSql;
        }
        if (columns.isEmpty()) {
            throw new SqlBuilderException("插入失败，实体 " + beanClass.getName() + " 没有可写入的字段");
        }
        StringBuilder sql = new StringBuilder(64);
        sql.append("insert into ")
                .append(getTableName()).append(" (")
                .append(String.join(",", columns))
                .append(") values (")
                .append(columns.stream().map(e -> "?").collect(Collectors.joining(",")))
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
        return this.param;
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
