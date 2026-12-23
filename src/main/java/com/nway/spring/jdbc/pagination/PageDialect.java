package com.nway.spring.jdbc.pagination;

public class PageDialect {

    private String sql;
    private int firstParam;
    private int secondParam;

    public PageDialect(String sql, int firstParam, int secondParam) {
        this.sql = sql;
        this.firstParam = firstParam;
        this.secondParam = secondParam;
    }

    public String getSql() {
        return sql;
    }

    public void setSql(String sql) {
        this.sql = sql;
    }

    public int getFirstParam() {
        return firstParam;
    }

    public void setFirstParam(int firstParam) {
        this.firstParam = firstParam;
    }

    public int getSecondParam() {
        return secondParam;
    }

    public void setSecondParam(int secondParam) {
        this.secondParam = secondParam;
    }

    /**
     * 分页参数以 int 传递，超出上限时明确提示，避免静默截断成错误的分页位置
     *
     * @param value    long 类型的偏移量或结束行号
     * @param page     当前页码，用于提示信息
     * @param pageSize 每页条数，用于提示信息
     * @return int 类型的分页参数
     */
    static int toIntParam(long value, int page, int pageSize) {
        if (value > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("分页参数 " + value + " 超出 int 上限 " + Integer.MAX_VALUE
                    + "（page=" + page + ", pageSize=" + pageSize + "），请缩小页码或改用按主键游标分页");
        }
        return (int) value;
    }
}
