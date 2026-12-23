package com.nway.spring.jdbc.pagination;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class PaginationSupportTest {

    private static final String SQL = "select id from t_user order by id";

    @Test
    void mysqlPaginationBuildsLimitSqlAndParams() {

        PageDialect page = new MysqlPaginationSupport().buildPaginationSql(SQL, 2, 10);

        Assertions.assertEquals(SQL + " LIMIT ?,?", page.getSql());
        Assertions.assertEquals(10L, page.getFirstParam());
        Assertions.assertEquals(10L, page.getSecondParam());
    }

    @Test
    void oraclePaginationBuildsRownumSqlAndParams() {

        PageDialect page = new OraclePaginationSupport().buildPaginationSql(SQL, 3, 10);

        Assertions.assertEquals("SELECT * FROM ( SELECT TMP.*, ROWNUM RN FROM ( " + SQL
                + " ) TMP WHERE ROWNUM <= ? ) WHERE RN > ?", page.getSql());
        Assertions.assertEquals(30L, page.getFirstParam());
        Assertions.assertEquals(20L, page.getSecondParam());
    }

    @Test
    void paginationRejectsNonPositivePageOrPageSize() {

        PaginationSupport[] supports = {new MysqlPaginationSupport(), new OraclePaginationSupport()};

        for (PaginationSupport support : supports) {
            Assertions.assertThrows(IllegalArgumentException.class,
                    () -> support.buildPaginationSql(SQL, 0, 10));
            Assertions.assertThrows(IllegalArgumentException.class,
                    () -> support.buildPaginationSql(SQL, 1, 0));
            Assertions.assertThrows(IllegalArgumentException.class,
                    () -> support.buildPaginationSql(SQL, -1, -1));
        }
    }

    @Test
    void paginationRejectsOffsetOverflow() {

        Assertions.assertThrows(IllegalArgumentException.class,
                () -> new MysqlPaginationSupport().buildPaginationSql(SQL, Integer.MAX_VALUE, 2));
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> new OraclePaginationSupport().buildPaginationSql(SQL, Integer.MAX_VALUE, 2));
    }

    @Test
    void pageDialectSupportsPropertyAccess() {

        PageDialect page = new PageDialect("sql", 1, 2);

        Assertions.assertEquals("sql", page.getSql());
        Assertions.assertEquals(1L, page.getFirstParam());
        Assertions.assertEquals(2L, page.getSecondParam());

        page.setSql("changed");
        page.setFirstParam(3);
        page.setSecondParam(4);

        Assertions.assertEquals("changed", page.getSql());
        Assertions.assertEquals(3L, page.getFirstParam());
        Assertions.assertEquals(4L, page.getSecondParam());
    }
}
