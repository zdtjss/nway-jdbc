package com.nway.spring.jdbc.sql;

import com.nway.spring.jdbc.annotation.Column;
import com.nway.spring.jdbc.annotation.MultiColumn;
import com.nway.spring.jdbc.annotation.Table;
import com.nway.spring.jdbc.annotation.enums.ColumnType;
import com.nway.spring.jdbc.sql.builder.SqlBuilderException;
import com.nway.spring.jdbc.sql.fill.FillStrategy;
import com.nway.spring.jdbc.sql.fill.NoneFillStrategy;
import com.nway.spring.jdbc.sql.function.SFunction;
import com.nway.spring.jdbc.sql.function.SSupplier;
import com.nway.spring.jdbc.sql.meta.ColumnInfo;
import com.nway.spring.jdbc.sql.meta.EntityInfo;
import com.nway.spring.jdbc.sql.meta.MultiValueColumnInfo;
import com.nway.spring.jdbc.sql.permission.NonePermissionStrategy;
import com.nway.spring.jdbc.sql.permission.PermissionStrategy;
import com.nway.spring.jdbc.sql.permission.WhereCondition;
import com.nway.spring.jdbc.util.ReflectionUtils;
import org.springframework.util.ConcurrentReferenceHashMap;

import java.io.Serializable;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.SerializedLambda;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

public class SqlBuilderUtils {

    private static final Pattern IDENTIFIER_PATTERN = Pattern.compile("[A-Za-z_][A-Za-z0-9_$]*(\\.[A-Za-z_][A-Za-z0-9_$]*)*");

    /**
     * 使用软引用，避免热部署/动态类场景下静态缓存导致的类加载器与内存泄漏
     */
    private static final Map<Class<?>, EntityInfo> ENTITY_INFO_MAP = new ConcurrentReferenceHashMap<>(256);
    private static final Map<Class<?>, SerializedLambda> SERIALIZED_LAMBDA_MAP = new ConcurrentReferenceHashMap<>(256);
    private static final Map<Class<? extends FillStrategy>, FillStrategy> FILL_STRATEGY_CACHE = new ConcurrentHashMap<>(16);
    private static final Map<Class<? extends PermissionStrategy>, PermissionStrategy> PERMISSION_STRATEGY_CACHE = new ConcurrentHashMap<>(16);

