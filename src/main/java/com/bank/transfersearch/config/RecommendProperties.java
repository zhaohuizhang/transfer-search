package com.bank.transfersearch.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 首屏推荐联系人（{@code GET /contacts/recommend}）的可调参数。
 *
 * <p>所有参数均可在 {@code application.yml} 的 {@code search.recommend.*} 下覆盖，
 * 便于灰度与后续 A/B 调优。</p>
 */
@Data
@Component
@ConfigurationProperties(prefix = "search.recommend")
public class RecommendProperties {

    /** 最近一次转账的时间衰减权重。 */
    private double recentWeight = 1.0;

    /** 近 30 天转账频次权重（对频次取 log 后再乘）。 */
    private double freqWeight = 0.35;

    /** 时间衰减常数（天）：7 天衰减到约 0.37。 */
    private double tauDays = 7.0;

    /** 单次请求允许返回的最大条数。 */
    private int maxLimit = 20;

    /** 每个用户在 Redis 中保留的行为记录条数。 */
    private int keepPerUser = 50;

    /** recent key 的 TTL（天）。 */
    private int recentTtlDays = 90;

    /** freq key 的 TTL（天）。 */
    private int freqTtlDays = 30;

    /** collect（收款）场景下频次权重的放大倍数。 */
    private double collectFreqMultiplier = 1.5;
}
