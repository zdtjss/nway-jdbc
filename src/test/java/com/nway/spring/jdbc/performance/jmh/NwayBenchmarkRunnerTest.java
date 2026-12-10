package com.nway.spring.jdbc.performance.jmh;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.openjdk.jmh.results.format.ResultFormatType;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.options.Options;
import org.openjdk.jmh.runner.options.OptionsBuilder;
import org.openjdk.jmh.runner.options.TimeValue;

/**
 * JMH 基准的运行入口，默认跳过。
 * <p>
 * 使用 {@code mvn test -Dnway.jmh=true -Dtest=NwayBenchmarkRunnerTest} 运行。
 */
@EnabledIfSystemProperty(named = "nway.jmh", matches = "true")
class NwayBenchmarkRunnerTest {

    @Test
    void runBenchmarks() throws Exception {
        Options options = new OptionsBuilder()
                .include(NwaySelectBenchmark.class.getSimpleName())
                .warmupIterations(1)
                .measurementIterations(1)
                .warmupTime(TimeValue.seconds(1))
                .measurementTime(TimeValue.seconds(1))
                .forks(0)
                .resultFormat(ResultFormatType.TEXT)
                .result("target/jmh-result.text")
                .build();

        new Runner(options).run();
    }
}