	private static EntityInfo buildEntityInfo(Class<?> clazz) {
		try {
			Field[] declaredFields = ReflectionUtils.getAllFields(clazz);
			EntityInfo entityInfo = new EntityInfo();
			entityInfo.setTableName(getTableName(clazz));
			entityInfo.setColumnList(new ArrayList<>(declaredFields.length));
			entityInfo.setMultiValue(new ArrayList<>(8));
			entityInfo.setColumnMap(new HashMap<>(declaredFields.length));
			Map<String, ColumnInfo> columnMap = entityInfo.getColumnMap();
			for (Field field : declaredFields) {
				if (Modifier.isStatic(field.getModifiers())) {
					continue;
				}
				Column column = field.getAnnotation(Column.class);
				if(column != null && ColumnType.IGNORE.equals(column.type())) {
					continue;
				}
				field.setAccessible(true);
				ColumnInfo columnInfo = new ColumnInfo();
				columnInfo.setColumnName(getColumnName(field));
				columnInfo.setField(field);
				if (column != null) {
					columnInfo.setFillStrategy(getFillStrategy(column.fillStrategy()));
					columnInfo.setPermissionStrategy(getPermissionStrategy(column.permissionStrategy()));
					if (ColumnType.ID.equals(column.type())) {
						if (entityInfo.getId() != null) {
							throw new SqlBuilderException("实体 " + clazz.getName() + " 配置了多个主键，只允许配置一个 @Column(type = ColumnType.ID)");
						}
						entityInfo.setId(columnInfo);
					} // 两种配置方式
					else if (isMultiVal(column)) {

						MultiColumn multiColumn = field.getAnnotation(MultiColumn.class);
						multiColumn = multiColumn == null ? column.sub() : multiColumn;

						MultiValueColumnInfo multiValueColumnInfo = new MultiValueColumnInfo();
						multiValueColumnInfo.setColumnName(columnInfo.getColumnName());
						multiValueColumnInfo.setField(columnInfo.getField());
						multiValueColumnInfo.setFillStrategy(columnInfo.getFillStrategy());
						multiValueColumnInfo.setPermissionStrategy(columnInfo.getPermissionStrategy());
						String defaultTableName = entityInfo.getTableName() + "_" + columnInfo.getColumnName();
						if (multiColumn != null) {
							multiValueColumnInfo.setTable(multiColumn.table().length() == 0 ? defaultTableName : multiColumn.table());
							multiValueColumnInfo.setKey(multiColumn.key());
							multiValueColumnInfo.setFk(multiColumn.fk());
							multiValueColumnInfo.setIdx(multiColumn.idx());
						}
						entityInfo.getMultiValue().add(multiValueColumnInfo);
					}
				}
				else {
					columnInfo.setFillStrategy(getFillStrategy(NoneFillStrategy.class));
					columnInfo.setPermissionStrategy(getPermissionStrategy(NonePermissionStrategy.class));
				}
				columnMap.put(field.getName(), columnInfo);
				// 多值字段在子表查
				if(column == null || !isMultiVal(column)) {
					entityInfo.getColumnList().add(columnInfo.getColumnName());
				}
			}
			if (entityInfo.getId() == null) {
				throw new SqlBuilderException("实体 " + clazz.getName()
						+ " 未配置主键，请在主键字段上添加 @Column(type = ColumnType.ID)");
			}
			// Pre-compute selectFillColumns to avoid per-query stream operations
			List<ColumnInfo> selectFillColumns = new ArrayList<>();
			for (ColumnInfo col : columnMap.values()) {
				if (col.getFillStrategy().isSupport(SqlType.SELECT)) {
					selectFillColumns.add(col);
				}
			}
			entityInfo.setSelectFillColumns(Collections.unmodifiableList(selectFillColumns));
			// Pre-build the comma-joined column string to avoid per-query Stream/String.join
			entityInfo.setAllColumnStr(String.join(",", entityInfo.getColumnList()));
			// 元数据缓存对外只读，避免被调用方修改后影响所有使用方
			entityInfo.setMultiValue(Collections.unmodifiableList(entityInfo.getMultiValue()));
			entityInfo.setColumnList(Collections.unmodifiableList(entityInfo.getColumnList()));
			entityInfo.setColumnMap(Collections.unmodifiableMap(entityInfo.getColumnMap()));
			return entityInfo;
		} catch (SqlBuilderException e) {
			throw e;
		} catch (Exception e) {
			throw new SqlBuilderException(e);
		}
	}

	private static FillStrategy getFillStrategy(Class<? extends FillStrategy> clazz) {
		return FILL_STRATEGY_CACHE.computeIfAbsent(clazz, k -> {
			try {
				return k.getConstructor().newInstance();
			} catch (Exception e) {
				throw new SqlBuilderException(e);
			}
		});
	}

	private static PermissionStrategy getPermissionStrategy(Class<? extends PermissionStrategy> clazz) {
		return PERMISSION_STRATEGY_CACHE.computeIfAbsent(clazz, k -> {
			try {
				return k.getConstructor().newInstance();
			} catch (Exception e) {
				throw new SqlBuilderException(e);
			}
		});
	}

	private static boolean isMultiVal(Column column) throws NoSuchMethodException {
		return ColumnType.MULTI_VALUE.equals(column.type()) || !Column.class.getDeclaredMethod("sub").getDefaultValue().equals(column.sub());
	}

	public static EntityInfo getEntityInfo(Class<?> clazz) {
		return ENTITY_INFO_MAP.computeIfAbsent(clazz, SqlBuilderUtils::buildEntityInfo);
	}

