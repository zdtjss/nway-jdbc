package com.nway.spring.jdbc.sql.builder;

import com.nway.spring.jdbc.sql.LogicFieldStrategy;
import com.nway.spring.jdbc.sql.SqlBuilderUtils;
import com.nway.spring.jdbc.sql.SqlType;
import com.nway.spring.jdbc.sql.fill.FillStrategy;
import com.nway.spring.jdbc.sql.meta.ColumnInfo;
import com.nway.spring.jdbc.sql.meta.EntityInfo;

import java.util.Optional;

public class DeleteBuilder extends SqlBuilder<DeleteBuilder> {

    /**
     * getSql()/getParam() 共用一次初始化，保证参数顺序正确
     */
    private boolean inited = false;
    private String sql;

    public DeleteBuilder(Class<?> beanClass) {
        super(beanClass);
    }

    @Override
    protected SqlType getSqlType() {
        return SqlType.DELETE;
    }

    private void init() {
        if (inited) {
            return;
        }
        inited = true;
        Optional<ColumnInfo> logicDelField = getLogicDelField();
        String whereSql = super.getSql();
        if (whereSql.isEmpty() && !isAllowFullTable()) {
            throw new SqlBuilderException("删除操作必须指定 where 条件；如确需全表删除，请调用 allowFullTable(true)");
        }
        if (logicDelField.isPresent()) {
            ColumnInfo columnInfo = logicDelField.get();
            Object deleteValue = columnInfo.getFillStrategy().getValue(SqlType.DELETE, FillStrategy.DEFAULT_NONE);
            // Use parameterized query to ensure cross-database compatibility (Oracle, SQL Server, etc.)
            param.add(0, deleteValue);
            sql = "update " + getTableName()
                    + " set " + columnInfo.getColumnName() + " = ?"
                    + whereSql;
        } else {
            sql = "delete from " + getTableName() + whereSql;
        }
    }

    @Override
    public String getSql() {
        init();
        return sql;
    }

    @Override
    public java.util.List<Object> getParam() {
        init();
        return super.getParam();
    }

    private Optional<ColumnInfo> getLogicDelField() {
        EntityInfo entityInfo = SqlBuilderUtils.getEntityInfo(beanClass);
        return entityInfo.getColumnMap().values().stream().filter(e -> e.getFillStrategy() instanceof LogicFieldStrategy).findFirst();
    }

}
