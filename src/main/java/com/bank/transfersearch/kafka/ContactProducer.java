package com.bank.transfersearch.kafka;

import com.bank.transfersearch.dto.ContactSyncEvent;
import com.bank.transfersearch.entity.ContactDocument;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ContactProducer {

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private static final String TOPIC = "contact-sync";

    /** 新增/更新：保持原方法签名，内部升级为 UPSERT 事件。 */
    public void sendContactSyncEvent(ContactDocument document) {
        send(ContactSyncEvent.upsert(document));
    }

    /** 删除：payload 只需 id + userId，key 仍为 userId 以保证同一用户的消息顺序。 */
    public void sendDeleteEvent(ContactDocument document) {
        send(ContactSyncEvent.delete(document));
    }

    private void send(ContactSyncEvent event) {
        ContactDocument document = event.getPayload();
        String key = String.valueOf(document.getUserId());
        log.info("Sending {} contact sync event for user: {}, contact: {}",
                event.getType(), document.getUserId(), document.getContactName());
        kafkaTemplate.send(TOPIC, key, event)
                .whenComplete((result, error) -> {
                    if (error != null) {
                        log.error("Failed to publish {} contact sync event for contact {} of user {}",
                                event.getType(), document.getId(), document.getUserId(), error);
                    }
                });
    }
}