	/**
	 * 依据 Lambda 的实现类获取元数据。
	 * <p>
	 * 注意：继承场景下实现类是声明该方法的父类，如需按子类获取元数据，
	 * 请使用 {@link #getEntityInfo(Class, SFunction)}。
	 */
	public static <T, R> EntityInfo getEntityInfo(SFunction<T, R> lambda) {
		SerializedLambda serializedLambda = getSerializedLambda(lambda);
		try {
			final Class<?> clazz = Class.forName(serializedLambda.getImplClass().replace("/", "."));
			return ENTITY_INFO_MAP.computeIfAbsent(clazz, SqlBuilderUtils::buildEntityInfo);
		} catch (ClassNotFoundException e) {
			throw new SqlBuilderException(e);
		}
	}

	/**
	 * 指定实体类获取元数据，避免继承场景下按 Lambda 声明类取错元数据
	 */
	public static <T, R> EntityInfo getEntityInfo(Class<?> beanClass, SFunction<T, R> lambda) {
		return getEntityInfo(beanClass);
	}

	public static List<String> getColumnsWithoutId(Class<?> beanClass) {
		EntityInfo entityInfo = getEntityInfo(beanClass);
		List<String> columnList = new ArrayList<>(entityInfo.getColumnList());
		columnList.remove(entityInfo.getId().getColumnName());
		return columnList;
	}

	public static <T> String getColumn(SSupplier<T> lambda) {
		try {
			SerializedLambda serializedLambda = getSerializedLambda(lambda);
			return methodToColumn(Class.forName(serializedLambda.getImplClass().replace("/", ".")), serializedLambda.getImplMethodName());
		} catch (Exception e) {
			throw new SqlBuilderException(e);
		}
	}

	public static <T> String getColumn(Class<?> beanClass, SSupplier<T> lambda) {
		try {
			SerializedLambda serializedLambda = getSerializedLambda(lambda);
			return methodToColumn(beanClass, serializedLambda.getImplMethodName());
		} catch (Exception e) {
			throw new SqlBuilderException(e);
		}
	}

	public static <T, R> String getColumn(SFunction<T, R> lambda) {
		try {
			SerializedLambda serializedLambda = getSerializedLambda(lambda);
			return methodToColumn(Class.forName(serializedLambda.getImplClass().replace("/", ".")), serializedLambda.getImplMethodName());
		} catch (Throwable e) {
			throw new SqlBuilderException(e);
		}
	}

	public static <T, R> String getColumn(Class<?> beanClass, SFunction<T, R> lambda) {
		try {
			SerializedLambda serializedLambda = getSerializedLambda(lambda);
			return methodToColumn(beanClass, serializedLambda.getImplMethodName());
		} catch (Throwable e) {
			throw new SqlBuilderException(e);
		}
	}

	public static WhereCondition getWhereCondition(SqlType sqlType, ColumnInfo columnInfo) {
		if (columnInfo.getPermissionStrategy().getClass() == NonePermissionStrategy.class) {
			return null;
		}
		return columnInfo.getPermissionStrategy().getSqlSegment(sqlType, columnInfo.getColumnName());
	}

	public static <T extends Serializable> SerializedLambda getSerializedLambda(T lambda) {
		Class<?> funcClass = lambda.getClass();
		return Optional.ofNullable(SERIALIZED_LAMBDA_MAP.get(funcClass))
				.orElseGet(() -> {
					try {
						Method writeReplace = funcClass.getDeclaredMethod("writeReplace");
						writeReplace.setAccessible(true);
						SerializedLambda serializedLambda = (SerializedLambda) MethodHandles.lookup().unreflect(writeReplace).invoke(lambda);
						SERIALIZED_LAMBDA_MAP.put(funcClass, serializedLambda);
						return serializedLambda;
					} catch (Throwable e) {
						throw new SqlBuilderException(e);
					}
				});
	}

