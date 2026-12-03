package com.bank.transfersearch.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 首屏推荐联系人的单项结果。
 *
 * <p>与搜索结果不同，它不包含高亮信息，但必须携带推荐理由、
 * 最近一次转账时间以及<strong>脱敏后的</strong>卡号。</p>
 */
@Data
public class RecommendContactDTO {

    private Long id;
    private Long userId;
    private String contactName;
    private String contactPinyin;
    private String contactInitial;
    private String bankName;
    /** 掩码卡号，如 {@code ****2222}；不会返回完整卡号。 */
    private String maskedAccountNo;
    private String phone;
    private LocalDateTime createTime;

    /** 最近一次转账时间；来自 MySQL 兜底时为 null。 */
    private LocalDateTime lastTransferTime;
    /** 推荐理由，可直接用于 UI 标签。 */
    private String recommendReason;
    private Double score;
}
