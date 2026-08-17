package com.nway.spring.jdbc.sql.builder;

import com.nway.spring.jdbc.sql.SqlBuilderUtils;
import com.nway.spring.jdbc.sql.SqlType;
import com.nway.spring.jdbc.sql.fill.NoneFillStrategy;
import com.nway.spring.jdbc.sql.function.SFunction;
import com.nway.spring.jdbc.sql.meta.ColumnInfo;
import com.nway.spring.jdbc.sql.meta.EntityInfo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public class UpdateBeanBuilder extends SqlBuilder<UpdateBeanBuilder> {

    private final List<String> sets = new ArrayList<>();
    private final List<Object> setsParam = new ArrayList<>();
    protected final List<String> columnNameList = new ArrayList<>();
    private final Object obj;
    private boolean inited = false;
    /**
     * getSql() 结果缓存，保证多次调用幂等
     */
    private String cachedSql;

    public UpdateBeanBuilder(Object obj) {
        super(obj.getClass());
        this.obj = obj;
    }

    @Override
    protected SqlType getSqlType() {
        return SqlType.UPDATE;
    }

    @SafeVarargs
    public final <T, R> UpdateBeanBuilder columns(SFunction<T, R>... columns) {
        for (SFunction<T, R> column : columns) {
            columnNameList.add(SqlBuilderUtils.getColumn(beanClass, column));
        }
        return this;
    }

    public UpdateBeanBuilder columns(String... columns) {
        columnNameList.addAll(Arrays.asList(columns));
        return this;
    }

    private void init() {
        if (inited) {
            return;
        }
        inited = true;
        EntityInfo entityInfo = SqlBuilderUtils.getEntityInfo(beanClass);
        List<String> columnList = getColumnNameList(entityInfo);
        Map<String, ColumnInfo> columnMap = entityInfo.getColumnMap().values().stream().collect(Collectors.toMap(ColumnInfo::getColumnName, Function.identity()));
        for (String column : columnList) {
            ColumnInfo columnInfo = columnMap.get(column);
            if (entityInfo.getId() == columnInfo) {
                continue;
            }
            Object value = SqlBuilderUtils.getColumnValue(columnInfo, obj, SqlType.UPDATE);
            if (value != null) {
                sets.add(columnInfo.getColumnName() + " = ?");
                setsParam.add(value);
            }
        }
    }

    private List<String> getColumnNameList(EntityInfo entityInfo) {
        List<String> columnList = columnNameList.size() != 0 ? columnNameList : SqlBuilderUtils.getColumnsWithoutId(beanClass);
        for (ColumnInfo columnInfo : entityInfo.getColumnMap().values()) {
            if (!NoneFillStrategy.class.equals(columnInfo.getFillStrategy().getClass())
                    && columnInfo.getFillStrategy().isSupport(SqlType.UPDATE)) {
                if (!columnList.contains(columnInfo.getColumnName())) {
                    columnList.add(columnInfo.getColumnName());
                }
            }
        }
        return columnList;
    }

    @Override
    public String getSql() {
        if (cachedSql != null) {
            return cachedSql;
        }
        init();
        StringBuilder sql = new StringBuilder(128);
        sql.append("update ").append(getTableName()).append(" set ")
                .append(String.join(",", sets)).append(super.getSql());
        cachedSql = sql.toString();
        return cachedSql;
    }

    @Override
    public List<Object> getParam() {
        init();
        // 返回新建列表，避免多次调用时 where 参数重复追加
        List<Object> result = new ArrayList<>(setsParam.size() + super.getParam().size());
        result.addAll(setsParam);
        result.addAll(super.getParam());
        return result;
    }
}
