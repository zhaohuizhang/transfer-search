package com.bank.transfersearch.kafka;

import com.bank.transfersearch.dto.ContactSyncEvent;
import com.bank.transfersearch.entity.ContactDocument;
import com.bank.transfersearch.search.ContactSearchRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ContactConsumer {

    private final ContactSearchRepository searchRepository;

    /**
     * 显式接收 ConsumerRecord 再取 value，避免 Object 参数被容器当作 ConsumerRecord 传入。
     * 兼容期：新消息反序列化为 {@link ContactSyncEvent}；旧消息（裸 {@link ContactDocument}，无 type）按 UPSERT 处理。
     */
    @KafkaListener(topics = "contact-sync", groupId = "transfer-search-group")
    public void consumeContactSyncEvent(ConsumerRecord<String, Object> record) {
        handleEvent(record.value());
    }

    /** 事件分发入口（包内可见，便于单测直接驱动）。 */
    void handleEvent(Object event) {
        if (event instanceof ContactSyncEvent syncEvent) {
            dispatch(syncEvent);
            return;
        }
        if (event instanceof ContactDocument document) {
            log.warn("Legacy contact sync message without event type, treat as UPSERT: contact {}",
                    document.getId());
            saveDocument(document);
            return;
        }
        // 不可重试的毒消息：记清楚后跳过，避免阻塞分区。
        log.error("Unsupported contact sync payload type: {}",
                event == null ? "null" : event.getClass().getName());
    }

    private void dispatch(ContactSyncEvent event) {
        if (event.getType() == null || event.getPayload() == null) {
            log.error("Malformed contact sync event: type={}, payload={}", event.getType(), event.getPayload());
            return;
        }
        switch (event.getType()) {
            case UPSERT -> saveDocument(event.getPayload());
            case DELETE -> deleteDocument(event.getPayload());
        }
    }

    private void saveDocument(ContactDocument document) {
        try {
            searchRepository.save(document);
            log.info("Successfully synced contact {} of user {} to Elasticsearch",
                    document.getId(), document.getUserId());
        } catch (RuntimeException e) {
            // 可重试：抛出后交给 Kafka 容器重试，不能再静默吞掉。
            log.error("Failed to sync contact {} of user {} to Elasticsearch",
                    document.getId(), document.getUserId(), e);
            throw e;
        }
    }

    private void deleteDocument(ContactDocument document) {
        try {
            // 必须按实体删除，@Routing("userId") 才会生效；按 id 删除会因缺少 routing 而漏删。
            searchRepository.delete(document);
            log.info("Successfully deleted contact {} of user {} from Elasticsearch",
                    document.getId(), document.getUserId());
        } catch (RuntimeException e) {
            log.error("Failed to delete contact {} of user {} from Elasticsearch",
                    document.getId(), document.getUserId(), e);
            throw e;
        }
    }
}
