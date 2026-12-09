package com.nway.spring.jdbc.bean.processor.asm;

import com.nway.spring.jdbc.bean.processor.BeanProcessor;
import com.nway.spring.jdbc.bean.processor.DefaultRowMapper;
import org.springframework.dao.IncorrectResultSizeDataAccessException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.JdbcUtils;
import org.springframework.util.ConcurrentReferenceHashMap;

import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Function;

public class AsmBeanProcessor implements BeanProcessor {

    /**
     * 使用软引用缓存，避免热部署时生成的 Mapper 类与类加载器无法释放
     */
    private static final ConcurrentMap<String, RowMapper<?>> localCache = new ConcurrentReferenceHashMap<>(256);

    private Function<ResultSet, String> sqlExtractor;

    @Override
    public <T> List<T> toBeanList(ResultSet rs, Class<T> mappedClass) throws SQLException {

        int rowNum = 0;

        RowMapper<T> mapper = getMapper(rs, mappedClass);

        final List<T> results = new ArrayList<>();
        while (rs.next()) {
            results.add(mapper.mapRow(rs, rowNum++));
        }

        return results;
    }

    @Override
    public <T> T toBean(ResultSet rs, Class<T> mappedClass) throws SQLException {

        RowMapper<T> mapper = getMapper(rs, mappedClass);
        T row = mapper.mapRow(rs, 0);
        if (rs.next()) {
            throw new IncorrectResultSizeDataAccessException("查询到多条符合条件的数据", 1);
        }
        return row;
    }

    public void setSqlExtractor(Function<ResultSet, String> extractor) {
        this.sqlExtractor = extractor;
    }

    private <T> RowMapper<T> getMapper(ResultSet rs, Class<T> mappedClass) throws SQLException {

        String cacheKey = null;
        if (sqlExtractor != null) {
            cacheKey = sqlExtractor.apply(rs);
        }

        LinkedHashMap<String, Integer> columnIndexMap = null;
        if (cacheKey == null) {
            columnIndexMap = getColumnIndex(rs);
            cacheKey = buildCacheKey(mappedClass, columnIndexMap);
        }

        // Fast path: cache hit (no locking, no allocation)
        RowMapper<T> mapper = (RowMapper<T>) localCache.get(cacheKey);
        if (mapper != null) {
            return mapper;
        }

        if (columnIndexMap == null) {
            columnIndexMap = getColumnIndex(rs);
        }

        // 不支持的字段类型/setter/匿名类等场景回退到反射映射，保证功能正确
        if (!AsmRowMapper.isSupported(mappedClass, columnIndexMap)) {
            RowMapper<T> fallbackMapper = new DefaultRowMapper<>(mappedClass, columnIndexMap);
            RowMapper<T> existing = (RowMapper<T>) localCache.putIfAbsent(cacheKey, fallbackMapper);
            return existing != null ? (RowMapper<T>) existing : fallbackMapper;
        }

        // Slow path: generate ASM mapper. Use putIfAbsent to avoid blocking other buckets
        // during bytecode generation. Accept rare duplicate generation at startup over
        // holding a bucket lock for ~5ms during ASM class creation.
        RowMapper<T> newMapper = new AsmRowMapper<>(mappedClass, columnIndexMap);
        RowMapper<T> existing = (RowMapper<T>) localCache.putIfAbsent(cacheKey, newMapper);
        return existing != null ? (RowMapper<T>) existing : newMapper;
    }

    /**
     * Build cache key using class name + column name + position.
     * Positions must be included: the generated mapper hard-codes rs.getX(index),
     * so the same column set in a different order must not share a mapper.
     */
    private String buildCacheKey(Class<?> clazz, LinkedHashMap<String, Integer> columnIndexMap) {
        StringBuilder sb = new StringBuilder(clazz.getName().length() + columnIndexMap.size() * 16);
        sb.append(clazz.getName());
        for (Map.Entry<String, Integer> entry : columnIndexMap.entrySet()) {
            sb.append('|').append(entry.getKey()).append(':').append(entry.getValue());
        }
        return sb.toString();
    }

    /**
     * 列标签统一转小写，兼容 Oracle/H2/DB2 等返回大写列标签的数据库
     */
    private LinkedHashMap<String, Integer> getColumnIndex(ResultSet rs) throws SQLException {

        ResultSetMetaData rsmd = rs.getMetaData();
        int columnCount = rsmd.getColumnCount();
        LinkedHashMap<String, Integer> columnIndex = new LinkedHashMap<>(columnCount);

        for (int index = 1; index <= columnCount; index++) {
            columnIndex.put(JdbcUtils.lookupColumnName(rsmd, index).toLowerCase(Locale.ROOT), index);
        }
        return columnIndex;
    }

}
