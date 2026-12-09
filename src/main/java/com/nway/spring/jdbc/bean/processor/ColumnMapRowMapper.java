package com.nway.spring.jdbc.bean.processor;

import com.nway.spring.jdbc.sql.SqlBuilderUtils;

/**
 * 将列名转换为驼峰属性名作为 Map 的 key，例如 user_name -> userName。
 */
public class ColumnMapRowMapper extends org.springframework.jdbc.core.ColumnMapRowMapper {

    public ColumnMapRowMapper() {

    }

    @Override
    protected String getColumnKey(String columnName) {
        return SqlBuilderUtils.columnToFieldName(columnName);
    }

}