	private static String getColumnName(Field field) {
		Column column = field.getAnnotation(Column.class);
		if(column != null && (column.name().length() > 0 || column.value().length() > 0)) {
			return column.value().length() > 0 ? column.value() : column.name();
		}
		else {
			return fieldNameToColumn(field.getName());
		}
	}

	/**
	 * 先从obj中读取属性值，如果为null，则尝试通过FillStrategy读取，如果没有指定FillStrategy，则返回会null
	 *
	 * @param columnInfo
	 * @param obj
	 * @param sqlType
	 * @return
	 */
	public static Object getColumnValue(ColumnInfo columnInfo, Object obj, SqlType sqlType) {
		Field field = columnInfo.getField();
		Object objVal;
		try {
			objVal = field.get(obj);
		} catch (IllegalAccessException e) {
			throw new SqlBuilderException(e);
		}
		if (columnInfo.getFillStrategy().isSupport(sqlType)) {
			objVal = columnInfo.getFillStrategy().getValue(sqlType, objVal);
			objVal = convertValue(field.getType(), objVal, field.getName());
			try {
				field.set(obj, objVal);
			} catch (IllegalAccessException | IllegalArgumentException e) {
				throw new SqlBuilderException("字段 " + field.getName() + " 填充值类型不匹配，填充值类型："
						+ (objVal == null ? "null" : objVal.getClass().getName()), e);
			}
		}
		return objVal;
	}

	/**
	 * 填充策略返回的类型与字段类型不一致时（如雪花ID返回 long、字段为 Integer）做安全转换。
	 * 数值超出目标类型范围时抛出明确异常，避免静默截断产生错误主键。
	 */
	private static Object convertValue(Class<?> targetType, Object value, String fieldName) {
		if (value == null || !(value instanceof Number)) {
			return value;
		}
		Number number = (Number) value;
		if (Integer.class.equals(targetType) || Integer.TYPE.equals(targetType)) {
			long longValue = number.longValue();
			if (longValue < Integer.MIN_VALUE || longValue > Integer.MAX_VALUE) {
				throw new SqlBuilderException("字段 " + fieldName + " 为 Integer，填充值 " + longValue
						+ " 超出范围，请将字段类型改为 Long");
			}
			return number instanceof Integer ? value : (int) longValue;
		}
		if (Long.class.equals(targetType) || Long.TYPE.equals(targetType)) {
			return number instanceof Long ? value : number.longValue();
		}
		if (Short.class.equals(targetType) || Short.TYPE.equals(targetType)) {
			long longValue = number.longValue();
			if (longValue < Short.MIN_VALUE || longValue > Short.MAX_VALUE) {
				throw new SqlBuilderException("字段 " + fieldName + " 为 Short，填充值 " + longValue + " 超出范围");
			}
			return number instanceof Short ? value : (short) longValue;
		}
		if (Byte.class.equals(targetType) || Byte.TYPE.equals(targetType)) {
			long longValue = number.longValue();
			if (longValue < Byte.MIN_VALUE || longValue > Byte.MAX_VALUE) {
				throw new SqlBuilderException("字段 " + fieldName + " 为 Byte，填充值 " + longValue + " 超出范围");
			}
			return number instanceof Byte ? value : (byte) longValue;
		}
		if (Double.class.equals(targetType) || Double.TYPE.equals(targetType)) {
			return number instanceof Double ? value : number.doubleValue();
		}
		if (Float.class.equals(targetType) || Float.TYPE.equals(targetType)) {
			return number instanceof Float ? value : number.floatValue();
		}
		if (BigDecimal.class.equals(targetType)) {
			return number instanceof BigDecimal ? value : new BigDecimal(number.toString());
		}
		if (BigInteger.class.equals(targetType)) {
			if (number instanceof BigDecimal) {
				return ((BigDecimal) number).toBigInteger();
			}
			return number instanceof BigInteger ? value : BigInteger.valueOf(number.longValue());
		}
		return value;
	}
	
