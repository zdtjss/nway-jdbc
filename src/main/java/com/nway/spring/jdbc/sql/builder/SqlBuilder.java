package com.nway.spring.jdbc.sql.builder;

import com.nway.spring.jdbc.sql.SqlBuilderUtils;
import com.nway.spring.jdbc.sql.SqlType;
import com.nway.spring.jdbc.sql.function.SFunction;
import com.nway.spring.jdbc.sql.function.SSupplier;
import com.nway.spring.jdbc.sql.meta.ColumnInfo;
import com.nway.spring.jdbc.sql.meta.EntityInfo;
import com.nway.spring.jdbc.sql.permission.NonePermissionStrategy;
import com.nway.spring.jdbc.sql.permission.WhereCondition;
import org.springframework.util.CollectionUtils;
import org.springframework.util.ObjectUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * SQL 条件构建基类。
 * <p>
 * 注意：以 String 传入列名的重载会把列名直接拼接到 SQL 中，仅应传入可信的标识符；
 * 用户输入必须通过值参数传入。表名通过 {@link #setTableName(String)} 设置时会做标识符校验。
 * <p>
 * Builder 通常只应构建一次；在 getSql() 之后继续调用 set()/columns() 等修改方法，
 * 可能导致 SQL 与参数顺序不一致。
 */
public abstract class SqlBuilder<X extends SqlBuilder<X>> implements ISqlBuilder {

    /**
     * 单条 IN 列表的最大元素个数：超过时拆分为多个 IN 条件，
     * 避免 Oracle 的 1000 项限制以及其他数据库的绑定变量数量限制
     */
    protected static final int IN_BATCH_SIZE = 1000;

    protected StringBuilder where = new StringBuilder(128);
    protected StringBuilder afterWhere = new StringBuilder(128);
    protected List<Object> param = new ArrayList<>();
    protected Class beanClass;
    private String tableName;

    /**
     * 查询条件一定是以where()方法开始，where后的第一个条件不要and
     */
    private boolean canAppendAnd = false;
    private boolean canAppendWhere = true;
    /**
     * false 表示不糊了无效值，即要在代码中使用if判断是否作为查询条件
     */
    private boolean ignoreInvalid = false;
    /**
     * true 判断空字符串和全null集合
     */
    private boolean ignoreInvalidDeep = false;
    /**
     * 是否允许无 where 条件的全表更新/删除
     */
    private boolean allowFullTable = false;
    /**
     * or() 后延迟追加 or，避免尾部 or() 生成非法 SQL
     */
    private boolean pendingOr = false;
    /**
     * like 值是否转义通配符 % 和 _
     */
    private boolean escapeLike = true;

    /**
     * 是否忽略权限
     */
    protected boolean ignorePower = false;

    /**
     * 权限条件是否已初始化（getSql 可能被多次调用，权限条件只追加一次）
     */
    private boolean permissionInited = false;

    protected final X thisObj = (X) this;

    protected SqlBuilder(Class beanClass) {
        this.beanClass = beanClass;
    }

    protected abstract SqlType getSqlType();

    @Override
    public <T> Class<T> getBeanClass() {
        return this.beanClass;
    }

    public String getTableName() {
        return tableName == null ? SqlBuilderUtils.getTableNameFromCache(beanClass) : tableName;
    }

    @Override
    public void setTableName(String tableName) {
       SqlBuilderUtils.checkIdentifier(tableName);
       this.tableName = tableName;
    }

    /**
     * 是否允许无 where 条件的全表更新/删除，默认 false。
     * 默认情况下无 where 条件将抛出 {@link SqlBuilderException}。
     */
    public X allowFullTable(boolean allowFullTable) {
        this.allowFullTable = allowFullTable;
        return thisObj;
    }

    protected boolean isAllowFullTable() {
        return allowFullTable;
    }

    /**
     * 是否转义 like 值中的 % 和 _，默认 true。
     */
    public X likeEscape(boolean escapeLike) {
        this.escapeLike = escapeLike;
        return thisObj;
    }

    protected X where() {
        if (canAppendWhere) {
            where.append(" where ");
        }
        canAppendWhere = false;
        return thisObj;
    }

    /**
     * 设置为false后，需要自己判断参数是否为空
     */
    public X ignoreInvalid(boolean ignoreInvalid) {
        this.ignoreInvalid = ignoreInvalid;
        return thisObj;
    }

    /**
     * true 忽略空字符串和全null的集合作为查询条件。
     * 传 false 只关闭 deep 判断，不影响 {@link #ignoreInvalid(boolean)} 的当前值。
     */
    public X ignoreInvalidDeep(boolean ignoreInvalidDeep) {
        this.ignoreInvalidDeep = ignoreInvalidDeep;
        if (ignoreInvalidDeep) {
            this.ignoreInvalid = true;
        }
        return thisObj;
    }

    public <T> X eq(SSupplier<T> val) {
        if(isInvalid(val.get())) {
            return thisObj;
        }
        appendAnd();
        appendCondition(val, " = ?");
        return thisObj;
    }

    public <T, R> X eq(SFunction<T, R> column, Object val) {
        if(isInvalid(val)) {
            return thisObj;
        }
        appendAnd();
        appendCondition(column, val, " = ?");
        return thisObj;
    }

    public X eq(String column, Object val) {
        if(isInvalid(val)) {
            return thisObj;
        }
        appendAnd();
        appendCondition(column, val, " = ?");
        return thisObj;
    }

    public <T> X ne(SSupplier<T> val) {
        if(isInvalid(val.get())) {
            return thisObj;
        }
        appendAnd();
        appendCondition(val, " <> ?");
        return thisObj;
    }

    public X ne(String column, Object val) {
        if(isInvalid(val)) {
            return thisObj;
        }
        appendAnd();
        appendCondition(column, val, " <> ?");
        return thisObj;
    }

    public <T, R> X ne(SFunction<T, R> column, Object val) {
        if(isInvalid(val)) {
            return thisObj;
        }
        appendAnd();
        appendCondition(column, val, " <> ?");
        return thisObj;
    }

    public <T> X gt(SSupplier<T> val) {
        if(isInvalid(val.get())) {
            return thisObj;
        }
        appendAnd();
        appendCondition(val, " > ?");
        return thisObj;
    }

    public X gt(String column, Object val) {
        if(isInvalid(val)) {
            return thisObj;
        }
        appendAnd();
        appendCondition(column, val, " > ?");
        return thisObj;
    }

    public <T, R> X gt(SFunction<T, R> column, Object val) {
        if(isInvalid(val)) {
            return thisObj;
        }
        appendAnd();
        appendCondition(column, val, " > ?");
        return thisObj;
    }

    public <T> X ge(SSupplier<T> val) {
        if(isInvalid(val.get())) {
            return thisObj;
        }
        appendAnd();
        appendCondition(val, " >= ?");
        return thisObj;
    }

    public X ge(String column, Object val) {
        if(isInvalid(val)) {
            return thisObj;
        }
        appendAnd();
        appendCondition(column, val, " >= ?");
        return thisObj;
    }

    public <T, R> X ge(SFunction<T, R> column, Object val) {
        if(isInvalid(val)) {
            return thisObj;
        }
        appendAnd();
        appendCondition(column, val, " >= ?");
        return thisObj;
    }

    public <T> X lt(SSupplier<T> val) {
        if(isInvalid(val.get())) {
            return thisObj;
        }
        appendAnd();
        appendCondition( val, " < ?");
        return thisObj;
    }

    public X lt(String column, Object val) {
        if(isInvalid(val)) {
            return thisObj;
        }
        appendAnd();
        appendCondition(column, val, " < ?");
        return thisObj;
    }

    public <T, R> X lt(SFunction<T, R> column, Object val) {
        if(isInvalid(val)) {
            return thisObj;
        }
        appendAnd();
        appendCondition(column, val, " < ?");
        return thisObj;
    }

    public <T> X le(SSupplier<T> val) {
        if(isInvalid(val.get())) {
            return thisObj;
        }
        appendAnd();
        appendCondition(val, " <= ?");
        return thisObj;
    }

    public X le(String column, Object val) {
        if(isInvalid(val)) {
            return thisObj;
        }
        appendAnd();
        appendCondition(column, val, " <= ?");
        return thisObj;
    }

    public <T, R> X le(SFunction<T, R> column, Object val) {
        if(isInvalid(val)) {
            return thisObj;
        }
        appendAnd();
        appendCondition(column, val, " <= ?");
        return thisObj;
    }

    public X like(SSupplier<String> val) {
        if(isInvalid(val.get())) {
            return thisObj;
        }
        appendAnd();
        appendCondition(SqlBuilderUtils.getColumn(beanClass, val), likeContains(val.get()), likeOp(false));
        return thisObj;
    }

    public X like(String column, String val) {
        if(isInvalid(val)) {
            return thisObj;
        }
        appendAnd();
        appendCondition(column, likeContains(val), likeOp(false));
        return thisObj;
    }

    public <T, R> X like(SFunction<T, R> column, Object val) {
        if(isInvalid(val)) {
            return thisObj;
        }
        appendAnd();
        appendCondition(SqlBuilderUtils.getColumn(beanClass, column), likeContains(String.valueOf(val)), likeOp(false));
        return thisObj;
    }

    public <T, R> X like(SFunction<T, R> column, Supplier<String> val) {
        if(isInvalid(val.get())) {
            return thisObj;
        }
        appendAnd();
        appendCondition(SqlBuilderUtils.getColumn(beanClass, column), likeContains(val.get()), likeOp(false));
        return thisObj;
    }

    public X notLike(SSupplier<String> val) {
        if(isInvalid(val.get())) {
            return thisObj;
        }
        appendAnd();
        appendCondition(SqlBuilderUtils.getColumn(beanClass, val), likeContains(val.get()), likeOp(true));
        return thisObj;
    }

    public X notLike(String column, Object val) {
        if(isInvalid(val)) {
            return thisObj;
        }
        appendAnd();
        appendCondition(column, likeContains(String.valueOf(val)), likeOp(true));
        return thisObj;
    }

    public <T, R> X notLike(SFunction<T, R> column, Object val) {
        if(isInvalid(val)) {
            return thisObj;
        }
        appendAnd();
        appendCondition(SqlBuilderUtils.getColumn(beanClass, column), likeContains(String.valueOf(val)), likeOp(true));
        return thisObj;
    }

    public <T, R> X notLike(SFunction<T, R> column, Supplier<String> val) {
        if(isInvalid(val.get())) {
            return thisObj;
        }
        appendAnd();
        appendCondition(SqlBuilderUtils.getColumn(beanClass, column), likeContains(val.get()), likeOp(true));
        return thisObj;
    }

    public <T> X likeLeft(SSupplier<T> val) {
        if(isInvalid(val.get())) {
            return thisObj;
        }
        appendAnd();
        appendCondition(SqlBuilderUtils.getColumn(beanClass, val), likeLeftValue(String.valueOf(val.get())), likeOp(false));
        return thisObj;
    }

    public X likeLeft(String column, String val) {
        if(isInvalid(val)) {
            return thisObj;
        }
        appendAnd();
        appendCondition(column, likeLeftValue(val), likeOp(false));
        return thisObj;
    }

    public <T, R> X likeLeft(SFunction<T, R> column, String val) {
        if(isInvalid(val)) {
            return thisObj;
        }
        appendAnd();
        appendCondition(SqlBuilderUtils.getColumn(beanClass, column), likeLeftValue(val), likeOp(false));
        return thisObj;
    }

    public <T, R> X likeLeft(SFunction<T, R> column, SSupplier<String> val) {
        if(isInvalid(val.get())) {
            return thisObj;
        }
        appendAnd();
        appendCondition(SqlBuilderUtils.getColumn(beanClass, column), likeLeftValue(val.get()), likeOp(false));
        return thisObj;
    }

    public X likeRight(SSupplier<String> val) {
        if(isInvalid(val.get())) {
            return thisObj;
        }
        appendAnd();
        appendCondition(SqlBuilderUtils.getColumn(beanClass, val), likeRightValue(val.get()), likeOp(false));
        return thisObj;
    }

    public X likeRight(String column, String val) {
        if(isInvalid(val)) {
            return thisObj;
        }
        appendAnd();
        appendCondition(column, likeRightValue(val), likeOp(false));
        return thisObj;
    }

    public <T, R> X likeRight(SFunction<T, R> column, String val) {
        if(isInvalid(val)) {
            return thisObj;
        }
        appendAnd();
        appendCondition(SqlBuilderUtils.getColumn(beanClass, column), likeRightValue(val), likeOp(false));
        return thisObj;
    }

    public <T, R> X likeRight(SFunction<T, R> column, SSupplier<String> val) {
        if(isInvalid(val.get())) {
            return thisObj;
        }
        appendAnd();
        appendCondition(SqlBuilderUtils.getColumn(beanClass, column), likeRightValue(val.get()), likeOp(false));
        return thisObj;
    }

    public <T, R> X isNull(SFunction<T, R> column) {
        appendAnd();
        where.append(SqlBuilderUtils.getColumn(beanClass, column)).append(" is null");
        return thisObj;
    }

    public <T> X isNull(SSupplier<T> column) {
        appendAnd();
        where.append(SqlBuilderUtils.getColumn(beanClass, column)).append(" is null");
        return thisObj;
    }

    public X isNull(String column) {
        appendAnd();
        where.append(column).append(" is null");
        return thisObj;
    }

    public <T, R> X isNotNull(SFunction<T, R> column) {
        appendAnd();
        where.append(SqlBuilderUtils.getColumn(beanClass, column)).append(" is not null");
        return thisObj;
    }

    public <T> X isNotNull(SSupplier<T> column) {
        appendAnd();
        where.append(SqlBuilderUtils.getColumn(beanClass, column)).append(" is not null");
        return thisObj;
    }

    public X isNotNull(String column) {
        appendAnd();
        where.append(column).append(" is not null");
        return thisObj;
    }

    public <T> X between(SSupplier<T> column, Supplier<T> leftVal, Supplier<T> rightVal) {
        appendBetween(SqlBuilderUtils.getColumn(beanClass, column), leftVal.get(), rightVal.get(), false);
        return thisObj;
    }

    public <T, R> X between(SFunction<T, R> column, Object leftVal, Object rightVal) {
        appendBetween(SqlBuilderUtils.getColumn(beanClass, column), leftVal, rightVal, false);
        return thisObj;
    }

    public <T, R, O> X between(SFunction<T, R> column, Supplier<O> leftVal, Supplier<O> rightVal) {
        appendBetween(SqlBuilderUtils.getColumn(beanClass, column), leftVal.get(), rightVal.get(), false);
        return thisObj;
    }

    public X between(String column, Object leftVal, Object rightVal) {
        appendBetween(column, leftVal, rightVal, false);
        return thisObj;
    }

    public <T> X between(String column, Supplier<T> leftVal, Supplier<T> rightVal) {
        appendBetween(column, leftVal.get(), rightVal.get(), false);
        return thisObj;
    }

    public <T> X notBetween(SSupplier<T> column, Supplier<T> leftVal, Supplier<T> rightVal) {
        appendBetween(SqlBuilderUtils.getColumn(beanClass, column), leftVal.get(), rightVal.get(), true);
        return thisObj;
    }

    public <T> X notBetween(String column, Supplier<T> leftVal, Supplier<T> rightVal) {
        appendBetween(column, leftVal.get(), rightVal.get(), true);
        return thisObj;
    }

    public X notBetween(String column, Object leftVal, Object rightVal) {
        appendBetween(column, leftVal, rightVal, true);
        return thisObj;
    }

    public <T, R, O> X notBetween(SFunction<T, R> column, Supplier<O> leftVal, Supplier<O> rightVal) {
        appendBetween(SqlBuilderUtils.getColumn(beanClass, column), leftVal.get(), rightVal.get(), true);
        return thisObj;
    }

    public <T, R> X notBetween(SFunction<T, R> column, Object leftVal, Object rightVal) {
        appendBetween(SqlBuilderUtils.getColumn(beanClass, column), leftVal, rightVal, true);
        return thisObj;
    }

    /**
     * between 只有一侧有值时自动降级为 &gt;=/&lt;=（notBetween 为 &gt;/&lt;），
     * 避免生成 between null and ? 这类永远不匹配的条件
     */
    private void appendBetween(String column, Object leftVal, Object rightVal, boolean not) {
        // null 侧必须降级，否则会生成 between null and ? 这类永远不匹配的条件
        boolean leftInvalid = leftVal == null || isInvalid(leftVal);
        boolean rightInvalid = rightVal == null || isInvalid(rightVal);
        if (leftInvalid && rightInvalid) {
            return;
        }
        appendAnd();
        if (leftInvalid) {
            where.append(column).append(not ? " > ?" : " <= ?");
            param.add(rightVal);
        } else if (rightInvalid) {
            where.append(column).append(not ? " < ?" : " >= ?");
            param.add(leftVal);
        } else {
            where.append(column).append(not ? " not between" : " between").append(" ? and ?");
            param.add(leftVal);
            param.add(rightVal);
        }
    }

    public X and(Consumer<X> whereBuilder) {
        pendingOr = false;
        X lq = createObj();
        whereBuilder.accept(lq);
        StringBuilder sql = lq.getWhere();
        if (sql.length() > 7) {
            appendAnd();
            where.append("(").append(sql.substring(6)).append(")");
            // 使用子构建器的原始参数，避免触发子构建器的权限条件初始化
            param.addAll(lq.param);
        }
        return thisObj;
    }

    public X or(Consumer<X> whereBuilder) {
        pendingOr = false;
        X lq = createObj();
        whereBuilder.accept(lq);
        StringBuilder sql = lq.getWhere();
        // where 的长度
        if (sql.length() > 7) {
            where();
            canAppendAnd = true;
            // where() 方法添加的 " where " 长度
            if(where.length() == 7) {
                where.append("(").append(sql.substring(6)).append(")");
            }
            else {
                where.append(" or (").append(sql.substring(6)).append(")");
            }
            // 使用子构建器的原始参数，避免触发子构建器的权限条件初始化
            param.addAll(lq.param);
        }
        return thisObj;
    }

    /**
     * 追加 or 连接符：实际在下一个条件追加时才写入 SQL，
     * 避免 or() 尾部调用生成非法 SQL
     */
    public <T> X or() {
        pendingOr = true;
        return thisObj;
    }

    private X createObj() {
        X lq;
        try {
            Class<X> aClass = (Class<X>) thisObj.getClass();
            lq = aClass.getDeclaredConstructor(Class.class).newInstance(beanClass);
        } catch (Exception e) {
            throw new SqlBuilderException(e);
        }
        // 继承无效值忽略策略，保证嵌套 and()/or() 与外层条件行为一致
        SqlBuilder<X> builder = lq;
        builder.ignoreInvalid = this.ignoreInvalid;
        builder.ignoreInvalidDeep = this.ignoreInvalidDeep;
        builder.escapeLike = this.escapeLike;
        return lq;
    }

    public X in(String column, Collection<?> val) {
        appendIn(column, val, false);
        return thisObj;
    }

    public <T, R> X in(SFunction<T, R> column, Collection<?> val) {
        appendIn(SqlBuilderUtils.getColumn(beanClass, column), val, false);
        return thisObj;
    }

    public X notIn(String column, Collection<?> val) {
        appendIn(column, val, true);
        return thisObj;
    }

    public <T, R> X notIn(SFunction<T, R> column, Collection<?> val) {
        appendIn(SqlBuilderUtils.getColumn(beanClass, column), val, true);
        return thisObj;
    }

    /**
     * IN 条件构建：
     * <ul>
     *   <li>null 集合在 ignoreInvalid 下忽略，否则抛出参数异常（异常信息包含字段名）；</li>
     *   <li>空集合在 ignoreInvalid 下忽略，否则生成 1 = 0（notIn 为 1 = 1）；</li>
     *   <li>元素超过 {@link #IN_BATCH_SIZE} 时拆分为多个 IN 条件，兼容 Oracle 的 1000 项限制。</li>
     * </ul>
     */
    private void appendIn(String column, Collection<?> val, boolean not) {
        // 开启自动判空时，null 集合与空集合/全 null 集合一样直接忽略
        if (isInvalid(val)) {
            return;
        }
        if (val == null) {
            throw new IllegalArgumentException("字段 " + column + " 的 " + (not ? "notIn" : "in") + " 集合参数不能为 null");
        }
        if (val.isEmpty()) {
            appendAnd();
            where.append(not ? "1 = 1" : "1 = 0");
            return;
        }
        appendAnd();
        List<?> values = val instanceof List ? (List<?>) val : new ArrayList<>(val);
        if (values.size() <= IN_BATCH_SIZE) {
            appendInSegment(column, values, not);
            param.addAll(values);
            return;
        }
        where.append('(');
        for (int start = 0; start < values.size(); start += IN_BATCH_SIZE) {
            if (start > 0) {
                where.append(not ? " and " : " or ");
            }
            appendInSegment(column, values.subList(start, Math.min(start + IN_BATCH_SIZE, values.size())), not);
        }
        where.append(')');
        param.addAll(values);
    }

    private void appendInSegment(String column, Collection<?> values, boolean not) {
        where.append(column).append(not ? " not in (" : " in (");
        int index = 0;
        for (Object ignored : values) {
            where.append(index++ == 0 ? "?" : ",?");
        }
        where.append(')');
    }

    private void appendAnd() {
        if (pendingOr) {
            pendingOr = false;
            if (canAppendAnd) {
                where.append(" or ");
            } else {
                where();
            }
            canAppendAnd = true;
            return;
        }
        if (canAppendAnd) {
            where.append(" and ");
        } else {
            where();
        }
        // canAppendAnd 只失效一次，只有在or()方法后第一次补充条件时，新补充的条件不需要 and
        canAppendAnd = true;
    }

    /**
     * 此方法应谨慎使用，如果有用户输入值，则可能存在SQL注入的风险。
     *
     * @param whereCondition
     * @return
     */
    public X appendCondition(WhereCondition whereCondition) {
        if (whereCondition != null && whereCondition.getExpr().length() > 0) {
            this.appendWhereCondition(whereCondition.getExpr());
            if (whereCondition.getValue() instanceof Collection) {
                this.param.addAll((Collection) whereCondition.getValue());
            }
            else if (ObjectUtils.isArray(whereCondition.getValue())) {
                this.param.addAll(CollectionUtils.arrayToList(whereCondition.getValue()));
            }
            else {
                this.param.add(whereCondition.getValue());
            }
        }
        return thisObj;
    }

    private X appendWhereCondition(String whereCondition) {
        appendAnd();
        where.append(' ').append(whereCondition).append(' ');
        return thisObj;
    }

    private <T> void appendCondition(SSupplier<T> val, String op) {
        where.append(SqlBuilderUtils.getColumn(beanClass, val)).append(op);
        param.add(val.get());
    }

    private <T, R> void appendCondition(SFunction<T, R> column, Object val, String op) {
        where.append(SqlBuilderUtils.getColumn(beanClass, column)).append(op);
        param.add(val);
    }

    private void appendCondition(String column, Object val, String op) {
        where.append(column).append(op);
        param.add(val);
    }

    private String likeContains(String val) {
        return "%" + escapeLikeValue(val) + "%";
    }

    private String likeLeftValue(String val) {
        return "%" + escapeLikeValue(val);
    }

    private String likeRightValue(String val) {
        return escapeLikeValue(val) + "%";
    }

    /**
     * 转义 like 通配符，使用 '/' 作为转义符，避免反斜杠在不同数据库中的歧义
     */
    private String escapeLikeValue(String val) {
        if (!escapeLike || val == null) {
            return val;
        }
        StringBuilder escaped = new StringBuilder(val.length() + 8);
        for (int i = 0; i < val.length(); i++) {
            char c = val.charAt(i);
            if (c == '/' || c == '%' || c == '_') {
                escaped.append('/');
            }
            escaped.append(c);
        }
        return escaped.toString();
    }

    private String likeOp(boolean not) {
        String op = not ? " not like ?" : " like ?";
        return escapeLike ? op + " escape '/'" : op;
    }

    /**
     *
     * 当ignoreInvalid为true时，说明需要程序自动判断参数是否有效，否则，需要调用者判断。
     *
     * 判断逻辑：null和空集合为无效值，空字符串和基本类型的默认值是有效值
     *
     * @param val 是无效的吗
     * @return true 无效
     */
    protected boolean isInvalid(Object val) {
        // ignoreInvalid false 表示不忽略无效参数  不需要判断参数是否有效
        // ignoreInvalid true 表示忽略无效参数  需要工具判断参数值是否有效
        if (!ignoreInvalid) {
            // 不需要工具判断参数是否有效时 返回false  则填充条件的方法会进行添加查询条件  当用户传入无效参数  程序会抛出异常  而不会导致数据越权
            return false;
        }
        if (val instanceof Collection && CollectionUtils.isEmpty((Collection) val)) {
            return true;
        }
        if (ignoreInvalidDeep) {
            if (val instanceof String) {
                return val.toString().length() == 0;
            }
            if (val instanceof Collection) {
                return ((Collection) val).stream().noneMatch(Objects::nonNull);
            }
        }
        return val == null;
    }

    public void ignorePermission() {
        this.ignorePower = true;
    }

    /**
     * 丢弃尾部未跟条件的 or()，避免权限条件被错误地用 or 连接
     */
    protected void discardPendingOr() {
        this.pendingOr = false;
    }

    protected void initPermission() {
        if (permissionInited) {
            return;
        }
        permissionInited = true;
        discardPendingOr();
        EntityInfo entityInfo = SqlBuilderUtils.getEntityInfo(beanClass);
        for (ColumnInfo columnInfo : entityInfo.getColumnMap().values()) {
            if (columnInfo.getPermissionStrategy().getClass() == NonePermissionStrategy.class) {
                continue;
            }
            appendCondition(SqlBuilderUtils.getWhereCondition(getSqlType(), columnInfo));
        }
    }

    protected StringBuilder getWhere() {
        return this.where;
    }

    @Override
    public String getSql() {
        if (!this.ignorePower) {
            initPermission();
        }
        String sql = this.where.toString();
        // 以where结尾  有可能是因为忽略无效条件导致的
        if (sql.endsWith(" where ")) {
            sql = sql.substring(0, sql.length() - 8);
        }
        return sql + afterWhere.toString();
    }

    @Override
    public List<Object> getParam() {
        // 即使调用方先取参数，也保证权限条件参数已初始化，避免 SQL 与参数不匹配
        if (!this.ignorePower) {
            initPermission();
        }
        return param;
    }
}
