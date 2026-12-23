package com.nway.spring.jdbc.util;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.sql.Date;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

class DateUtilsTest {

    @Test
    void convertsSqlDateTypesAndHandlesNull() {

        Assertions.assertNull(DateUtils.toLocalDate(null));
        Assertions.assertNull(DateUtils.toLocalDateTime(null));
        Assertions.assertNull(DateUtils.toLocalTime(null));

        Assertions.assertEquals(LocalDate.of(2026, 1, 2), DateUtils.toLocalDate(Date.valueOf("2026-01-02")));
        Assertions.assertEquals(LocalDateTime.of(2026, 1, 2, 3, 4, 5),
                DateUtils.toLocalDateTime(Timestamp.valueOf("2026-01-02 03:04:05")));
        Assertions.assertEquals(LocalTime.of(3, 4, 5), DateUtils.toLocalTime(Time.valueOf("03:04:05")));
    }
}
