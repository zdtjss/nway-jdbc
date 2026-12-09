package com.nway.spring.jdbc.bean.processor;

import com.nway.spring.jdbc.annotation.Column;
import com.nway.spring.jdbc.annotation.enums.ColumnType;
import com.nway.spring.jdbc.sql.builder.SqlBuilderException;
import com.nway.spring.jdbc.util.ReflectionUtils;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.JdbcUtils;
import org.springframework.lang.Nullable;
import org.springframework.util.ClassUtils;
import org.springframework.util.StringUtils;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;


/**
 * {@link RowMapper} implementation that converts a row into a new instance
 * of the specified mapped target class. The mapped target class must be a
 * top-level class and it must have a default or no-arg constructor.
 *
 * <p>Column values are mapped based on matching the column name as obtained from result set
 * meta-data to public setters for the corresponding properties. The names are matched either
 * directly or by transforming a name separating the parts with underscores to the same name
 * using "camel" case.
 *
 * <p>Mapping is provided for fields in the target class for many common types, e.g.:
 * String, boolean, Boolean, byte, Byte, short, Short, int, Integer, long, Long,
 * float, Float, double, Double, BigDecimal, {@code java.util.Date}, etc.
 *
 * <p>To facilitate mapping between columns and fields that don't have matching names,
 * try using column aliases in the SQL statement like "select fname as first_name from customer".
 *
 * <p>For 'null' values read from the database, we will attempt to call the setter, but in the case of
 * Java primitives, this causes a TypeMismatchException. This class can be configured (using the
 * primitivesDefaultedForNullValue property) to trap this exception and use the primitives default value.
 * Be aware that if you use the values from the generated bean to update the database the primitive value
 * will have been set to the primitive's default value instead of null.
 *
 * <p>Please note that this class is designed to provide convenience rather than high performance.
 * For best performance, consider using a custom {@link RowMapper} implementation.
 *
 * <p>
 * 注：本类使用了{@link org.springframework.jdbc.core.BeanPropertyRowMapper}
 * 源码，新增了通过 {@link com.nway.spring.jdbc.annotation.Column}自定义表字段与bean属性的映射
 *
 * @param <T> the result type
 * @author Thomas Risberg
 * @author Juergen Hoeller
 * @author zdtjss@163.com
 * @see DataClassRowMapper
 * @since 2.5
 */
public class DefaultRowMapper<T> implements RowMapper<T> {

    /**
     * Logger available to subclasses.
     */
    protected final Log logger = LogFactory.getLog(getClass());

    /**
     * The class we are mapping to.
     */
    private final Class<T> mappedClass;

    /**
     * Map of the fields we provide mapping for. Key is column name (underscore format).
     */
    private final Map<String, Field> mappedFields;

    /**
     * Column index mapping for this mapper instance. Immutable after construction.
     */
    private final Map<String, Integer> columnIndexMap;

    /**
     * Cached no-arg constructor for the mapped class, resolved once at construction time.
     */
    private final Constructor<T> mappedConstructor;

    /**
     * Create a new {@code DefaultRowMapper} with column index mapping.
     * This instance is immutable and thread-safe after construction.
     *
     * @param mappedClass    the class that each row should be mapped to
     * @param columnIndexMap the mapping from column name to ResultSet column index
     */
    public DefaultRowMapper(Class<T> mappedClass, Map<String, Integer> columnIndexMap) {
        this.mappedClass = mappedClass;
        this.columnIndexMap = Collections.unmodifiableMap(new HashMap<>(columnIndexMap));
        this.mappedFields = buildMappedFields(mappedClass);
        try {
            this.mappedConstructor = mappedClass.getDeclaredConstructor();
            this.mappedConstructor.setAccessible(true);
        } catch (NoSuchMethodException e) {
            throw new SqlBuilderException("No default constructor found for " + mappedClass.getName(), e);
        }
    }

