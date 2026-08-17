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
        List<List<Object>> batchParam = new ArrayList<>(objList.size());
        for (int i = 0; i < objList.size(); i++) {
            batchParam.add(new ArrayList<>());
        }
        EntityInfo entityInfo = SqlBuilderUtils.getEntityInfo(beanClass);
        columnList = entityInfo.getColumnList();
        Map<String, ColumnInfo> columnMap = entityInfo.getColumnMap().values().stream().collect(Collectors.toMap(ColumnInfo::getColumnName, Function.identity()));
        for (String column : columnList) {
            ColumnInfo columnInfo = columnMap.get(column);
            for (int i = 0; i < objList.size(); i++) {
                Object columnValue = SqlBuilderUtils.getColumnValue(columnInfo, objList.get(i), SqlType.INSERT);
                batchParam.get(i).add(columnValue);
            }
        }
        param.addAll(batchParam);
        return this;
    }

    @Override
    public String getSql() {
        if (cachedSql != null) {
            return cachedSql;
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
        this.tableName = tableName;
    }
}
