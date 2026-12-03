package com.bank.transfersearch.service.impl;

import com.bank.transfersearch.config.RecommendProperties;
import com.bank.transfersearch.dto.ContactDTO;
import com.bank.transfersearch.dto.RecommendResponseDTO;
import com.bank.transfersearch.dto.RecommendSource;
import com.bank.transfersearch.dto.SearchResponseDTO;
import com.bank.transfersearch.entity.Contact;
import com.bank.transfersearch.entity.ContactDocument;
import com.bank.transfersearch.exception.ContactNotFoundException;
import com.bank.transfersearch.exception.InvalidContactException;
import com.bank.transfersearch.kafka.ContactProducer;
import com.bank.transfersearch.mapper.ContactMapper;
import com.bank.transfersearch.repository.ContactRepository;
import com.bank.transfersearch.search.ContactSearchRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.ZSetOperations;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class ContactServiceImplTest {

    @Mock
    private ContactRepository contactRepository;

    @Mock
    private ContactSearchRepository contactSearchRepository;

    @Spy
    private ContactMapper contactMapper = new ContactMapper();

    @Mock
    private ContactProducer contactProducer;

    @Mock
    private StringRedisTemplate stringRedisTemplate;

    @Mock
    private ZSetOperations<String, String> zSetOperations;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @Spy
    private RecommendProperties recommendProperties = new RecommendProperties();

    @InjectMocks
    private ContactServiceImpl contactService;

    private static final long DAY_MILLIS = 86_400_000L;

    private ContactDTO sampleContactDTO;
    private Contact sampleContact;
    private ContactDocument sampleDocument;

    @BeforeEach
    void setUp() {
        sampleContactDTO = new ContactDTO();
        sampleContactDTO.setUserId(1L);
        sampleContactDTO.setContactName("Test User");
        sampleContactDTO.setContactPinyin("TestUser");
        sampleContactDTO.setContactInitial("T");
        sampleContactDTO.setBankName("Test Bank");
        sampleContactDTO.setAccountNo("123456789");
        sampleContactDTO.setPhone("13800000000");

        sampleContact = new Contact();
        sampleContact.setId(1001L);
        sampleContact.setUserId(1L);
        sampleContact.setContactName("Test User");
        sampleContact.setAccountNo("6222021001112222");

        sampleDocument = new ContactDocument();
        sampleDocument.setId(1001L);
        sampleDocument.setUserId(1L);
        sampleDocument.setContactName("Test User");
    }

    // ---------------------------------------------------------------- v1 behavior

    @Test
    void addContact_SuccessfullyAddsContact() {
        // Arrange
        when(contactRepository.save(any(Contact.class))).thenReturn(sampleContact);
        when(contactMapper.toDocument(any(Contact.class))).thenReturn(sampleDocument);
        when(contactMapper.toDTO(any(Contact.class))).thenReturn(sampleContactDTO);

        // Act
        ContactDTO result = contactService.addContact(sampleContactDTO);

        // Assert
        assertNotNull(result);
        assertEquals("Test User", result.getContactName());
        verify(contactRepository, times(1)).save(any(Contact.class));
        verify(contactProducer, times(1)).sendContactSyncEvent(any(ContactDocument.class));
    }

    @Test
    void searchContacts_ReturnsContactsSuccessfully() {
        // Arrange
        Long userId = 1L;
        String keyword = "Test";

        when(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations);
        when(zSetOperations.reverseRangeWithScores("recent:contact-ids:" + userId, 0L, 49L))
                .thenReturn(Collections.emptySet());

        SearchResponseDTO response = new SearchResponseDTO();
        response.setResults(Arrays.asList(sampleContactDTO));

        when(contactSearchRepository.searchContacts(eq(userId), eq(keyword), anySet())).thenReturn(response);

        // Act
        SearchResponseDTO result = contactService.searchContacts(userId, keyword);

        // Assert
        assertNotNull(result);
        assertEquals(1, result.getResults().size());
        assertEquals("Test User", result.getResults().get(0).getContactName());
        verify(contactSearchRepository, times(1)).searchContacts(eq(userId), eq(keyword), anySet());
    }

    @Test
    void suggestContacts_ReturnsSuggestionsSuccessfully() {
        Long userId = 1L;
        String prefix = "Te";
        List<String> expectedSuggestions = Arrays.asList("Test User");

        when(contactSearchRepository.suggestContacts(prefix)).thenReturn(expectedSuggestions);

        List<String> results = contactService.suggestContacts(userId, prefix);

        assertNotNull(results);
        assertEquals(1, results.size());
        assertEquals("Test User", results.get(0));
        verify(contactSearchRepository, times(1)).suggestContacts(prefix);
    }

    @Test
    void getRecentContacts_ReturnsContactIds() {
        // Arrange
        Long userId = 1L;
        long now = System.currentTimeMillis();
        ZSetOperations.TypedTuple<String> first = tuple("1001", now);
        ZSetOperations.TypedTuple<String> second = tuple("1002", now - 1000);
        when(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations);
        when(zSetOperations.reverseRangeWithScores("recent:contact-ids:" + userId, 0L, 49L))
                .thenReturn(new LinkedHashSet<>(Arrays.asList(first, second)));

        // Act
        Set<Long> result = contactService.getRecentContacts(userId);

        // Assert
        assertEquals(new HashSet<>(Arrays.asList(1001L, 1002L)), result);
    }

    @Test
    void getRecentContacts_DegradesToEmptyWhenRedisFails() {
        when(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations);
        when(zSetOperations.reverseRangeWithScores(anyString(), anyLong(), anyLong()))
                .thenThrow(new RuntimeException("redis down"));

        Set<Long> result = contactService.getRecentContacts(1L);

        assertNotNull(result);
        assertTrue(result.isEmpty());
    }

    @Test
    void addRecentContact_ResolvesNameThenRecordsTransfer() {
        // Arrange
        when(contactRepository.findFirstByUserIdAndContactName(1L, "Test User"))
                .thenReturn(Optional.of(sampleContact));
        when(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations);

        // Act
        contactService.addRecentContact(1L, "Test User");

        // Assert
        verify(zSetOperations, times(1)).add(eq("recent:contact-ids:1"), eq("1001"), anyDouble());
        verify(zSetOperations, times(1)).incrementScore("freq:contacts:1", "1001", 1.0);
    }

    @Test
    void addRecentContact_SkipsUnknownContact() {
        when(contactRepository.findFirstByUserIdAndContactName(1L, "Nobody"))
                .thenReturn(Optional.empty());

        contactService.addRecentContact(1L, "Nobody");

        verifyNoInteractions(stringRedisTemplate);
    }

    // ---------------------------------------------------------------- recommend

    @Test
    void recommendContacts_UsesBehaviorSignalsWhenEnoughData() {
        // Arrange
        long now = System.currentTimeMillis();
        Contact zhang = contact(1001L, "张三", "6222021001112222");
        Contact li = contact(1002L, "李四", "6212261001113333");
        ZSetOperations.TypedTuple<String> recentZhang = tuple("1001", now);
        ZSetOperations.TypedTuple<String> recentLi = tuple("1002", now - 10 * DAY_MILLIS);
        ZSetOperations.TypedTuple<String> freqZhang = tuple("1001", 5.0);

        when(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations);
        when(zSetOperations.reverseRangeWithScores("recent:contact-ids:1", 0L, 49L))
                .thenReturn(new LinkedHashSet<>(Arrays.asList(recentZhang, recentLi)));
        when(zSetOperations.reverseRangeWithScores("freq:contacts:1", 0L, 49L))
                .thenReturn(new LinkedHashSet<>(Collections.singletonList(freqZhang)));
        when(contactRepository.findAllById(any())).thenReturn(Arrays.asList(zhang, li));

        // Act
        RecommendResponseDTO response = contactService.recommendContacts(1L, 2, "transfer");

        // Assert
        assertEquals(RecommendSource.BEHAVIOR, response.getSource());
        assertEquals(2, response.getItems().size());
        // 最近转账 + 高频的张三排在更早的李四前面
        assertEquals(1001L, response.getItems().get(0).getId());
        assertEquals("张三", response.getItems().get(0).getContactName());
        assertEquals("最近转账", response.getItems().get(0).getRecommendReason());
        assertTrue(response.getItems().get(0).getScore() > response.getItems().get(1).getScore());
        // 卡号必须脱敏
        assertEquals("****2222", response.getItems().get(0).getMaskedAccountNo());
        assertNotEquals("6222021001112222", response.getItems().get(0).getMaskedAccountNo());
        assertNotNull(response.getItems().get(0).getLastTransferTime());
        assertNotNull(response.getTook());
        // 行为信号已满足条数，不应再查最近新增兜底
        verify(contactRepository, never()).findTop50ByUserIdOrderByCreateTimeDesc(anyLong());
    }

    @Test
    void recommendContacts_FallsBackToNewlyAddedContactsForNewUser() {
        // Arrange
        Contact zhang = contact(1001L, "张三", "6222021001112222");

        when(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations);
        when(zSetOperations.reverseRangeWithScores(anyString(), anyLong(), anyLong()))
                .thenReturn(Collections.emptySet());
        when(contactRepository.findTop50ByUserIdOrderByCreateTimeDesc(1L))
                .thenReturn(Collections.singletonList(zhang));

        // Act
        RecommendResponseDTO response = contactService.recommendContacts(1L, 8, "transfer");

        // Assert
        assertEquals(RecommendSource.FALLBACK, response.getSource());
        assertEquals(1, response.getItems().size());
        assertEquals("新添加", response.getItems().get(0).getRecommendReason());
        assertNull(response.getItems().get(0).getLastTransferTime());
        assertEquals("****2222", response.getItems().get(0).getMaskedAccountNo());
    }

    @Test
    void recommendContacts_MixesBehaviorWithFallback() {
        // Arrange
        long now = System.currentTimeMillis();
        Contact zhang = contact(1001L, "张三", "6222021001112222");
        Contact li = contact(1002L, "李四", "6212261001113333");
        ZSetOperations.TypedTuple<String> recentZhang = tuple("1001", now);

        when(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations);
        when(zSetOperations.reverseRangeWithScores("recent:contact-ids:1", 0L, 49L))
                .thenReturn(new LinkedHashSet<>(Collections.singletonList(recentZhang)));
        when(zSetOperations.reverseRangeWithScores("freq:contacts:1", 0L, 49L))
                .thenReturn(Collections.emptySet());
        when(contactRepository.findTop50ByUserIdOrderByCreateTimeDesc(1L))
                .thenReturn(Arrays.asList(li, zhang));

        // Act
        RecommendResponseDTO response = contactService.recommendContacts(1L, 2, "transfer");

        // Assert
        assertEquals(RecommendSource.MIXED, response.getSource());
        assertEquals(2, response.getItems().size());
        assertEquals(1001L, response.getItems().get(0).getId());
        assertEquals(1002L, response.getItems().get(1).getId());
        assertEquals("新添加", response.getItems().get(1).getRecommendReason());
    }

    @Test
    void recommendContacts_DegradesWhenRedisIsDown() {
        // Arrange
        Contact zhang = contact(1001L, "张三", "6222021001112222");
        when(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations);
        when(zSetOperations.reverseRangeWithScores(anyString(), anyLong(), anyLong()))
                .thenThrow(new RuntimeException("redis down"));
        when(contactRepository.findTop50ByUserIdOrderByCreateTimeDesc(1L))
                .thenReturn(Collections.singletonList(zhang));

        // Act
        RecommendResponseDTO response = contactService.recommendContacts(1L, 8, "transfer");

        // Assert
        assertEquals(RecommendSource.FALLBACK, response.getSource());
        assertEquals(1, response.getItems().size());
    }

    @Test
    void recommendContacts_DropsAndCleansStaleIds() {
        // Arrange: Redis 保留了一个已被删除的联系人 id
        long now = System.currentTimeMillis();
        ZSetOperations.TypedTuple<String> stale = tuple("999", now);
        when(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations);
        when(zSetOperations.reverseRangeWithScores("recent:contact-ids:1", 0L, 49L))
                .thenReturn(new LinkedHashSet<>(Collections.singletonList(stale)));
        when(zSetOperations.reverseRangeWithScores("freq:contacts:1", 0L, 49L))
                .thenReturn(Collections.emptySet());
        when(contactRepository.findAllById(any())).thenReturn(Collections.emptyList());

        // Act：limit=1，行为信号"足够"，不会触发兜底
        RecommendResponseDTO response = contactService.recommendContacts(1L, 1, "transfer");

        // Assert
        assertEquals(RecommendSource.EMPTY, response.getSource());
        assertTrue(response.getItems().isEmpty());
        verify(zSetOperations).remove(eq("recent:contact-ids:1"), eq("999"));
        verify(zSetOperations).remove(eq("freq:contacts:1"), eq("999"));
    }

    @Test
    void recommendContacts_ClampsLimitToMaxLimit() {
        // Arrange
        List<Contact> contacts = new ArrayList<>();
        for (long i = 0; i < 25; i++) {
            contacts.add(contact(2000L + i, "C" + i, "622202100000" + i));
        }
        when(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations);
        when(zSetOperations.reverseRangeWithScores(anyString(), anyLong(), anyLong()))
                .thenReturn(Collections.emptySet());
        when(contactRepository.findTop50ByUserIdOrderByCreateTimeDesc(1L)).thenReturn(contacts);

        // Act
        RecommendResponseDTO response = contactService.recommendContacts(1L, 100, "transfer");

        // Assert
        assertEquals(recommendProperties.getMaxLimit(), response.getItems().size());
    }

    @Test
    void recommendContacts_ReturnsEmptyForUserWithoutContacts() {
        when(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations);
        when(zSetOperations.reverseRangeWithScores(anyString(), anyLong(), anyLong()))
                .thenReturn(Collections.emptySet());
        when(contactRepository.findTop50ByUserIdOrderByCreateTimeDesc(1L))
                .thenReturn(Collections.emptyList());

        RecommendResponseDTO response = contactService.recommendContacts(1L, 8, "transfer");

        assertEquals(RecommendSource.EMPTY, response.getSource());
        assertTrue(response.getItems().isEmpty());
    }

    @Test
    void recordTransfer_WritesRecentAndFrequencyKeys() {
        when(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations);

        contactService.recordTransfer(1L, 1001L);

        verify(zSetOperations).add(eq("recent:contact-ids:1"), eq("1001"), anyDouble());
        verify(zSetOperations).incrementScore("freq:contacts:1", "1001", 1.0);
        // 两个 key 都要裁剪并设置 TTL
        verify(zSetOperations, times(2)).removeRange(anyString(), anyLong(), anyLong());
        verify(stringRedisTemplate, times(2)).expire(anyString(), any(Duration.class));
    }

    @Test
    void recordTransfer_IgnoresNullArguments() {
        contactService.recordTransfer(1L, null);

        verifyNoInteractions(stringRedisTemplate);
    }

    // ---------------------------------------------------------------- update / delete

    @Test
    void updateContact_UpdatesFieldsAndRecomputesPinyin() {
        Contact existing = contact(1001L, "张三", "6222021001112222");
        existing.setContactPinyin("zhangsan");
        existing.setContactInitial("zs");
        LocalDateTime created = LocalDateTime.of(2026, 11, 20, 10, 0);
        existing.setCreateTime(created);

        ContactDTO request = new ContactDTO();
        request.setUserId(1L);
        request.setContactName("李四");
        request.setBankName("工商银行");
        request.setAccountNo("6222021001113333");
        request.setPhone("13900000000");

        when(contactRepository.findById(1001L)).thenReturn(Optional.of(existing));
        when(contactRepository.save(any(Contact.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ContactDTO result = contactService.updateContact(1001L, request);

        assertEquals("李四", result.getContactName());
        assertEquals("lisi", result.getContactPinyin());
        assertEquals("ls", result.getContactInitial());
        assertEquals("工商银行", result.getBankName());
        assertEquals("6222021001113333", result.getAccountNo());
        assertEquals(created, result.getCreateTime());

        ArgumentCaptor<ContactDocument> captor = ArgumentCaptor.forClass(ContactDocument.class);
        verify(contactProducer).sendContactSyncEvent(captor.capture());
        assertEquals("lisi", captor.getValue().getContactPinyin());
        assertEquals("ls", captor.getValue().getContactInitial());
    }

    @Test
    void updateContact_ThrowsNotFoundWhenIdMissing() {
        when(contactRepository.findById(1001L)).thenReturn(Optional.empty());

        ContactDTO request = new ContactDTO();
        request.setUserId(1L);
        request.setContactName("李四");

        assertThrows(ContactNotFoundException.class, () -> contactService.updateContact(1001L, request));
        verify(contactRepository, never()).save(any(Contact.class));
        verifyNoInteractions(contactProducer);
    }

    @Test
    void updateContact_RejectsCrossUserWithoutModifyingData() {
        Contact existing = contact(1001L, "张三", "6222021001112222");
        existing.setUserId(2L);
        when(contactRepository.findById(1001L)).thenReturn(Optional.of(existing));

        ContactDTO request = new ContactDTO();
        request.setUserId(1L);
        request.setContactName("李四");

        assertThrows(ContactNotFoundException.class, () -> contactService.updateContact(1001L, request));
        assertEquals("张三", existing.getContactName());
        verify(contactRepository, never()).save(any(Contact.class));
        verifyNoInteractions(contactProducer);
    }

    @Test
    void updateContact_RejectsBodyIdMismatch() {
        ContactDTO request = new ContactDTO();
        request.setId(9999L);
        request.setUserId(1L);
        request.setContactName("李四");

        assertThrows(InvalidContactException.class, () -> contactService.updateContact(1001L, request));
        verifyNoInteractions(contactRepository, contactProducer);
    }

    @Test
    void deleteContact_DeletesRowPublishesDeleteAndClearsRedis() {
        Contact existing = contact(1001L, "张三", "6222021001112222");
        when(contactRepository.findById(1001L)).thenReturn(Optional.of(existing));
        when(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations);
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);

        contactService.deleteContact(1001L, 1L);

        verify(contactRepository).delete(existing);

        ArgumentCaptor<ContactDocument> captor = ArgumentCaptor.forClass(ContactDocument.class);
        verify(contactProducer).sendDeleteEvent(captor.capture());
        assertEquals(1001L, captor.getValue().getId());
        assertEquals(1L, captor.getValue().getUserId());

        verify(zSetOperations).remove(eq("recent:contact-ids:1"), eq("1001"));
        verify(zSetOperations).remove(eq("freq:contacts:1"), eq("1001"));
        verify(valueOperations).setIfAbsent(eq("deleted:contact:1:1001"), eq("1"), eq(Duration.ofHours(24)));
    }

    @Test
    void deleteContact_IsIdempotentWhenMarkerPresent() {
        when(contactRepository.findById(1001L)).thenReturn(Optional.empty());
        when(stringRedisTemplate.hasKey("deleted:contact:1:1001")).thenReturn(true);

        assertDoesNotThrow(() -> contactService.deleteContact(1001L, 1L));

        verify(contactRepository, never()).delete(any(Contact.class));
        verifyNoInteractions(contactProducer);
        verify(stringRedisTemplate, never()).opsForZSet();
    }

    @Test
    void deleteContact_ThrowsNotFoundWhenNeverExisted() {
        when(contactRepository.findById(1001L)).thenReturn(Optional.empty());
        when(stringRedisTemplate.hasKey("deleted:contact:1:1001")).thenReturn(false);

        assertThrows(ContactNotFoundException.class, () -> contactService.deleteContact(1001L, 1L));
        verify(contactRepository, never()).delete(any(Contact.class));
        verifyNoInteractions(contactProducer);
    }

    // ---------------------------------------------------------------- helpers

    private ZSetOperations.TypedTuple<String> tuple(String value, double score) {
        @SuppressWarnings("unchecked")
        ZSetOperations.TypedTuple<String> tuple = mock(ZSetOperations.TypedTuple.class);
        lenient().when(tuple.getValue()).thenReturn(value);
        lenient().when(tuple.getScore()).thenReturn(score);
        return tuple;
    }

    private Contact contact(Long id, String name, String accountNo) {
        Contact contact = new Contact();
        contact.setId(id);
        contact.setUserId(1L);
        contact.setContactName(name);
        contact.setContactPinyin("pinyin" + id);
        contact.setContactInitial("P" + id);
        contact.setBankName("招商银行");
        contact.setAccountNo(accountNo);
        contact.setPhone("13800000000");
        contact.setCreateTime(LocalDateTime.now());
        return contact;
    }
}
