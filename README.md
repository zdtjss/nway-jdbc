# Nway JDBC

**单表 CRUD，不必再写 Mapper XML。**

Nway JDBC 是一个基于 Spring JdbcTemplate 的单表操作工具：无需继承类、实现接口或编写 Mapper XML，配置数据源即可获得类型安全的 Lambda 条件、分页、自动填充、数据权限、逻辑删除和单字段多值能力。在仓库自带的基准测试中，单表查询性能不输 MyBatis，明显高于 MyBatis-Plus。

[![Maven Central](https://img.shields.io/maven-central/v/com.github.zdtjss/nway-jdbc?label=Maven%20Central)](https://search.maven.org/artifact/com.github.zdtjss/nway-jdbc)
[![Java](https://img.shields.io/badge/Java-8%2B-orange)](https://github.com/zdtjss/nway-jdbc)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)

> 维护状态：项目自 2014 年演进至今，当前发布版本 1.7.6。已进入稳定维护阶段，不追求高频发版，更新以问题修复和兼容性改进为主；欢迎通过 Issue 反馈。

## 30 秒了解

| 你关心的问题 | 答案 |
| --- | --- |
| 这是什么？ | 基于 Spring JdbcTemplate 的单表 CRUD 增强工具，不是完整 ORM。 |
| 解决什么痛点？ | 少写 Mapper XML、硬编码字段名、重复的判空 `if`、重复的创建人/时间填充、数据权限、逻辑删除和多值子表读写代码。 |
| 为什么值得用？ | 零侵入、Lambda 类型安全、单表能力完整、性能可复现；随时可以退回原生 JdbcTemplate，或与 MyBatis 共存。 |
| 怎么快速开始？ | 加依赖 → 配置 `SqlExecutor` → 给实体加注解 → 调用 API，见 [快速开始](#快速开始)。 |

## 核心特性

- **零侵入**：不需要继承基类、实现接口或编写 Mapper XML；只需配置数据源，并在实体字段上标注表/列映射。
- **类型安全的 Lambda 条件**：`User::getName`、`user::getName` 或字符串列名三种写法，编译期即可发现字段错误。
- **可选的条件自动判空**：按需开启后，可按档忽略 `null`、空集合、空字符串等无效条件，减少大量 `if`。
- **自动填充与数据权限**：通过策略自动填充主键、时间、创建人/修改人等；查询、修改、删除自动附加权限条件。
- **逻辑删除与单字段多值**：配置策略后逻辑删除开箱即用；多选字典、标签等一个字段对应多个值的场景，自动读写子表。
- **分页与性能**：内置 Oracle、MySQL、MariaDB、H2 分页；元数据与 SQL 类型缓存，单表查询性能不输 MyBatis。
- **安全防呆**：内置更新/删除构造器默认禁止无 `where` 操作，`like` 自动转义通配符，`IN` 超 1000 项自动拆分，SQL 参数默认不打印。

## 适合谁，不适合谁

| 适合 | 不适合 |
| --- | --- |
| 后台管理、配置中心、字典、订单等以单表 CRUD 为主的 Spring 项目 | 以复杂多表关联、报表 SQL 为核心的项目 |
| 想保留 SQL 可控性，又不想写大量 Mapper/XML 的团队 | 需要 JPA 实体关系、懒加载、级联、脏检查等完整 ORM 能力的项目 |
| 需要动态条件、分页、数据权限、逻辑删除、多值字典的统一实现 | 需要分库分表、分布式事务、复合主键的项目 |
| 希望从 JdbcTemplate 平滑增强，或与 MyBatis 共存的项目 | 需要自动生成 DDL、数据库版本迁移的项目 |

## 典型场景

| 场景 | 用到的能力 |
| --- | --- |
| 后台管理列表 | Lambda 条件、可选判空、分页、排序、`queryListMap` |
| 多租户/部门数据范围 | `PermissionStrategy` |
| 逻辑删除 | `LogicFieldStrategy` / `LogicFieldIntStrategy` |
| 多选字典/标签 | `MULTI_VALUE` 子表、`withMVColumn`、`mvIn` |
| 批量导入/更新 | `batchInsert`、`batchUpdateById`、`BatchUpdateBuilder` |
| 与 MyBatis 共存 | 工具类按需使用，复杂 SQL 交给 MyBatis 或 JdbcTemplate |

以上场景均有对应 API，部分场景已在仓库测试中覆盖。

**目录**：[快速开始](#快速开始) · [选型对比](#与同类方案的区别) · [核心用法](#核心用法) · [质量保障](#质量保障) · [性能](#性能) · [适用边界](#适用边界与已知约束) · [FAQ](#faq) · [贡献指南](#贡献指南)

## 快速开始

> 示例代码省略 import，请按 IDE 提示导入 `com.nway.spring.jdbc` 下的类及 Spring 相关类。

### 环境要求

| 依赖 | 要求 |
| --- | --- |
| JDK | 8+（支持 8/11/17/21，编译目标 Java 8） |
| Spring | 基于 Spring JDBC 5.3.x 编译与测试；Spring Boot 2.4+（Spring 5.3）可直接使用，更早的 Spring 5.x 请自行验证 |
| 数据库 | 任意提供 JDBC 驱动的数据库；内置分页支持 Oracle、MySQL、MariaDB、H2 |
| ASM | 可选，仅使用 `AsmBeanProcessor` 时需要 |

> `spring-jdbc` 与 `spring-tx` 在本项目中是 `provided` 依赖，不会被传递引入。Spring Boot 项目引入 `spring-boot-starter-jdbc` 即可；传统 Spring 项目需自行引入 `spring-jdbc`、`spring-tx`。
>
> 本项目以 Spring 5.3.x 编译和测试。Spring Boot 3 / Spring Framework 6 尚未在本仓库测试中验证，建议先在测试环境确认。

### 1. 添加依赖

Maven：

```xml
<dependency>
    <groupId>com.github.zdtjss</groupId>
    <artifactId>nway-jdbc</artifactId>
    <version>1.7.6</version>
</dependency>
```

Gradle：

```groovy
implementation 'com.github.zdtjss:nway-jdbc:1.7.6'
```

### 2. 配置 SqlExecutor

Spring Boot / Java 配置：

```java
@Configuration
public class NwayJdbcConfig {

    @Bean
    public SqlExecutor sqlExecutor(DataSource dataSource) {
        return new SqlExecutor(dataSource);
    }
}
```

传统 Spring XML：

```xml
<bean id="sqlExecutor" class="com.nway.spring.jdbc.SqlExecutor">
    <property name="dataSource" ref="dataSource"/>
</bean>
```

> 本项目不提供独立的 Spring Boot Starter；注册 `SqlExecutor` Bean 即可。

如果不是交给 Spring 管理，需要手动初始化：

```java
SqlExecutor sqlExecutor = new SqlExecutor(dataSource);
sqlExecutor.afterPropertiesSet();
```

### 3. 定义实体

```java
@Table("t_user")
public class User {

    @Column(type = ColumnType.ID, fillStrategy = NumberIdStrategy.class)
    private Long id;

    private String name;
    private Integer status;

    @Column(name = "power", type = ColumnType.MULTI_VALUE)
    private List<String> powerList;

    // 需要无参构造；示例使用 setter 赋值，也可用 Lombok @Data
    // getter / setter ...
}
```

- 表名默认驼峰转下划线：`UserRole` → `user_role`，可用 `@Table` 覆盖。
- 列名默认驼峰转下划线：`userName` → `user_name`，可用 `@Column` 覆盖。
- `@Column` 请标注在**字段**上；主键必须且只能标注一个 `ColumnType.ID`。
- 主键可由数据库自增（不设置 `fillStrategy`，插入时留空），也可用内置 `NumberIdStrategy`、`StringIdStrategy`、`UuidStrategy` 或自定义策略生成。
- 默认反射映射直接写字段，不强制 getter/setter；但实体必须有无参构造。

### 4. 第一个 CRUD

```java
@Service
public class UserService {

    @Autowired
    private SqlExecutor sqlExecutor;

    public void demo() {
        // 新增：null 字段不参与 insert，数据库默认值生效
        User user = new User();
        user.setName("张三");
        user.setStatus(1);
        sqlExecutor.insert(user);

        // 按主键查询
        User dbUser = sqlExecutor.queryById(user.getId(), User.class);

        // 动态条件 + 排序
        List<User> users = sqlExecutor.queryList(
                SQL.query(User.class)
                        .ignoreInvalidDeep(true)
                        .eq(User::getStatus, 1)
                        .like(User::getName, "张")
                        .orderByDesc(User::getId));

        // 分页
        Page<User> page = sqlExecutor.queryPage(
                SQL.query(User.class).eq(User::getStatus, 1), 1, 10);

        // 按主键更新：null 字段不参与 update
        dbUser.setStatus(0);
        sqlExecutor.updateById(dbUser);

        // 按主键删除
        sqlExecutor.deleteById(dbUser.getId(), User.class);
    }
}
```

> `ignoreInvalidDeep(true)` 是可选的自动判空开关，默认关闭，原因见[条件自动判空](#条件自动判空)。

**下一步**

- 想了解条件、排序、分组：[条件构造](#条件构造)
- 想做分页、数据权限、逻辑删除、多值字段：[核心用法](#核心用法)
- 想知道和 MyBatis-Plus 的差异：[与同类方案的区别](#与同类方案的区别)

## 与同类方案的区别

Nway JDBC 不是另一个 MyBatis，也不是完整 ORM。它的定位是：**把 Spring JdbcTemplate 之上的单表重复代码收敛到一个工具类里**。

- **与 MyBatis / MyBatis-Plus**：MyBatis 擅长复杂多表 SQL 和存量 Mapper 体系；MyBatis-Plus 在其上提供 BaseMapper、Lambda Wrapper、自动填充、逻辑删除等能力。Nway JDBC 不引入 Mapper 接口/XML，直接基于 JdbcTemplate，额外内置单字段多值子表读写和按字段配置的数据权限策略。两者可以在同一项目中共存。
- **与 Spring Data JPA / Hibernate**：JPA 提供实体关系、懒加载、级联、脏检查等完整 ORM 语义；Nway JDBC 不管理实体生命周期，不映射关联对象，SQL 行为更直接、可控，适合单表高吞吐 CRUD。
- **与原生 JdbcTemplate**：JdbcTemplate 只提供 SQL 执行和行映射；Nway JDBC 在其上补齐条件构造、分页、填充、权限、逻辑删除、多值子表等单表能力，同时保留 `getJdbcTemplate()` 和替换 `BeanProcessor` 的扩展点。

**一句话选型**

| 你的情况 | 建议 |
| --- | --- |
| 单表为主，想少写 Mapper/XML，保留 SQL 可控性 | Nway JDBC |
| 复杂多表 SQL、已有 MyBatis 生态 | MyBatis / MyBatis-Plus |
| 需要完整 ORM、实体关系、持久化上下文 | Spring Data JPA / Hibernate |

## 核心用法

### 实体映射

| 项目 | 默认规则 | 自定义 |
| --- | --- | --- |
| 表名 | 类名驼峰转下划线，如 `UserRole` → `user_role` | `@Table("t_user")` |
| 列名 | 字段名驼峰转下划线，如 `userName` → `user_name` | `@Column("user_name")` |
| 主键 | 必须标注，且只能有一个 | `@Column(type = ColumnType.ID)` |
| 忽略字段 | — | `@Column(type = ColumnType.IGNORE)` |
| 多值字段 | — | `@Column(type = ColumnType.MULTI_VALUE)` + `@MultiColumn` |

`ColumnType` 取值：

- `COMMON`：普通字段，默认值。
- `ID`：主键字段。
- `IGNORE`：不参与数据库读写。
- `MULTI_VALUE`：单字段多值，数据保存在独立子表。

注意：

- `@Column` 标注在字段上，不是 getter 上。
- Nway 的 `@Table`、`@Column` 与 JPA 注解同名，请导入 `com.nway.spring.jdbc.annotation.Table` 和 `com.nway.spring.jdbc.annotation.Column`；如需同时使用 JPA 注解，请使用全限定名或避免同名导入。
- 实体必须有无参构造；域对象建议使用包装类型，基本类型遇到数据库 `null` 会抛异常。
- 默认反射映射直接写字段，不强制 getter/setter；使用 `AsmBeanProcessor` 时会优先调用 setter，不支持时自动回退反射。
- 一个实体只支持一个主键，暂不支持复合主键。
- 结果集列标签不区分大小写，兼容 Oracle/H2 等返回大写列名的数据库。

### 增删改

**对象操作**

| API | 说明 |
| --- | --- |
| `insert(obj)` | 单条新增；null 字段不参与 insert |
| `batchInsert(list)` | 批量新增；返回实际成功行数 |
| `updateById(obj)` | 按主键更新；null 字段不参与 update |
| `updateById(obj, fields...)` | 只更新指定字段 |
| `batchUpdateById(list[, fields...])` | 按主键批量更新 |
| `deleteById(id, type)` | 按主键删除；配置逻辑删除时转为更新 |
| `batchDeleteById(ids, type)` | 按主键批量删除 |

```java
// 单条新增
int inserted = sqlExecutor.insert(user);

// 批量新增
int batchInserted = sqlExecutor.batchInsert(userList);

// 按主键更新
int updated = sqlExecutor.updateById(user);

// 按主键只更新指定字段
int updatedFields = sqlExecutor.updateById(user, User::getName, User::getStatus);

// 批量按主键更新
int batchUpdated = sqlExecutor.batchUpdateById(userList);

// 按主键删除
int deleted = sqlExecutor.deleteById(id, User.class);
```

> `updateById` 会跳过 null 字段。`batchUpdateById` 与 `batchUpdate` 不会跳过 null：未赋值的主表字段会作为 `NULL` 写入（多值字段仍遵循 null 忽略、空集合清空）。批量更新时请使用 `batchUpdateById(list, fields...)` 或 `BatchUpdateBuilder.columns(...)` 限定需要更新的列，或确保对象数据完整。
>
> `updateById(obj, fields...)` / `batchUpdateById(list, fields...)` 只处理指定字段；如果指定列表不包含更新时间等填充字段，更新填充不会自动追加。
>
> `batchInsert` 以整批数据决定写入列：只要某一行某列有值，该列就会写入；其他行该列为 null 时会写入 `NULL`，而不是使用数据库默认值。

**SQL 构造器**

```java
// 新增
InsertBuilder insert = SQL.insert(User.class).use(user);
sqlExecutor.update(insert);

// 更新：status = 1，login_count = login_count + 1
UpdateBuilder update = SQL.update(User.class)
        .set(User::getStatus, 1)
        .increase(User::getLoginCount)
        .eq(User::getId, 100L);
sqlExecutor.update(update);

// 删除
DeleteBuilder delete = SQL.delete(User.class).eq(User::getStatus, 0);
sqlExecutor.delete(delete);
```

- `UpdateBuilder.increase(...)` 固定执行 `column = column + 1`；其他步长请使用原生 SQL 或 `JdbcTemplate.update`。
- 新增、更新、删除构造器统一通过 `sqlExecutor.update(builder)` 执行；`DeleteBuilder` 也可以调用 `sqlExecutor.delete(builder)`。
- `SQL.insert` / `SQL.update` / `SQL.delete` 构造器只执行主表 SQL，不会自动读写多值子表；需要多值字段自动保存时使用对象方法，或 `sqlExecutor.batchUpdate(BatchUpdateBuilder)`。

**批量更新构造器**

```java
BatchUpdateBuilder batch = SQL.batchUpdate(User.class)
        .columns(User::getStatus)
        .addCondition(User::getId, SqlOperator.EQ)
        .use(userList);

int count = sqlExecutor.batchUpdate(batch);
```

> `SqlOperator` 位于 `com.nway.spring.jdbc.sql.builder` 包。

- `columns(...)` 指定要更新的列；不指定则更新除主键外的所有字段。
- 显式指定 `columns(...)` 时不会自动追加更新填充字段；如需更新时间，请把对应字段加入 `columns(...)`。
- `addCondition(...)` 只支持 AND 连接，建议只使用 `SqlOperator.EQ`；范围条件可能影响非预期数据。
- 默认必须指定 `where` 条件，确认需要全表更新时可调用 `allowFullTable(true)`。

### 查询

| API | 说明 |
| --- | --- |
| `queryById(id, type)` | 按主键查询，查不到返回 `null` |
| `queryOne(builder)` | 预期只有一条；多于一条抛 `IncorrectResultSizeDataAccessException` |
| `queryFirst(builder)` | 只取第一条，查不到返回 `null`；适合查最新一条，建议配合 `orderBy` |
| `queryList(builder)` | 列表查询，查不到返回空 `List` |
| `queryList(ids, type)` | 按主键集合查询 |
| `queryListMap(builder, key)` | 查询后按 key 转 `Map`；key 重复保留第一条 |
| `queryPage(builder, page, pageSize)` | 分页查询 |
| `count(builder)` / `exist(builder)` | 计数 / 存在性判断 |
| `queryBean(sql, type, args...)` | 原生 SQL 查单条；多条抛异常，查不到返回 `null` |
| `queryList(sql, type, args...)` | 原生 SQL 查列表，查不到返回空 `List` |
| `queryPage(sql, params, page, pageSize, type)` | 原生 SQL 分页 |

```java
// 动态条件
QueryBuilder builder = SQL.query(User.class)
        .ignoreInvalidDeep(true)
        .eq(User::getStatus, query.getStatus())
        .like(User::getName, query.getName());

List<User> users = sqlExecutor.queryList(builder);

// 预期唯一
User user = sqlExecutor.queryOne(builder);

// 最新一条
User latest = sqlExecutor.queryFirst(
        SQL.query(User.class).orderByDesc(User::getId));

// 按主键集合
List<User> usersByIds = sqlExecutor.queryList(Arrays.asList(100L, 101L), User.class);

// 列表转 Map
Map<Long, User> userMap = sqlExecutor.queryListMap(builder, User::getId);

// 原生 SQL
User raw = sqlExecutor.queryBean(
        "select * from t_user where user_name like ? and status = ?",
        User.class, "%张%", 1);
```

- `queryOne` 最多读取 2 条数据：既校验唯一性，又避免无谓的全量扫描；查不到返回 `null`，多于一条抛异常。
- `queryFirst` 基于分页只取 1 条；不指定 `orderBy` 时结果由数据库决定。
- `queryFirst` / `queryOne` 适合从大量数据中通过非索引字段查询预期单行数据的场景，可减少数据扫描。
- `queryFirst`、`queryOne`、`exist` 依赖分页支持；使用不支持的数据库时需先配置 `PaginationSupport`。
- `queryPage` 的 `page <= 0` 或 `pageSize <= 0` 会退化为全量查询，数据量大时请避免。
- `queryListMap` 的 key 重复时保留先出现的记录。

### 条件构造

所有条件方法支持三种写法：

```java
// 1) Lambda 方法引用 + 值
SQL.query(User.class).eq(User::getStatus, 1);

// 2) Lambda 属性引用：字段名和值都来自 user
SQL.query(User.class).eq(user::getName);

// 3) 字符串列名 + 值
SQL.query(User.class).eq("user_name", "张三");
```

支持的方法：`eq`、`ne`、`gt`、`ge`、`lt`、`le`、`like`、`notLike`、`likeLeft`、`likeRight`、`isNull`、`isNotNull`、`between`、`notBetween`、`in`、`notIn`、`and`、`or`。

#### 条件自动判空

默认**关闭**，即所有传入值都会作为条件参与 SQL。需要自动忽略无效值时，按需开启：

```java
SQL.query(User.class)
   .ignoreInvalid(true)        // 忽略 null、空集合
   .ignoreInvalidDeep(true)    // 进一步忽略空字符串、元素全为 null 的集合
   .eq(User::getStatus, status)
   .like(User::getName, name);
```

| 设置 | 会被忽略的无效值 |
| --- | --- |
| 默认 | 不忽略；`in` 空集合会生成 `1 = 0` |
| `ignoreInvalid(true)` | `null`、空集合 |
| `ignoreInvalidDeep(true)` | `null`、空集合、空字符串、元素全为 `null` 的集合 |

> `ignoreInvalidDeep(true)` 会自动开启 `ignoreInvalid`。嵌套的 `and(...)` / `or(...)` 会继承外层的判空设置。
>
> 安全提示：自动判空会“省略条件”，只应在“传值为空时本来就不该作为条件”的场景开启。租户、权限、数据范围等安全条件不要依赖自动判空，否则可能扩大数据范围。
>
> 注意：默认未开启判空时，`like` / `likeLeft` / `likeRight` 传入 `null` 会按字符串 `"null"` 拼接通配符（如 `%null%`），`eq` 会生成 `column = NULL` 条件，`between` 会保留 null 参数。请在调用前判断，或开启 `ignoreInvalid` / `ignoreInvalidDeep`。

#### 括号与 or

```java
SQL.query(User.class)
   .eq(User::getStatus, 1)
   .and(sql -> sql.like(User::getName, "张").or().like(User::getName, "李"))
   .or(sql -> sql.eq(User::getAge, 18));
```

#### 其他条件行为

- `between` 只有一侧有值时，会自动降级为 `>=` 或 `<=`；`notBetween` 降级为 `>` 或 `<`。
- `in` 的集合为 `null` 会抛异常；空集合默认生成 `1 = 0`（`notIn` 为 `1 = 1`），开启判空后忽略。
- `in` / `notIn` 元素超过 1000 个时自动拆分，兼容 Oracle 的 1000 项限制。
- `like` 默认转义 `%`、`_` 及转义符 `/` 自身，并追加 `escape '/'`；如需按数据库默认行为处理，可调用 `likeEscape(false)`。
- `appendCondition(WhereCondition)` 直接拼接 SQL 片段；如果片段包含用户输入，存在 SQL 注入风险，请只拼接可信内容。
- 内置的 `UpdateBuilder` / `DeleteBuilder` / `BatchUpdateBuilder` 默认要求 `where` 条件；确认需要全表操作时调用 `allowFullTable(true)`。

#### 排序、分组与其他

```java
// distinct + 只查询指定字段
SQL.query(User.class)
   .distinct()
   .withColumn(User::getDeptId)
   .eq(User::getStatus, 1);

// 排序
SQL.query(User.class)
   .eq(User::getStatus, 1)
   .orderByDesc(User::getCreateTime)
   .andOrderByAsc(User::getId);

// 分组 + having
SQL.query(User.class)
   .withColumn(User::getDeptId)
   .eq(User::getStatus, 1)
   .groupBy(User::getDeptId)
   .having(sql -> sql.gt("count(*)", 10))
   .orderBy(User::getDeptId);

// 排除指定字段
SQL.query(User.class)
   .excludeColumn("password")
   .eq(User::getStatus, 1);
```

> `withColumn(...)` 与 `excludeColumn(...)` 同时使用时，以 `withColumn(...)` 为准。

#### 忽略数据权限

实体配置了数据权限后，查询、更新、删除都会自动附加权限条件。某次操作需要跳过时：

```java
QueryBuilder builder = SQL.query(User.class).eq(User::getStatus, 1);
builder.ignorePermission();
```

`QueryBuilder`、`UpdateBuilder`、`DeleteBuilder` 支持 `ignorePermission()`；`BatchUpdateBuilder` 与 `batchUpdateById` 不支持，需要自行处理。该操作会绕过数据范围限制，请谨慎使用。

> `queryById` 没有直接的 `ignorePermission()` 参数；需要绕过时可构造 `QueryBuilder` 并调用 `ignorePermission()`，再用 `queryOne` 查询。

### 分页

内置分页支持：

| 数据库 | 实现 | 说明 |
| --- | --- | --- |
| Oracle | `OraclePaginationSupport` | `ROWNUM` |
| MySQL | `MysqlPaginationSupport` | `LIMIT` |
| MariaDB | `MysqlPaginationSupport` | `LIMIT` |
| H2 | `MysqlPaginationSupport` | 使用 MySQL 语法（`LIMIT`） |
| 其他 | 自定义 `PaginationSupport` | 通过 `setPaginationSupport` 引入 |

```java
// 构造器分页
Page<User> page = sqlExecutor.queryPage(
        SQL.query(User.class)
                .eq(User::getStatus, 1)
                .orderBy(User::getId),
        1, 10);

// 原生 SQL + Bean
Page<User> pageBySql = sqlExecutor.queryPage(
        "select * from t_user where status = ? order by id",
        new Object[]{1}, 1, 10, User.class);

// 原生 SQL + Map
Page<Map<String, Object>> pageByMap = sqlExecutor.queryPage(
        "select * from t_user where id <> ? order by id",
        new Object[]{0}, 1, 10);
```

`Page` 常用方法：

```java
page.getPageData();    // 当前页数据 List<T>
page.getTotalCount();  // 总数据条数，等价于 getTotal()
page.getPageSize();    // 页面大小
page.getPageCount();   // 总页数
page.getCurrentPage(); // 当前页码
```

- 分页方言在首次使用分页时探测，不阻塞应用启动。
- 查不到数据时返回 `getTotalCount() == 0` 的 `Page`，`getPageData()` 为空列表。
- `queryPage` 的 `Map` 版本返回的 key 会按下划线转驼峰处理（如 `user_name` → `userName`）。
- 统计 SQL 采用“子查询包裹”并在外层去掉 `order by`，兼容 `group by`、`distinct`、函数型排序等场景；已在 H2 边界测试中覆盖。
- 其他数据库实现 `PaginationSupport`：

```java
public class MyPaginationSupport implements PaginationSupport {

    @Override
    public PageDialect buildPaginationSql(String sql, int page, int pageSize) {
        long offset = (long) (page - 1) * pageSize;
        return new PageDialect(sql + " limit ?, ?", offset, pageSize);
    }
}
```

```java
sqlExecutor.setPaginationSupport(new MyPaginationSupport());
```

### 自动填充

在实体字段上通过 `@Column(fillStrategy = ...)` 配置：

```java
@Column(type = ColumnType.ID, fillStrategy = NumberIdStrategy.class)
private Long id;

@Column(fillStrategy = LocalDateTimeNow.class)
private LocalDateTime updateTime;
```

内置填充策略：

| 策略类 | 说明 |
| --- | --- |
| `NumberIdStrategy` | 数值型主键生成（雪花算法） |
| `StringIdStrategy` | 字符串型主键生成（雪花算法） |
| `UuidStrategy` | UUID 主键生成（去掉连字符） |
| `LocalDateTimeNow` | 新增和更新时填充当前时间 |
| `LocalDateTimeNowOnInsert` | 仅新增时填充当前时间 |

> 多实例部署使用雪花 ID 时，请通过 `-Dnway.workerId` / `-Dnway.datacenterId` 或环境变量 `NWAY_WORKER_ID` / `NWAY_DATACENTER_ID` 指定唯一值。未配置时按 MAC + PID 自动推导，容器环境下 PID 可能相同，存在碰撞风险。

自定义填充策略：

```java
public class CreateByFillStrategy implements FillStrategy {

    @Override
    public boolean isSupport(SqlType sqlType) {
        return SqlType.INSERT == sqlType;
    }

    @Override
    public Object getValue(SqlType sqlType, Object val) {
        return val != null ? val : CurrentUser.getId();
    }
}
```

```java
@Column(fillStrategy = CreateByFillStrategy.class)
private Long createBy;
```

- 大多数内置策略只在字段值为 `null` 时填充；`LocalDateTimeNow` 在更新时会覆盖为当前时间。
- `FillStrategy` / `PermissionStrategy` 通过无参构造实例化并缓存，不能直接依赖 Spring 注入；可通过静态上下文或 `ThreadLocal` 获取当前用户。
- 填充在新增、修改时按 `isSupport(SqlType)` 触发；删除时仅逻辑删除策略会参与。

### 数据权限

在实体字段上通过 `@Column(permissionStrategy = ...)` 配置：

```java
public class DeptPermissionStrategy implements PermissionStrategy {

    @Override
    public WhereCondition getSqlSegment(SqlType sqlType, String column) {
        Long deptId = CurrentUser.getDeptId();
        if (deptId == null) {
            // 无占位符的条件传空集合，避免参数个数不匹配
            return new WhereCondition("1 = 0", Collections.emptyList());
        }
        return new WhereCondition(column + " = ?", deptId);
    }
}
```

```java
@Column(permissionStrategy = DeptPermissionStrategy.class)
private Long deptId;
```

- 配置后，查询、更新、删除会自动附加权限条件，`queryById` 也不例外；`insert` 不附加权限条件。
- `PermissionStrategy.getSqlSegment` 返回 `null` 表示不追加条件。
- `ignorePermission()` 可跳过某次查询/更新/删除的权限条件，请谨慎使用。
- 权限条件在 SQL 构建阶段追加，不受 `ignoreInvalid` 影响；如无必要不要调用 `ignorePermission()`。

### 逻辑删除

使用内置的 `LogicFieldStrategy`（Boolean 标记）或 `LogicFieldIntStrategy`（整数标记）：

```java
@Column(fillStrategy = LogicFieldStrategy.class, permissionStrategy = LogicFieldStrategy.class)
private Boolean delFlag;
```

```java
@Column(fillStrategy = LogicFieldIntStrategy.class, permissionStrategy = LogicFieldIntStrategy.class)
private Integer delFlag;
```

配置后：

- 新增时自动填充未删除标记（Boolean 为 `false`，整数为 `0`）。
- `delete` / `deleteById` / `batchDeleteById` 自动转为更新删除标记。
- 查询、更新、删除自动附加“未删除”条件。
- 每个实体建议只配置一个逻辑删除字段；配置后 `delete` 一律转为逻辑删除，物理删除请使用原生 `JdbcTemplate` 或移除该策略。
- 即使调用 `ignorePermission()`，`delete` 仍会重写为逻辑删除；但查询、更新、删除中的“未删除”条件也会被跳过，可能操作到已删除数据，请谨慎使用。

自定义逻辑删除字段可继承 `LogicFieldStrategy` 并覆盖 `getValue` / `getSqlSegment`；`DeleteBuilder` 通过 `instanceof LogicFieldStrategy` 识别逻辑删除字段。

### 单字段多值

对于 `ColumnType.MULTI_VALUE` 字段，数据保存在独立子表。默认子表名为“主表名 + 当前字段名”，例如 `t_user` 的 `powerList` 对应 `t_user_power`：

```sql
CREATE TABLE `t_user_power` (
    `id` bigint NOT NULL,               -- 子表主键，固定字段
    `fk` bigint DEFAULT NULL,           -- 主表主键，类型与主表主键一致
    `power` varchar(255) DEFAULT NULL,  -- @Column 配置的字段名
    `idx` int DEFAULT NULL,             -- 排序用
    PRIMARY KEY (`id`),
    KEY `idx_user_power_fk` (`fk`)
);
```

```java
@Column(name = "power", type = ColumnType.MULTI_VALUE)
private List<String> powerList;
```

使用 `@MultiColumn` 自定义子表名及字段名：

```java
@Column(name = "mv", type = ColumnType.MULTI_VALUE)
@MultiColumn(table = "t_user_mv", key = "pk_id", fk = "foreign_key", idx = "seq")
private List<String> mvList;
```

读写方式：

```java
// 保存：随主对象自动保存（insert / updateById / batchInsert / batchUpdateById）
user.setPowerList(Arrays.asList("read", "write"));
sqlExecutor.insert(user);

// 查询：通过 withMVColumn 指定需要加载的多值字段
QueryBuilder builder = SQL.query(User.class)
        .eq(User::getId, 100L)
        .withMVColumn(User::getPowerList);
List<User> users = sqlExecutor.queryList(builder);

// 按主键查询时加载多值字段
User user = sqlExecutor.queryById(100L, User.class, User::getPowerList);

// 按多值字段筛选主表：生成 exists 子查询，不会产生重复主表数据
QueryBuilder byPower = SQL.query(User.class)
        .mvIn(User::getPowerList, Arrays.asList("read"));
```

- 多值字段类型必须是 `java.util.List`；子表主键暂支持数值类型。
- 更新时遵循 **null 忽略、空集合清空**：属性为 `null` 不修改子表，属性为空集合时清空该主键对应的子表数据。
- 查询时只有显式指定 `withMVColumn`（或 `queryById` 的多值字段重载）才会加载子表数据，避免不必要的额外查询。
- 子表没有数据时，加载后的多值字段通常为 `null`；需要空集合语义时可在业务层转换。
- `mvIn` 的空集合行为与 `in` 一致：默认生成 `1 = 0`，开启判空后忽略；`null` 集合会抛异常。
- 删除主表数据不会自动清理多值子表；物理删除时请自行删除子表数据，或使用数据库外键级联/逻辑删除。
- 建议为子表 `fk` 字段建索引；主表与子表的一致性需要事务保证。

### 事务

`SqlExecutor` 不主动开启事务，行为与 `JdbcTemplate` 一致：加入调用方已有事务。多值字段的保存涉及主表和子表，建议用 Spring 事务包裹：

```java
@Transactional
public void saveUser(User user) {
    sqlExecutor.insert(user);
}
```

如果不在事务中，主表成功、子表失败时可能产生不一致数据。

### 深度自定义

| 扩展点 | 用法 |
| --- | --- |
| `JdbcTemplate` | 继承并覆盖相关方法，`sqlExecutor.setJdbcTemplate(...)` |
| 行映射 | 实现 `BeanProcessor`，`setBeanProcessor(...)`；内置 `DefaultBeanProcessor` 与 `AsmBeanProcessor` |
| 分页 | 实现 `PaginationSupport`，`setPaginationSupport(...)` |
| 填充/权限 | 实现 `FillStrategy` / `PermissionStrategy`，在 `@Column` 上配置 |
| 日志 | `setLogParams(true)` 输出参数值；默认只输出参数个数，避免敏感信息泄露 |
| 原生访问 | `getJdbcTemplate()` 直接执行复杂 SQL |

使用 `AsmBeanProcessor` 需自行引入 ASM（provided）：

```xml
<dependency>
    <groupId>org.ow2.asm</groupId>
    <artifactId>asm</artifactId>
    <version>9.2</version>
</dependency>
```

```java
sqlExecutor.setBeanProcessor(new AsmBeanProcessor());
```

ASM 理论上更快，但作者自测差距不明显；默认反射实现已足够，ASM 适合作为可选优化。遇到不支持的字段类型或 setter 时，`AsmBeanProcessor` 会自动回退到反射映射。

## 质量保障

- `SqlExecutorTest` / `QueryBuilderTest`：CRUD、条件构造、分页、多值字段等主流程。
- `SqlExecutorBoundaryTest`：基于 H2 内存库的边界回归，覆盖大小写列标签、分页 count、空主键、全表操作保护、多值字段、`like` 转义、尾部 `or()` 等场景。
- `SqlExecutorAsmTest`：ASM 行映射。
- `FillStrategyTest`：字符串主键、UUID 与自定义填充策略。

以上测试均位于仓库的 `src/test` 下；`SqlExecutorBoundaryTest` 基于 H2 内存库，可直接运行，完整测试默认需要本地 MySQL（见[贡献指南](#贡献指南)）。

## 性能

### 设计上的优化

- 实体元数据、列映射、SQL 类型使用缓存，避免每次调用重复反射/解析。
- 查询列字符串预构建，减少每次查询的字符串拼接。
- `DefaultBeanProcessor` 缓存行映射器；`AsmBeanProcessor` 可生成字节码映射（可选）。
- 多值子表写入合并为批量操作，减少数据库往返。
- 分页方言首次使用时才探测，不阻塞应用启动。

### 基准测试

仓库自带：

- `OrderPerformanceTest`：单线程顺序执行。
- `ConcurrentPerformanceTest`：多线程并发。
- 测试代码位于 `src/test/java/com/nway/spring/jdbc/performance`，覆盖 Nway JDBC、Spring JDBC、MyBatis、MyBatis-Plus、Hibernate、JPA 等实现。
- 性能测试默认标记为 `@Disabled`，需要本地数据库与测试数据，按需启用。

在作者使用 vs-java 项目 + JMeter 的测试中（实际结果随环境变化）：

| 场景 | 相对 MyBatis-Plus | 相对 MyBatis |
| --- | --- | --- |
| 分页查询 TPS | 约高 1 倍 | 约高 20%+ |
| 列表查询 TPS | 约高 60% | 约高 40% |

| 分页查询 | 列表查询 |
| --- | --- |
| ![分页响应时间](rsp-page.png) | ![列表响应时间](rsp-list.png) |
| ![分页 TPS](tps-page.png) | ![列表 TPS](tps-list.png) |

> 性能数据来自作者环境下的基准测试，不代表所有硬件、数据库和业务 SQL 的表现。建议在你的数据库和数据结构上复现后再做选型决策。

## 适用边界与已知约束

| 边界 | 说明 |
| --- | --- |
| 单表定位 | 不提供多表 join 的条件构造与对象映射；复杂多表建议使用视图、MyBatis 或原生 SQL。 |
| 主键 | 每个实体必须且只能有一个 `ColumnType.ID` 主键；暂不支持复合主键。 |
| 实体 | 必须有无参构造；建议使用包装类型，基本类型遇到数据库 `null` 会抛异常。 |
| 多值字段 | 字段类型必须为 `List`；子表主键暂支持数值类型；主表与子表一致性需事务保证；删除主表不会自动清理子表。 |
| 分页 | 内置 Oracle、MySQL、MariaDB、H2；其他数据库需实现 `PaginationSupport`。`queryFirst`、`queryOne`、`exist` 也依赖分页支持。 |
| 事务 | `SqlExecutor` 不主动开启事务，加入调用方 Spring 事务；多值字段写操作建议加事务。 |
| ORM 能力 | 不提供实体关系、懒加载、级联、脏检查、一级缓存、分布式事务、分库分表、DDL 生成、内置乐观锁。 |
| 逻辑删除 | 每个实体建议只配置一个逻辑删除字段；配置后 `delete` 一律转为更新，物理删除需使用原生 JdbcTemplate。 |
| 策略实例 | `FillStrategy` / `PermissionStrategy` 通过无参构造实例化并缓存，不能直接依赖 Spring 注入。 |
| 原始 SQL | `appendCondition` 直接拼接 SQL，包含用户输入时存在注入风险。 |

## FAQ

**Q：Nway JDBC 和 MyBatis-Plus 怎么选？**

A：单表为主、使用 Spring JdbcTemplate 技术栈、想少写 Mapper/XML、需要内置多值子表或按字段配置数据权限时，选 Nway JDBC；复杂多表 SQL、存量 MyBatis 体系、需要 MyBatis-Plus 生态时，选 MyBatis-Plus。两者可以在同一项目中共存，按模块选择即可。

**Q：必须使用 Spring Boot 吗？**

A：不必须。任何提供 `DataSource` 的 Spring JDBC 项目都可以使用，XML 与 Java 配置均可。非 Spring 管理时，手动调用 `sqlExecutor.afterPropertiesSet()` 完成初始化。

**Q：支持哪些数据库？**

A：CRUD 走标准 JDBC，理论上支持所有提供 JDBC 驱动的数据库。分页内置 Oracle、MySQL、MariaDB、H2；其他数据库实现 `PaginationSupport` 后通过 `setPaginationSupport` 引入。`queryFirst`、`queryOne`、`exist` 也依赖分页支持。

**Q：为什么查询条件没生效？**

A：默认 `ignoreInvalid` 为 `false`，传入 `null` 仍会作为条件参与 SQL，通常会查不到数据。需要自动忽略无效值时，使用 `ignoreInvalid(true)` 或 `ignoreInvalidDeep(true)`。租户、权限等安全条件不要依赖自动判空。

**Q：为什么更新/删除报“必须指定 where 条件”？**

A：这是内置构造器的防呆保护，避免误操作全表。请补充 `where` 条件；确认需要全表更新/删除时，调用 `allowFullTable(true)`。

**Q：主键怎么生成？**

A：数据库自增时，主键留空且不配置 `fillStrategy`；应用侧生成可用 `NumberIdStrategy`（雪花数值）、`StringIdStrategy`（雪花字符串）、`UuidStrategy`（UUID），也可以实现 `FillStrategy` 自定义。每个实体必须标注且只标注一个 `ColumnType.ID`。

**Q：多值字段的 `null` 和空集合有什么区别？**

A：更新时，`null` 表示不修改子表，空集合表示清空子表；插入时按集合内容写入。查询时只有指定 `withMVColumn`（或使用 `queryById` 的多值字段重载）才会加载子表数据。

**Q：复杂多表查询怎么办？**

A：本工具专注单表。复杂多表可使用视图、MyBatis 或原生 SQL；也可以多次单表查询后在内存组装。仓库性能测试覆盖了“多次单表查询后组装对象”的场景。

**Q：如何打印 SQL 和参数？**

A：将 `com.nway.spring.jdbc` 的日志级别设为 `debug` 可打印 SQL；默认只打印参数个数。需要输出参数值时调用 `sqlExecutor.setLogParams(true)`，并注意避免打印密码等敏感信息。

**Q：`updateById` 为什么不能把字段更新为 null？**

A：`updateById` 为安全起见忽略 null 字段。需要显式置空时，使用 `UpdateBuilder.set(column, null)`（默认未开启判空）或原生 SQL。

**Q：能和现有 JdbcTemplate / MyBatis 共存吗？**

A：可以。Nway JDBC 是工具类，不接管全局数据访问；可以与 `JdbcTemplate`、MyBatis 在同一项目中共存，按表或模块选择使用。

**Q：旧文档里的 `queryBean(builder)`、`queryForBean`、`batchUpdate().set()` 还能用吗？**

A：当前版本没有这些方法。单条查询请用 `queryOne(builder)` 或 `queryFirst(builder)`；原生 SQL 单条查询用 `queryBean(sql, type, args...)`；批量更新使用 `BatchUpdateBuilder.columns(...)` + `addCondition(...)`。

## 贡献指南

欢迎 Issue 和 PR。问题反馈：[Gitee Issues](https://gitee.com/nway/Nway-JDBC/issues) / [GitHub Issues](https://github.com/zdtjss/nway-jdbc/issues)。

**报告问题** 请尽量包含：

- Nway JDBC 版本、JDK 版本、Spring/Spring Boot 版本；
- 数据库类型与版本；
- 最小可复现代码或 SQL、实体定义；
- 期望结果与实际结果、异常堆栈（如有）。

**本地构建与测试**

```bash
# H2 边界测试，无需外部数据库
mvn -Dtest=SqlExecutorBoundaryTest test

# 完整测试：默认连接本地 MySQL 的 nway 库
mvn test

# 覆盖数据库连接
mvn test -DDB_URL="jdbc:mysql://localhost:3306/nway?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai&useSSL=false" -DDB_USERNAME=root -DDB_PASSWORD=your_password
```

完整测试默认读取 `src/test/resources/datasource.xml` 中的 MySQL 配置，可用 `DB_URL`、`DB_USERNAME`、`DB_PASSWORD` 覆盖。

**提交 PR**

- 保持 Java 8 兼容；
- 新增/修改行为请补充测试；
- 性能相关改动请附测试环境、方法和结果；
- 一个 PR 尽量只做一件事；
- 不要提交数据库密码、密钥等敏感信息。

## License

[Apache License 2.0](LICENSE)

## 链接

- Gitee：https://gitee.com/nway/Nway-JDBC
- GitHub：https://github.com/zdtjss/nway-jdbc
- Maven Central：https://search.maven.org/artifact/com.github.zdtjss/nway-jdbc

---

如果 Nway JDBC 帮你减少了 Mapper XML 和样板代码，欢迎在 Gitee / GitHub 点一个 Star，或推荐给正在做单表 CRUD 的同事。
