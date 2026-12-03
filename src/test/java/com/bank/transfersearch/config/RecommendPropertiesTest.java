package com.bank.transfersearch.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 校验 application.yml 中的 {@code search.recommend.*} 能正确绑定到 {@link RecommendProperties}。
 */
class RecommendPropertiesTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Config.class)
            .withPropertyValues(
                    "search.recommend.max-limit=5",
                    "search.recommend.tau-days=10",
                    "search.recommend.collect-freq-multiplier=2.0");

    @Test
    void bindsConfiguredValues() {
        runner.run(context -> {
            RecommendProperties properties = context.getBean(RecommendProperties.class);
            assertEquals(5, properties.getMaxLimit());
            assertEquals(10.0, properties.getTauDays());
            assertEquals(2.0, properties.getCollectFreqMultiplier());
        });
    }

    @Test
    void keepsDefaultsForUnsetValues() {
        runner.run(context -> {
            RecommendProperties properties = context.getBean(RecommendProperties.class);
            assertEquals(1.0, properties.getRecentWeight());
            assertEquals(0.35, properties.getFreqWeight());
            assertEquals(50, properties.getKeepPerUser());
            assertEquals(90, properties.getRecentTtlDays());
            assertEquals(30, properties.getFreqTtlDays());
        });
    }

    @EnableConfigurationProperties(RecommendProperties.class)
    static class Config {
    }
}
