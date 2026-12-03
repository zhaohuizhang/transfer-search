package com.bank.transfersearch.kafka;

import com.bank.transfersearch.dto.ContactSyncEvent;
import com.bank.transfersearch.entity.ContactDocument;
import com.bank.transfersearch.search.ContactSearchRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ContactConsumerTest {

    @Mock
    private ContactSearchRepository searchRepository;

    @InjectMocks
    private ContactConsumer contactConsumer;

    private ContactDocument document;

    @BeforeEach
    void setUp() {
        document = new ContactDocument();
        document.setId(1001L);
        document.setUserId(1L);
        document.setContactName("张三");
        document.setContactPinyin("zhangsan");
        document.setContactInitial("zs");
    }

    @Test
    void upsertEvent_SavesDocument() {
        contactConsumer.handleEvent(ContactSyncEvent.upsert(document));

        verify(searchRepository).save(document);
        verify(searchRepository, never()).delete(any());
    }

    @Test
    void deleteEvent_DeletesDocument() {
        contactConsumer.handleEvent(ContactSyncEvent.delete(document));

        verify(searchRepository).delete(document);
        verify(searchRepository, never()).save(any());
    }

    @Test
    void legacyBareDocument_IsTreatedAsUpsert() {
        contactConsumer.handleEvent(document);

        verify(searchRepository).save(document);
    }

    @Test
    void elasticsearchFailure_IsRethrownForRetry() {
        doThrow(new RuntimeException("es down")).when(searchRepository).delete(document);

        assertThrows(RuntimeException.class,
                () -> contactConsumer.handleEvent(ContactSyncEvent.delete(document)));
    }

    @Test
    void malformedEvent_IsSkippedWithoutSideEffects() {
        contactConsumer.handleEvent(new ContactSyncEvent(null, null));

        verifyNoInteractions(searchRepository);
    }
}