    /**
     * Build the field mapping metadata for the given class.
     */
    private Map<String, Field> buildMappedFields(Class<T> mappedClass) {
        Map<String, Field> fields = new HashMap<>();
        for (Field field : ReflectionUtils.getAllFields(mappedClass)) {
            if (Modifier.isStatic(field.getModifiers())) {
                continue;
            }
            Column column = field.getAnnotation(Column.class);
            if (column != null && ColumnType.IGNORE.equals(column.type())) {
                continue;
            }
            field.setAccessible(true);
            fields.put(annotationName(field), field);
        }
        return Collections.unmodifiableMap(fields);
    }

    /**
     * Convert a name in camelCase to an underscored name in lower case.
     * Any upper case letters are converted to lower case with a preceding underscore.
     *
     * @param name the original name
     * @return the converted name
     * @since 4.2
     */
    protected String underscoreName(String name) {
        if (!StringUtils.hasLength(name)) {
            return "";
        }

        StringBuilder result = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (Character.isUpperCase(c)) {
                result.append('_').append(Character.toLowerCase(c));
            } else {
                result.append(c);
            }
        }
        return result.toString();
    }

    private String annotationName(Field field) {
        Column columnAnnotation = field.getAnnotation(Column.class);
        if (columnAnnotation != null) {
            String columnName = columnAnnotation.value().length() == 0 ? columnAnnotation.name() : columnAnnotation.value();
            if (!(columnName == null || columnName.length() == 0)) {
                return columnName.toLowerCase(Locale.ROOT);
            }
        }
        return underscoreName(field.getName());
    }

    /**
     * Extract the values for all columns in the current row.
     * <p>Utilizes public setters and result set meta-data.
     *
     * @see java.sql.ResultSetMetaData
     */
    @Override
    public T mapRow(ResultSet rs, int rowNumber) throws SQLException {

        T mappedObject = getBeanInstance();

        for (Map.Entry<String, Integer> entry : columnIndexMap.entrySet()) {
            String column = entry.getKey();
            Field pd = this.mappedFields.get(column);
            if (pd != null) {
                try {
                    Class<?> pdType = pd.getType();
                    if (logger.isTraceEnabled()) {
                        logger.trace("Mapping column '" + column + "' to property '" + pd.getName() +
                                "' of type '" + ClassUtils.getQualifiedName(pdType) + "' index " + entry.getValue());
                    }
                    Object value = getColumnValue(rs, entry.getValue(), pdType);
                    setVal(mappedObject, pd, value);
                } catch (IllegalAccessException ex) {
                    throw new DataRetrievalFailureException(
                            "Unable to map column '" + column + "' to property '" + pd.getName() + "'", ex);
                }
            } else {
                // No PropertyDescriptor found
                if (rowNumber == 0 && logger.isDebugEnabled()) {
                    logger.debug("No property found for column '" + column + "' mapped");
                }
            }
        }

        return mappedObject;
    }

    /**
     * Retrieve a JDBC object value for the specified column.
     * <p>The default implementation calls
     * {@link JdbcUtils#getResultSetValue(java.sql.ResultSet, int, Class)}.
     * Subclasses may override this to check specific value types upfront,
     * or to post-process values return from {@code getResultSetValue}.
     *
     * @param rs        is the ResultSet holding the data
     * @param index     is the column index
     * @param paramType the target parameter type
     * @return the Object value
     * @throws SQLException in case of extraction failure
     * @see org.springframework.jdbc.support.JdbcUtils#getResultSetValue(java.sql.ResultSet, int, Class)
     * @since 5.3
     */
    @Nullable
    protected Object getColumnValue(ResultSet rs, int index, Class<?> paramType) throws SQLException {
        return JdbcUtils.getResultSetValue(rs, index, paramType);
    }

    protected T getBeanInstance() {
        try {
            return mappedConstructor.newInstance();
        } catch (InstantiationException | IllegalAccessException | InvocationTargetException e) {
            throw new SqlBuilderException(e);
        }
    }

    protected void setVal(Object mappedObject, Field field, Object value) throws IllegalAccessException {
        if (value == null && field.getType().isPrimitive()) {
            throw new DataRetrievalFailureException("字段 '" + field.getName() + "' 为 null，不能赋值给基本类型 "
                    + field.getType().getName() + "，请将实体属性改为包装类型");
        }
        field.set(mappedObject, value);
    }
}
