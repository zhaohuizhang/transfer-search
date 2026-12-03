package com.bank.transfersearch.util;

import java.util.Locale;

/**
 * 首屏推荐联系人的纯函数打分器。
 *
 * <pre>
 * score = w_recent * exp(-Δdays / τ) + w_freq * log(1 + cnt30d)
 * </pre>
 *
 * <p>使用指数衰减而非线性衰减：一周前的转账应明显高于三个月前的转账；
 * 频次取 log 是为了避免"给房东转过 50 次"压掉所有家人。</p>
 */
public final class RecommendScorer {

    public static final String REASON_RECENT = "最近转账";
    public static final String REASON_KNOWN = "常联系人";
    public static final String REASON_NEW = "新添加";

    private static final long DAY_MILLIS = 86_400_000L;
    private static final double DEFAULT_TAU_DAYS = 7.0;

    private RecommendScorer() {
    }

    /**
     * 计算推荐分数；没有任何行为信号时返回 0。
     *
     * @param lastTransferAt 最后一次转账时间戳（毫秒），可为 null
     * @param freq30d        近 30 天转账次数
     */
    public static double score(Long lastTransferAt, double freq30d, long nowMillis,
                               double recentWeight, double freqWeight, double tauDays) {
        double recentPart = 0.0;
        if (lastTransferAt != null && lastTransferAt > 0) {
            double days = Math.max(0.0, (nowMillis - lastTransferAt) / (double) DAY_MILLIS);
            double tau = tauDays > 0 ? tauDays : DEFAULT_TAU_DAYS;
            recentPart = recentWeight * Math.exp(-days / tau);
        }
        double freqPart = freqWeight * Math.log1p(Math.max(0.0, freq30d));
        return recentPart + freqPart;
    }

    /** 生成前端可直接展示的推荐理由。 */
    public static String reason(Long lastTransferAt, double freq30d, long nowMillis) {
        if (lastTransferAt != null && lastTransferAt > 0) {
            long days = Math.max(0L, nowMillis - lastTransferAt) / DAY_MILLIS;
            if (days <= 3) {
                return REASON_RECENT;
            }
        }
        if (freq30d >= 3) {
            return String.format(Locale.ROOT, "近30天转账%d次", Math.round(freq30d));
        }
        if (lastTransferAt != null && lastTransferAt > 0) {
            return REASON_KNOWN;
        }
        return REASON_NEW;
    }
}
