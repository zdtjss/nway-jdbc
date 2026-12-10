package com.nway.spring.jdbc.sql;

import com.nway.spring.jdbc.ExampleEntity;
import com.nway.spring.jdbc.sql.builder.SqlBuilderException;
import com.nway.spring.jdbc.sql.meta.EntityInfo;
import com.nway.spring.jdbc.sql.meta.MultiValueColumnInfo;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class SqlBuilderUtilsTest {

    @Test
    public void getColumnTest() {

        String column = SqlBuilderUtils.getColumn(ExampleEntity::getId);
        Assertions.assertEquals(column, "pk_id");
    }

    @Test
    public void getEntityInfoTest() {
        EntityInfo entityInfo = SqlBuilderUtils.getEntityInfo(ExampleEntity::getId);
        Assertions.assertEquals(entityInfo.getTableName(), "t_nway");
    }

    @Test
    public void multiTest() {

        MultiValueColumnInfo mv2 = SqlBuilderUtils.getEntityInfo(ExampleEntity.class)
                .getMultiValue()
                .stream().filter(entity -> entity.getColumnName().equals("mv2")).findFirst().get();

        Assertions.assertEquals(mv2.getKey(), "pk_id_mv2");

        MultiValueColumnInfo mv3 = SqlBuilderUtils.getEntityInfo(ExampleEntity.class)
                .getMultiValue()
                .stream().filter(entity -> entity.getColumnName().equals("mv3")).findFirst().get();

        Assertions.assertEquals(mv3.getTable(), "t_nway_mvc");
        Assertions.assertEquals(mv3.getKey(), "pk_id");
        Assertions.assertEquals(mv3.getFk(), "foreign_key");
        Assertions.assertEquals(mv3.getIdx(), "seq");
    }

    @Test
    public void checkIdentifierAcceptsSafeNamesAndRejectsInjection() {

        SqlBuilderUtils.checkIdentifier("t_nway");
        SqlBuilderUtils.checkIdentifier("schema.t_nway");
        SqlBuilderUtils.checkIdentifier("t_nway$1");

        Assertions.assertThrows(SqlBuilderException.class, () -> SqlBuilderUtils.checkIdentifier(null));
        Assertions.assertThrows(SqlBuilderException.class, () -> SqlBuilderUtils.checkIdentifier(""));
        Assertions.assertThrows(SqlBuilderException.class,
                () -> SqlBuilderUtils.checkIdentifier("t_nway; drop table t_user"));
        Assertions.assertThrows(SqlBuilderException.class,
                () -> SqlBuilderUtils.checkIdentifier("t_nway where 1=1"));
        Assertions.assertThrows(SqlBuilderException.class,
                () -> SqlBuilderUtils.checkIdentifier("t_nway--"));
        Assertions.assertThrows(SqlBuilderException.class,
                () -> SqlBuilderUtils.checkIdentifier("t_nway t"));
    }

    @Test
    public void fieldNameAndColumnNameConvertBothWays() {

        Assertions.assertEquals("user_name", SqlBuilderUtils.fieldNameToColumn("userName"));
        Assertions.assertEquals("userName", SqlBuilderUtils.columnToFieldName("USER_NAME"));
        Assertions.assertEquals("name", SqlBuilderUtils.columnToFieldName("name"));
        Assertions.assertEquals("pkId", SqlBuilderUtils.columnToFieldName("PK_ID"));
    }
}
