package com.bank.transfersearch.dto;

/**
 * 推荐结果的数据来源，用于埋点与降级观测。
 */
public enum RecommendSource {

    /** 全部来自 Redis 行为信号（最近转账 / 转账频次）。 */
    BEHAVIOR,

    /** 行为信号不足，部分由 MySQL 最近新增联系人补齐。 */
    MIXED,

    /** 无行为信号（新用户）或 Redis 不可用，全部由 MySQL 兜底。 */
    FALLBACK,

    /** 该用户没有任何联系人。 */
    EMPTY
}
