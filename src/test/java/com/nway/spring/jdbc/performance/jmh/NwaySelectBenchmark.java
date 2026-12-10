package com.nway.spring.jdbc.performance.jmh;

import com.nway.spring.jdbc.H2TestDataSource;
import com.nway.spring.jdbc.SqlExecutor;
import com.nway.spring.jdbc.annotation.Column;
import com.nway.spring.jdbc.annotation.Table;
import com.nway.spring.jdbc.annotation.enums.ColumnType;
import com.nway.spring.jdbc.sql.SQL;
import lombok.Data;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 单表查询的 JMH 基准，覆盖按 ID、列表、分页、多值字段回填以及 JdbcTemplate 基线。
 * <p>
 * 通过 {@code mvn test -Dnway.jmh=true -Dtest=NwayBenchmarkRunnerTest} 运行。
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@State(Scope.Benchmark)
@Warmup(iterations = 2, time = 1)
@Measurement(iterations = 3, time = 1)
@Fork(0)
public class NwaySelectBenchmark {

    private static final int ROW_COUNT = 1000;
    private static final long QUERY_ID = 500L;

    private SqlExecutor executor;
    private JdbcTemplate jdbcTemplate;

    @Setup(Level.Trial)
    public void setUp() {
        DataSource dataSource = H2TestDataSource.create();
        executor = new SqlExecutor(dataSource);
        executor.afterPropertiesSet();
        jdbcTemplate = executor.getJdbcTemplate();

        List<Object[]> rows = new ArrayList<>(ROW_COUNT);
        for (long id = 1; id <= ROW_COUNT; id++) {
            rows.add(new Object[]{id, "name-" + id, 20 + (int) (id % 50)});
        }
        jdbcTemplate.batchUpdate("insert into t_user(id,name,age) values(?,?,?)", rows);
        jdbcTemplate.update("insert into t_user_tag(id,fk,tag,idx) values(?,?,?,?)",
                900001L, QUERY_ID, "tag-a", 1);
        jdbcTemplate.update("insert into t_user_tag(id,fk,tag,idx) values(?,?,?,?)",
                900002L, QUERY_ID, "tag-b", 2);
    }

    @Benchmark
    public BenchmarkUser queryById() {
        return executor.queryById(QUERY_ID, BenchmarkUser.class);
    }

    @Benchmark
    public List<BenchmarkUser> queryList() {
        return executor.queryList(SQL.query(BenchmarkUser.class));
    }

    @Benchmark
    public Object queryPage() {
        return executor.queryPage(SQL.query(BenchmarkUser.class).orderBy(BenchmarkUser::getId), 10, 20);
    }

    @Benchmark
    public BenchmarkUser queryWithMultiValue() {
        return executor.queryById(QUERY_ID, BenchmarkUser.class, "tag");
    }

    @Benchmark
    public BenchmarkUser jdbcTemplateQueryById() {
        return jdbcTemplate.queryForObject("select id,name,age from t_user where id = ?",
                (rs, rowNum) -> {
                    BenchmarkUser user = new BenchmarkUser();
                    user.setId(rs.getLong("id"));
                    user.setName(rs.getString("name"));
                    user.setAge(rs.getInt("age"));
                    return user;
                }, QUERY_ID);
    }

    @Data
    @Table("t_user")
    public static class BenchmarkUser {

        @Column(name = "id", type = ColumnType.ID)
        private Long id;

        private String name;

        private Integer age;

        @Column(name = "tag", type = ColumnType.MULTI_VALUE)
        private List<String> tags;
    }
}