	public static String getTableNameFromCache(Class<?> entityClass) {
		return getEntityInfo(entityClass).getTableName();
	}

	private static String getTableName(Class<?> entityClass) {
		String tableName = "";
		Table table = entityClass.getAnnotation(Table.class);
		if(table != null) {
			tableName = table.value().length() > 0 ? table.value() : table.name();
		}
		if (tableName.length() != 0) {
			return tableName;
		}
		return fieldNameToColumn(entityClass.getSimpleName());
	}

	public static String fieldNameToColumn(String fieldName) {
		StringBuilder columnName = new StringBuilder();
		for(char c : fieldName.toCharArray()) {
			if(Character.isUpperCase(c)) {
				columnName.append('_').append(Character.toLowerCase(c));
			}
			else {
				columnName.append(c);
			}
		}
		return columnName.charAt(0) == '_' ? columnName.substring(1) : columnName.toString();
	}

	public static String columnToFieldName(String columnName) {
		StringBuilder str = new StringBuilder();
		char[] chars = columnName.toLowerCase().toCharArray();
		int underLineIdx = -1;
		for (int i = 0; i < chars.length; i++) {
			if (chars[i] == '_') {
				underLineIdx = i + 1;
			} else if (i == underLineIdx) {
				str.append(String.valueOf(chars[i]).toUpperCase());
			} else {
				str.append(chars[i]);
			}
		}
		return str.toString();
	}
	
	public static String methodToColumn(Class<?> beanClass, String methodName) {
		String fieldName = "";
		if (methodName.startsWith("is")) {
			fieldName = methodName.substring(2);
		}
		else if (methodName.startsWith("get") || methodName.startsWith("set")) {
			fieldName = methodName.substring(3);
		}
		else {
			throw new SqlBuilderException("无法解析属性名 '" + methodName + "'，方法名需以 'is'、'get' 或 'set' 开头");
		}
		if (fieldName.length() == 1 || (fieldName.length() > 1 && !Character.isUpperCase(fieldName.charAt(1)))) {
			fieldName = fieldName.substring(0, 1).toLowerCase(Locale.ENGLISH) + fieldName.substring(1);
		}
		ColumnInfo columnInfo = getEntityInfo(beanClass).getColumnMap().get(fieldName);
		if (columnInfo == null) {
			throw new SqlBuilderException("属性 '" + fieldName + "' 未映射数据库字段（可能不存在或标注了 @Column(type = ColumnType.IGNORE)）");
		}
		return columnInfo.getColumnName();
	}

	/**
	 * 校验表名等标识符，避免字符串拼接入 SQL 时引入注入风险。
	 * 仅接受字母、数字、下划线、$ 及 schema.table 形式的限定名。
	 */
	public static void checkIdentifier(String identifier) {
		if (identifier == null || !IDENTIFIER_PATTERN.matcher(identifier).matches()) {
			throw new SqlBuilderException("非法的表名/列名：" + identifier);
		}
	}

	public static String getIdName(Class<?> beanClass) {
		return getEntityInfo(beanClass).getId().getColumnName();
	}

	public static Object getIdValue(Class<?> beanClass, Object obj) {
		ColumnInfo columnInfo = getEntityInfo(beanClass).getId();
		try {
			return columnInfo.getField().get(obj);
		} catch (IllegalAccessException e) {
			throw new SqlBuilderException(e);
		}
	}

	public static Object[] getIdValue(Class<?> beanClass, List<?> objs) {
		Object[] idValList = new Object[objs.size()];
		ColumnInfo columnInfo = getEntityInfo(beanClass).getId();
		try {
			for (int i = 0; i < objs.size(); i++) {
				idValList[i] = columnInfo.getField().get(objs.get(i));
			}
		} catch (IllegalAccessException e) {
			throw new SqlBuilderException(e);
		}
		return idValList;
	}

}
