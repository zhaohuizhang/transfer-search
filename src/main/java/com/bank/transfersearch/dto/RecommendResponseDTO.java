package com.bank.transfersearch.dto;

import lombok.Data;

import java.util.List;

/**
 * 首屏推荐联系人响应。与 {@link SearchResponseDTO} 刻意分离：
 * 推荐接口不返回调试用的 DSL，但必须返回 {@code source} 以支撑降级观测。
 */
@Data
public class RecommendResponseDTO {

    private List<RecommendContactDTO> items;
    private RecommendSource source;
    private Long took;
}
