package com.bank.transfersearch.dto;

import lombok.Data;

/**
 * 转账成功事件，是推荐联系人的唯一行为信号来源。
 *
 * <p>当前由内部接口 {@code POST /contacts/transfer-event} 接收，
 * 后续可直接复用为 Kafka {@code transfer-success} 主题的消息体。</p>
 */
@Data
public class TransferEventDTO {

    private Long userId;
    private Long contactId;
}
