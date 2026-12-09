package com.nway.spring.jdbc.sql.builder;

import com.nway.spring.jdbc.sql.SqlBuilderUtils;
import com.nway.spring.jdbc.sql.SqlType;
import com.nway.spring.jdbc.sql.fill.FillStrategy;
import com.nway.spring.jdbc.sql.fill.NoneFillStrategy;
import com.nway.spring.jdbc.sql.function.SFunction;
import com.nway.spring.jdbc.sql.function.SSupplier;
import com.nway.spring.jdbc.sql.meta.ColumnInfo;
import com.nway.spring.jdbc.sql.meta.EntityInfo;
import com.nway.spring.jdbc.sql.meta.MultiValueColumnInfo;

import java.util.ArrayList;
import java.util.List;

public class UpdateBuilder extends SqlBuilder<UpdateBuilder> {

    private final List<String> sets = new ArrayList<>();
    private final List<Object> fillSets = new ArrayList<>();
    private final List<Object> fillParam = new ArrayList<>();
    private boolean fillInited = false;

    @Override
    protected SqlType getSqlType() {
        return SqlType.UPDATE;
    }

    public UpdateBuilder(Class<?> beanClass) {
        super(beanClass);
    }

    public <T> UpdateBuilder set(SSupplier<T> val) {
        if (isInvalid(val.get())) {
            return this;
        }
        sets.add(SqlBuilderUtils.getColumn(beanClass, val) + " = ?");
        param.add(val.get());
        return this;
    }

    public <T, R> UpdateBuilder set(SFunction<T, R> column, Object val) {
        if (isInvalid(val)) {
            return this;
        }
        sets.add(SqlBuilderUtils.getColumn(beanClass, column) + " = ?");
        param.add(val);
        return this;
    }

    public <T, R extends Number> UpdateBuilder increase(SFunction<T, R> column) {
        String columnName = SqlBuilderUtils.getColumn(beanClass, column);
        sets.add(columnName + " = " + columnName + " + 1");
        return this;
    }

    @Override
    public String getSql() {
        initFilled();
        String whereSql = super.getSql();
        if (sets.isEmpty() && fillSets.isEmpty()) {
            throw new SqlBuilderException("更新失败，实体 " + beanClass.getName() + " 没有可更新的字段");
        }
        if (whereSql.isEmpty() && !isAllowFullTable()) {
            throw new SqlBuilderException("更新操作必须指定 where 条件；如确需全表更新，请调用 allowFullTable(true)");
        }
        StringBuilder sql = new StringBuilder(128);
        sql.append("update ").append(getTableName()).append(" set ");
        for (int i = 0; i < fillSets.size(); i++) {
            if (i > 0) {
                sql.append(',');
            }
            sql.append(fillSets.get(i));
        }
        for (int i = 0; i < sets.size(); i++) {
            if (i > 0 || !fillSets.isEmpty()) {
                sql.append(',');
            }
            sql.append(sets.get(i));
        }
        sql.append(whereSql);
        return sql.toString();
    }

    @Override
    public List<Object> getParam() {
        // SET 填充参数 -> SET 参数（param）-> WHERE 参数（param 尾部）
        getSql();
        List<Object> result = new ArrayList<>(fillParam.size() + param.size());
        result.addAll(fillParam);
        result.addAll(param);
        return result;
    }

    /**
     * 延迟到构建 SQL 时填充，避免 Builder 创建后延迟执行导致填充值过期
     */
    private void initFilled() {
        if (fillInited) {
            return;
        }
        fillInited = true;
        EntityInfo entityInfo = SqlBuilderUtils.getEntityInfo(beanClass);
        for (ColumnInfo columnInfo : entityInfo.getColumnMap().values()) {
            if (!NoneFillStrategy.class.equals(columnInfo.getFillStrategy().getClass())
                    && columnInfo.getFillStrategy().isSupport(SqlType.UPDATE)
                    && !isMultiValueColumn(entityInfo, columnInfo.getColumnName())) {
                Object value = columnInfo.getFillStrategy().getValue(SqlType.UPDATE, FillStrategy.DEFAULT_NONE);
                fillSets.add(columnInfo.getColumnName() + " = ?");
                fillParam.add(value);
            }
        }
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
