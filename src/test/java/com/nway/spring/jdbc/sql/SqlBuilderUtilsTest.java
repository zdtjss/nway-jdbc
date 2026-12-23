package com.nway.spring.jdbc.sql;

import com.nway.spring.jdbc.ExampleEntity;
import com.nway.spring.jdbc.annotation.Column;
import com.nway.spring.jdbc.annotation.Table;
import com.nway.spring.jdbc.annotation.enums.ColumnType;
import com.nway.spring.jdbc.sql.builder.SqlBuilderException;
import com.nway.spring.jdbc.sql.fill.FillStrategy;
import com.nway.spring.jdbc.sql.meta.ColumnInfo;
import com.nway.spring.jdbc.sql.meta.EntityInfo;
import com.nway.spring.jdbc.sql.meta.MultiValueColumnInfo;
import com.nway.spring.jdbc.sql.permission.PermissionStrategy;
import com.nway.spring.jdbc.sql.permission.WhereCondition;
import lombok.Data;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.List;

public class SqlBuilderUtilsTest {

    @AfterEach
    public void resetFillValue() {
        ValueFillStrategy.value = null;
    }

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
        Assertions.assertEquals("name", SqlBuilderUtils.fieldNameToColumn("Name"));
        Assertions.assertEquals("userName", SqlBuilderUtils.columnToFieldName("USER_NAME"));
        Assertions.assertEquals("name", SqlBuilderUtils.columnToFieldName("name"));
        Assertions.assertEquals("pkId", SqlBuilderUtils.columnToFieldName("PK_ID"));
        Assertions.assertEquals("", SqlBuilderUtils.columnToFieldName(""));
    }

    @Test
    public void entityMustHaveExactlyOneId() {

        SqlBuilderException missing = Assertions.assertThrows(SqlBuilderException.class,
                () -> SqlBuilderUtils.getEntityInfo(NoIdEntity.class));
        Assertions.assertTrue(missing.getMessage().contains("未配置主键"));

        SqlBuilderException multi = Assertions.assertThrows(SqlBuilderException.class,
                () -> SqlBuilderUtils.getEntityInfo(MultiIdEntity.class));
        Assertions.assertTrue(multi.getMessage().contains("配置了多个主键"));
    }

    @Test
    public void tableAndColumnNamesResolveFromAnnotationOrFallback() {

        EntityInfo plain = SqlBuilderUtils.getEntityInfo(PlainEntity.class);
        Assertions.assertEquals("t_plain", plain.getTableName());
        Assertions.assertEquals("pk_id", plain.getId().getColumnName());
        Assertions.assertEquals("user_name", plain.getColumnMap().get("name").getColumnName());
        Assertions.assertEquals("v_name", plain.getColumnMap().get("valueName").getColumnName());
        Assertions.assertEquals("login_name", plain.getColumnMap().get("loginName").getColumnName());
        Assertions.assertFalse(plain.getColumnMap().containsKey("ignored"));
        Assertions.assertFalse(plain.getColumnList().contains("ignored_col"));
        Assertions.assertEquals(Arrays.asList("pk_id", "user_name", "v_name", "login_name"), plain.getColumnList());
        Assertions.assertEquals(Arrays.asList("user_name", "v_name", "login_name"),
                SqlBuilderUtils.getColumnsWithoutId(PlainEntity.class));

        MultiValueColumnInfo mv = plain.getMultiValue().get(0);
        Assertions.assertEquals("tag", mv.getColumnName());
        Assertions.assertEquals("t_plain_tag", mv.getTable());
        Assertions.assertEquals("id", mv.getKey());
        Assertions.assertEquals("fk", mv.getFk());
        Assertions.assertEquals("idx", mv.getIdx());

        Assertions.assertEquals("t_named", SqlBuilderUtils.getEntityInfo(NamedTableEntity.class).getTableName());
        Assertions.assertEquals("t_value", SqlBuilderUtils.getEntityInfo(ValueTableEntity.class).getTableName());
        Assertions.assertEquals("user_role", SqlBuilderUtils.getEntityInfo(UserRole.class).getTableName());
    }

    @Test
    public void methodNameToColumnSupportsGetterSetterIsPrefixAndRejectsInvalid() {

        Assertions.assertEquals("pk_id", SqlBuilderUtils.methodToColumn(PlainEntity.class, "getId"));
        Assertions.assertEquals("login_name", SqlBuilderUtils.methodToColumn(PlainEntity.class, "setLoginName"));
        Assertions.assertEquals("p_boolean", SqlBuilderUtils.methodToColumn(ExampleEntity.class, "isPpBoolean"));

        Assertions.assertThrows(SqlBuilderException.class,
                () -> SqlBuilderUtils.methodToColumn(PlainEntity.class, "loginName"));
        Assertions.assertThrows(SqlBuilderException.class,
                () -> SqlBuilderUtils.methodToColumn(PlainEntity.class, "getIgnored"));
        Assertions.assertThrows(SqlBuilderException.class,
                () -> SqlBuilderUtils.methodToColumn(PlainEntity.class, "getUnknown"));
    }

    @Test
    public void lambdaColumnAndEntityInfoOverloads() {

        Assertions.assertEquals("login_name", SqlBuilderUtils.getColumn(PlainEntity::getLoginName));
        Assertions.assertEquals("login_name", SqlBuilderUtils.getColumn(PlainEntity.class, PlainEntity::getLoginName));

        PlainEntity entity = new PlainEntity();
        entity.setId(1L);
        Assertions.assertEquals("login_name", SqlBuilderUtils.getColumn(entity::getLoginName));
        Assertions.assertEquals("login_name", SqlBuilderUtils.getColumn(PlainEntity.class, entity::getLoginName));

        Assertions.assertSame(SqlBuilderUtils.getEntityInfo(PlainEntity.class),
                SqlBuilderUtils.getEntityInfo(PlainEntity::getId));
        Assertions.assertSame(SqlBuilderUtils.getEntityInfo(PlainEntity.class),
                SqlBuilderUtils.getEntityInfo(PlainEntity.class, PlainEntity::getId));

        Assertions.assertEquals("pk_id", SqlBuilderUtils.getIdName(PlainEntity.class));
        Assertions.assertEquals(1L, SqlBuilderUtils.getIdValue(PlainEntity.class, entity));

        PlainEntity second = new PlainEntity();
        second.setId(2L);
        Assertions.assertArrayEquals(new Object[]{1L, 2L},
                SqlBuilderUtils.getIdValue(PlainEntity.class, Arrays.asList(entity, second)));

        Assertions.assertThrows(SqlBuilderException.class, () -> SqlBuilderUtils.getColumn(PlainEntity::getIgnored));
        Assertions.assertThrows(SqlBuilderException.class,
                () -> SqlBuilderUtils.getColumn(PlainEntity.class, PlainEntity::getIgnored));
    }

    @Test
    public void subclassMetadataIncludesParentFieldsAndChildFieldWins() {

        EntityInfo info = SqlBuilderUtils.getEntityInfo(ChildEntity.class);
        Assertions.assertEquals("t_child", info.getTableName());
        Assertions.assertEquals("pk_id", info.getId().getColumnName());
        Assertions.assertTrue(info.getColumnMap().containsKey("parentValue"));
        Assertions.assertTrue(info.getColumnMap().containsKey("childValue"));
        Assertions.assertEquals(ChildEntity.class, info.getColumnMap().get("name").getField().getDeclaringClass());
        Assertions.assertEquals("name", SqlBuilderUtils.getColumn(ChildEntity.class, BaseEntity::getName));
        Assertions.assertEquals("t_base", SqlBuilderUtils.getEntityInfo(BaseEntity::getName).getTableName());
    }

    @Test
    public void nonePermissionStrategyProducesNoCondition() {

        ColumnInfo columnInfo = SqlBuilderUtils.getEntityInfo(PlainEntity.class).getColumnMap().get("name");
        Assertions.assertNull(SqlBuilderUtils.getWhereCondition(SqlType.SELECT, columnInfo));
    }

    @Test
    public void strategiesWithoutPublicNoArgConstructorAreRejected() {

        SqlBuilderException fillEx = Assertions.assertThrows(SqlBuilderException.class,
                () -> SqlBuilderUtils.getEntityInfo(BadFillStrategyEntity.class));
        Assertions.assertNotNull(fillEx.getCause());

        SqlBuilderException permissionEx = Assertions.assertThrows(SqlBuilderException.class,
                () -> SqlBuilderUtils.getEntityInfo(BadPermissionStrategyEntity.class));
        Assertions.assertNotNull(permissionEx.getCause());
    }

    @Test
    public void fillValueNumberConvertedToFieldType() {

        FillConvertEntity entity = new FillConvertEntity();
        EntityInfo info = SqlBuilderUtils.getEntityInfo(FillConvertEntity.class);

        ValueFillStrategy.value = 123L;
        Assertions.assertEquals(123, SqlBuilderUtils.getColumnValue(info.getColumnMap().get("intVal"), entity, SqlType.INSERT));
        Assertions.assertEquals(123L, SqlBuilderUtils.getColumnValue(info.getColumnMap().get("longVal"), entity, SqlType.INSERT));
        Assertions.assertEquals((short) 123, SqlBuilderUtils.getColumnValue(info.getColumnMap().get("shortVal"), entity, SqlType.INSERT));
        Assertions.assertEquals((byte) 123, SqlBuilderUtils.getColumnValue(info.getColumnMap().get("byteVal"), entity, SqlType.INSERT));
        Assertions.assertEquals(123.0D, SqlBuilderUtils.getColumnValue(info.getColumnMap().get("doubleVal"), entity, SqlType.INSERT));
        Assertions.assertEquals(123.0F, SqlBuilderUtils.getColumnValue(info.getColumnMap().get("floatVal"), entity, SqlType.INSERT));
        Assertions.assertEquals(new BigDecimal("123"),
                SqlBuilderUtils.getColumnValue(info.getColumnMap().get("decimalVal"), entity, SqlType.INSERT));
        Assertions.assertEquals(BigInteger.valueOf(123),
                SqlBuilderUtils.getColumnValue(info.getColumnMap().get("bigIntVal"), entity, SqlType.INSERT));

        Assertions.assertEquals(Integer.valueOf(123), entity.getIntVal());
        Assertions.assertEquals(Long.valueOf(123L), entity.getLongVal());
        Assertions.assertEquals(Short.valueOf((short) 123), entity.getShortVal());
        Assertions.assertEquals(Byte.valueOf((byte) 123), entity.getByteVal());
        Assertions.assertEquals(Double.valueOf(123.0D), entity.getDoubleVal());
        Assertions.assertEquals(Float.valueOf(123.0F), entity.getFloatVal());
        Assertions.assertEquals(new BigDecimal("123"), entity.getDecimalVal());
        Assertions.assertEquals(BigInteger.valueOf(123), entity.getBigIntVal());
    }

    @Test
    public void fillValueDecimalAndBigIntegerConverted() {

        FillConvertEntity entity = new FillConvertEntity();
        EntityInfo info = SqlBuilderUtils.getEntityInfo(FillConvertEntity.class);

        BigDecimal decimal = new BigDecimal("42.9");
        ValueFillStrategy.value = decimal;
        Assertions.assertEquals(42, SqlBuilderUtils.getColumnValue(info.getColumnMap().get("intVal"), entity, SqlType.INSERT));
        Assertions.assertEquals(BigInteger.valueOf(42),
                SqlBuilderUtils.getColumnValue(info.getColumnMap().get("bigIntVal"), entity, SqlType.INSERT));
        Assertions.assertSame(decimal,
                SqlBuilderUtils.getColumnValue(info.getColumnMap().get("decimalVal"), entity, SqlType.INSERT));
        Assertions.assertEquals(42.9D, SqlBuilderUtils.getColumnValue(info.getColumnMap().get("doubleVal"), entity, SqlType.INSERT));
        Assertions.assertEquals(42.9F, SqlBuilderUtils.getColumnValue(info.getColumnMap().get("floatVal"), entity, SqlType.INSERT));

        BigInteger bigInteger = BigInteger.valueOf(77);
        ValueFillStrategy.value = bigInteger;
        Assertions.assertEquals(new BigDecimal("77"),
                SqlBuilderUtils.getColumnValue(info.getColumnMap().get("decimalVal"), entity, SqlType.INSERT));
        Assertions.assertSame(bigInteger,
                SqlBuilderUtils.getColumnValue(info.getColumnMap().get("bigIntVal"), entity, SqlType.INSERT));
        Assertions.assertEquals(77, SqlBuilderUtils.getColumnValue(info.getColumnMap().get("intVal"), entity, SqlType.INSERT));
    }

    @Test
    public void fillValueOutOfRangeRejectedForNarrowNumericFields() {

        EntityInfo info = SqlBuilderUtils.getEntityInfo(FillConvertEntity.class);

        ValueFillStrategy.value = (long) Integer.MAX_VALUE + 1L;
        SqlBuilderException intEx = Assertions.assertThrows(SqlBuilderException.class,
                () -> SqlBuilderUtils.getColumnValue(info.getColumnMap().get("intVal"), new FillConvertEntity(), SqlType.INSERT));
        Assertions.assertTrue(intEx.getMessage().contains("超出范围"));

        ValueFillStrategy.value = 40000L;
        SqlBuilderException shortEx = Assertions.assertThrows(SqlBuilderException.class,
                () -> SqlBuilderUtils.getColumnValue(info.getColumnMap().get("shortVal"), new FillConvertEntity(), SqlType.INSERT));
        Assertions.assertTrue(shortEx.getMessage().contains("超出范围"));

        ValueFillStrategy.value = 200L;
        SqlBuilderException byteEx = Assertions.assertThrows(SqlBuilderException.class,
                () -> SqlBuilderUtils.getColumnValue(info.getColumnMap().get("byteVal"), new FillConvertEntity(), SqlType.INSERT));
        Assertions.assertTrue(byteEx.getMessage().contains("超出范围"));

        ValueFillStrategy.value = (long) Integer.MAX_VALUE;
        Assertions.assertEquals(Integer.MAX_VALUE,
                SqlBuilderUtils.getColumnValue(info.getColumnMap().get("intVal"), new FillConvertEntity(), SqlType.INSERT));
        ValueFillStrategy.value = (long) Short.MAX_VALUE;
        Assertions.assertEquals(Short.MAX_VALUE,
                SqlBuilderUtils.getColumnValue(info.getColumnMap().get("shortVal"), new FillConvertEntity(), SqlType.INSERT));
        ValueFillStrategy.value = (long) Byte.MAX_VALUE;
        Assertions.assertEquals(Byte.MAX_VALUE,
                SqlBuilderUtils.getColumnValue(info.getColumnMap().get("byteVal"), new FillConvertEntity(), SqlType.INSERT));
    }

    @Test
    public void fillValueRejectsTypeMismatchAndHandlesNull() {

        EntityInfo info = SqlBuilderUtils.getEntityInfo(FillConvertEntity.class);
        FillConvertEntity entity = new FillConvertEntity();

        ValueFillStrategy.value = "not-a-number";
        SqlBuilderException ex = Assertions.assertThrows(SqlBuilderException.class,
                () -> SqlBuilderUtils.getColumnValue(info.getColumnMap().get("intVal"), entity, SqlType.INSERT));
        Assertions.assertTrue(ex.getMessage().contains("填充值类型不匹配"));

        ValueFillStrategy.value = "text";
        Assertions.assertEquals("text",
                SqlBuilderUtils.getColumnValue(info.getColumnMap().get("stringVal"), entity, SqlType.INSERT));
        Assertions.assertEquals("text", entity.getStringVal());

        ValueFillStrategy.value = null;
        Assertions.assertNull(SqlBuilderUtils.getColumnValue(info.getColumnMap().get("intVal"), entity, SqlType.INSERT));
        Assertions.assertNull(entity.getIntVal());

        FillConvertEntity preset = new FillConvertEntity();
        preset.setStringVal("orig");
        ValueFillStrategy.value = "ignored";
        Assertions.assertEquals("orig",
                SqlBuilderUtils.getColumnValue(info.getColumnMap().get("stringVal"), preset, SqlType.UPDATE));
    }

    public static class ValueFillStrategy implements FillStrategy {

        static volatile Object value;

        @Override
        public boolean isSupport(SqlType sqlType) {
            return SqlType.INSERT == sqlType;
        }

        @Override
        public Object getValue(SqlType sqlType, Object val) {
            return value;
        }
    }

    public static class PrivateFillStrategy implements FillStrategy {

        private PrivateFillStrategy() {
        }

        @Override
        public boolean isSupport(SqlType sqlType) {
            return false;
        }

        @Override
        public Object getValue(SqlType sqlType, Object val) {
            return val;
        }
    }

    public static class PrivatePermissionStrategy implements PermissionStrategy {

        private PrivatePermissionStrategy() {
        }

        @Override
        public WhereCondition getSqlSegment(SqlType sqlType, String column) {
            return null;
        }
    }

    @Table("t_bad_fill")
    static class BadFillStrategyEntity {
        @Column(type = ColumnType.ID)
        private Long id;
        @Column(fillStrategy = PrivateFillStrategy.class)
        private String value;
    }

    @Table("t_bad_permission")
    static class BadPermissionStrategyEntity {
        @Column(type = ColumnType.ID)
        private Long id;
        @Column(permissionStrategy = PrivatePermissionStrategy.class)
        private String value;
    }

    static class NoIdEntity {
        private String name;
    }

    @Table("t_multi_id")
    static class MultiIdEntity {
        @Column(type = ColumnType.ID)
        private Long id1;
        @Column(type = ColumnType.ID)
        private Long id2;
    }

    @Data
    @Table("t_plain")
    public static class PlainEntity {
        @Column(name = "pk_id", type = ColumnType.ID)
        private Long id;
        @Column("user_name")
        private String name;
        @Column(value = "v_name", name = "n_name")
        private String valueName;
        private String loginName;
        @Column(type = ColumnType.IGNORE)
        private String ignored;
        @Column(name = "tag", type = ColumnType.MULTI_VALUE)
        private List<String> tags;
    }

    @Table(name = "t_named")
    static class NamedTableEntity {
        @Column(type = ColumnType.ID)
        private Long id;
    }

    @Table(value = "t_value", name = "t_name")
    static class ValueTableEntity {
        @Column(type = ColumnType.ID)
        private Long id;
    }

    static class UserRole {
        @Column(type = ColumnType.ID)
        private Long id;
    }

    @Table("t_base")
    static class BaseEntity {
        @Column(name = "pk_id", type = ColumnType.ID)
        private Long id;
        private String name;
        private String parentValue;

        public String getName() {
            return name;
        }
    }

    @Table("t_child")
    static class ChildEntity extends BaseEntity {
        private String name;
        private Integer childValue;
    }

    @Data
    @Table("t_fill_convert")
    public static class FillConvertEntity {
        @Column(name = "pk_id", type = ColumnType.ID)
        private Long id;
        @Column(fillStrategy = ValueFillStrategy.class)
        private Integer intVal;
        @Column(fillStrategy = ValueFillStrategy.class)
        private Long longVal;
        @Column(fillStrategy = ValueFillStrategy.class)
        private Short shortVal;
        @Column(fillStrategy = ValueFillStrategy.class)
        private Byte byteVal;
        @Column(fillStrategy = ValueFillStrategy.class)
        private Double doubleVal;
        @Column(fillStrategy = ValueFillStrategy.class)
        private Float floatVal;
        @Column(fillStrategy = ValueFillStrategy.class)
        private BigDecimal decimalVal;
        @Column(fillStrategy = ValueFillStrategy.class)
        private BigInteger bigIntVal;
        @Column(fillStrategy = ValueFillStrategy.class)
        private String stringVal;
    }
}
