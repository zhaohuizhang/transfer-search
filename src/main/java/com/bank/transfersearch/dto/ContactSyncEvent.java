package com.bank.transfersearch.dto;

import com.bank.transfersearch.entity.ContactDocument;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * contact-sync 主题的消息体。
 *
 * <p>兼容期约定：消费端仍需接受不带 {@code type} 的旧格式（裸 {@link ContactDocument}），
 * 并按 {@link EventType#UPSERT} 处理，避免滚动发布期间丢消息。</p>
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ContactSyncEvent {

    private EventType type;

    private ContactDocument payload;

    public enum EventType {
        UPSERT,
        DELETE
    }

    public static ContactSyncEvent upsert(ContactDocument payload) {
        return new ContactSyncEvent(EventType.UPSERT, payload);
    }

    public static ContactSyncEvent delete(ContactDocument payload) {
        return new ContactSyncEvent(EventType.DELETE, payload);
    }
}
