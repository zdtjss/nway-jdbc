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
     * getSql() 结果缓存，保证多次调用幂等（逻辑删除分支会向 param 头部插入参数）
     */
    private String cachedSql;

    public DeleteBuilder(Class<?> beanClass) {
        super(beanClass);
    }

    @Override
    protected SqlType getSqlType() {
        return SqlType.DELETE;
    }

    @Override
    public String getSql() {
        if (cachedSql != null) {
            return cachedSql;
        }
        Optional<ColumnInfo> logicDelField = getLogicDelField();
        if (logicDelField.isPresent()) {
            ColumnInfo columnInfo = logicDelField.get();
            Object deleteValue = columnInfo.getFillStrategy().getValue(SqlType.DELETE, FillStrategy.DEFAULT_NONE);
            // Use parameterized query to ensure cross-database compatibility (Oracle, SQL Server, etc.)
            param.add(0, deleteValue);
            StringBuilder sql = new StringBuilder(128);
            sql.append("update ")
                    .append(getTableName())
                    .append(" set ").append(columnInfo.getColumnName()).append(" = ?")
                    .append(super.getSql());
            cachedSql = sql.toString();
            return cachedSql;
        }
        cachedSql = "delete from " + getTableName() + " " + super.getSql();
        return cachedSql;
    }

    private Optional<ColumnInfo> getLogicDelField() {
        EntityInfo entityInfo = SqlBuilderUtils.getEntityInfo(beanClass);
        return entityInfo.getColumnMap().values().stream().filter(e -> e.getFillStrategy() instanceof LogicFieldStrategy).findFirst();
    }

}
