package com.nway.spring.jdbc.pagination;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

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

    @Test
    void pageCalculatesPageCountForExactAndRemainderTotals() {

        Page<String> exact = new Page<>(Arrays.asList("a", "b"), 4, 2, 2);
        Assertions.assertEquals(4, exact.getTotal());
        Assertions.assertEquals(4, exact.getTotalCount());
        Assertions.assertEquals(2, exact.getPageCount());
        Assertions.assertEquals(2, exact.getCurrentPage());
        Assertions.assertEquals(2, exact.getPageSize());
        Assertions.assertEquals(Arrays.asList("a", "b"), exact.getPageData());

        Page<String> remainder = new Page<>(Collections.singletonList("a"), 5, 1, 2);
        Assertions.assertEquals(3, remainder.getPageCount());

        Page<String> empty = new Page<>(Collections.emptyList(), 0, 1, 10);
        Assertions.assertEquals(0, empty.getPageCount());

        Page<String> noPageSize = new Page<>(Collections.emptyList(), 5, 1, 0);
        Assertions.assertEquals(0, noPageSize.getPageCount());
    }

    @Test
    void pageSupportsBeanAccessorsAndToString() {

        Page<String> page = new Page<>();
        page.setPageData(Collections.singletonList("a"));
        page.setTotal(3);
        page.setPageSize(2);
        page.setPageCount(2);
        page.setCurrentPage(1);

        Assertions.assertEquals(3, page.getTotal());
        Assertions.assertEquals(3, page.getTotalCount());
        Assertions.assertEquals(2, page.getPageSize());
        Assertions.assertEquals(2, page.getPageCount());
        Assertions.assertEquals(1, page.getCurrentPage());
        Assertions.assertEquals(Collections.singletonList("a"), page.getPageData());

        String text = page.toString();
        Assertions.assertTrue(text.contains("totalCount=3"));
        Assertions.assertTrue(text.contains("pageCount=2"));
        Assertions.assertTrue(text.contains("currentPage=1"));
        Assertions.assertTrue(text.contains("pageSize=2"));
        Assertions.assertTrue(text.contains("[a]"));

        Page<String> simple = new Page<>(20, 3);
        Assertions.assertEquals(20, simple.getPageSize());
        Assertions.assertEquals(3, simple.getCurrentPage());
    }
}
