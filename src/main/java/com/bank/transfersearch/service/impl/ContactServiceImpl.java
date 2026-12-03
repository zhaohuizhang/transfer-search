package com.bank.transfersearch.service.impl;

import com.bank.transfersearch.config.RecommendProperties;
import com.bank.transfersearch.dto.ContactDTO;
import com.bank.transfersearch.dto.RecommendContactDTO;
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
import com.bank.transfersearch.service.ContactService;
import com.bank.transfersearch.util.PinyinUtil;
import com.bank.transfersearch.util.RecommendScorer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class ContactServiceImpl implements ContactService {

    /**
     * 最近联系人 ZSet：member = contactId，score = 最后一次转账时间戳（毫秒）。
     * 注意：v1 版本该 key 存的是联系人姓名（{@code recent:contacts:{userId}}），
     * 无法处理重名且无法回填详情，已废弃并改用本 key。
     */
    private static final String RECENT_CONTACTS_KEY_PREFIX = "recent:contact-ids:";

    /** 近 30 天转账频次 ZSet：member = contactId，score = 次数。 */
    private static final String FREQ_CONTACTS_KEY_PREFIX = "freq:contacts:";

    /**
     * 删除幂等标记：DELETE 成功后写入，重复删除据此返回 204 而不是 404。
     * 这是幂等记录，不是软删除/审计数据。
     */
    private static final String DELETED_CONTACT_KEY_PREFIX = "deleted:contact:";

    private static final int DEFAULT_RECOMMEND_LIMIT = 8;

    private static final long DEFAULT_DELETE_IDEMPOTENCY_HOURS = 24;

    /** 同一记录删除成功后，重复删除的幂等窗口。 */
    @Value("${search.contact.delete-idempotency-hours:24}")
    private long deleteIdempotencyHours = DEFAULT_DELETE_IDEMPOTENCY_HOURS;

    private final ContactRepository contactRepository;
    private final ContactSearchRepository contactSearchRepository;
    private final ContactMapper contactMapper;
    private final ContactProducer contactProducer;
    private final StringRedisTemplate stringRedisTemplate;
    private final RecommendProperties recommendProperties;

    @Override
    @Transactional
    public ContactDTO addContact(ContactDTO contactDTO) {
        if (contactDTO == null) {
            throw new InvalidContactException("request body is required");
        }
        if (contactDTO.getUserId() == null) {
            throw new InvalidContactException("userId is required");
        }
        validateContactFields(contactDTO);

        log.info("Adding new contact for user: {}", contactDTO.getUserId());

        // Ensure ID and create time are generated
        if (contactDTO.getId() == null) {
            contactDTO.setId(System.currentTimeMillis()); // Custom ID generation (can use snowflake in prod)
        }
        contactDTO.setCreateTime(LocalDateTime.now());

        Contact contact = new Contact();
        contact.setId(contactDTO.getId());
        contact.setUserId(contactDTO.getUserId());
        contact.setContactName(contactDTO.getContactName());

        String pinyin = contactDTO.getContactPinyin();
        if (pinyin == null || pinyin.trim().isEmpty()) {
            pinyin = PinyinUtil.getPinyin(contactDTO.getContactName());
        }
        contact.setContactPinyin(pinyin);

        String initial = contactDTO.getContactInitial();
        if (initial == null || initial.trim().isEmpty()) {
            initial = PinyinUtil.getInitial(contactDTO.getContactName());
        }
        contact.setContactInitial(initial);
        contact.setBankName(contactDTO.getBankName());
        contact.setAccountNo(contactDTO.getAccountNo());
        contact.setPhone(contactDTO.getPhone());
        contact.setCreateTime(contactDTO.getCreateTime());

        // 1. Save to MySQL
        Contact savedContact = contactRepository.save(contact);

        // 2. Prepare ES Document
        ContactDocument document = contactMapper.toDocument(savedContact);

        // 3. Send event to Kafka for ES sync
        contactProducer.sendContactSyncEvent(document);

        return contactMapper.toDTO(savedContact);
    }

    /**
     * 全量更新。id / userId / createTime 不可变；姓名变更时无条件重算拼音与首字母。
     * 记录不存在或不属于该 userId 时统一抛 404，避免跨租户探测。
     */
    @Override
    @Transactional
    public ContactDTO updateContact(Long id, ContactDTO contactDTO) {
        if (id == null) {
            throw new InvalidContactException("contact id is required");
        }
        if (contactDTO == null) {
            throw new InvalidContactException("request body is required");
        }
        if (contactDTO.getUserId() == null) {
            throw new InvalidContactException("userId is required");
        }
        if (contactDTO.getId() != null && !contactDTO.getId().equals(id)) {
            throw new InvalidContactException("id in body does not match path id");
        }
        validateContactFields(contactDTO);

        Contact contact = contactRepository.findById(id)
                .orElseThrow(() -> new ContactNotFoundException(id));
        if (!Objects.equals(contact.getUserId(), contactDTO.getUserId())) {
            log.warn("Reject cross-user update: contact {} belongs to user {}, request user {}",
                    id, contact.getUserId(), contactDTO.getUserId());
            throw new ContactNotFoundException(id);
        }

        contact.setContactName(contactDTO.getContactName());
        contact.setBankName(contactDTO.getBankName());
        contact.setAccountNo(contactDTO.getAccountNo());
        contact.setPhone(contactDTO.getPhone());
        contact.setContactPinyin(PinyinUtil.getPinyin(contactDTO.getContactName()));
        contact.setContactInitial(PinyinUtil.getInitial(contactDTO.getContactName()));

        Contact savedContact = contactRepository.save(contact);
        contactProducer.sendContactSyncEvent(contactMapper.toDocument(savedContact));
        log.info("Updated contact {} for user {}", id, contact.getUserId());
        return contactMapper.toDTO(savedContact);
    }

    /**
     * 删除联系人：MySQL 硬删除 → 发 DELETE 事件 → 清理 Redis 行为信号 → 写幂等标记。
     * 重复删除命中标记时按成功处理（204），从未存在的 id 抛 404。
     */
    @Override
    @Transactional
    public void deleteContact(Long id, Long userId) {
        if (id == null) {
            throw new InvalidContactException("contact id is required");
        }
        if (userId == null) {
            throw new InvalidContactException("userId is required");
        }

        Optional<Contact> existing = contactRepository.findById(id);
        if (existing.isEmpty()) {
            if (isDeletedMarkerPresent(userId, id)) {
                log.info("Contact {} of user {} already deleted, ignore repeated delete", id, userId);
                return;
            }
            throw new ContactNotFoundException(id);
        }

        Contact contact = existing.get();
        if (!Objects.equals(contact.getUserId(), userId)) {
            log.warn("Reject cross-user delete: contact {} belongs to user {}, request user {}",
                    id, contact.getUserId(), userId);
            throw new ContactNotFoundException(id);
        }

        contactRepository.delete(contact);
        contactProducer.sendDeleteEvent(contactMapper.toDocument(contact));
        forgetContact(userId, id);
        markDeleted(userId, id);
        log.info("Deleted contact {} for user {}", id, userId);
    }

    /** 写时清理：把联系人从推荐行为信号中移除，Redis 故障不影响主流程。 */
    @Override
    public void forgetContact(Long userId, Long contactId) {
        if (userId == null || contactId == null) {
            return;
        }
        try {
            String member = String.valueOf(contactId);
            ZSetOperations<String, String> zSet = stringRedisTemplate.opsForZSet();
            zSet.remove(recentKey(userId), member);
            zSet.remove(freqKey(userId), member);
        } catch (RuntimeException e) {
            log.warn("Failed to forget contact {} for user {}: {}", contactId, userId, e.getMessage());
        }
    }

    @Override
    public SearchResponseDTO searchContacts(Long userId, String keyword) {
        log.info("Searching contacts for user: {} with keyword: {}", userId, keyword);

        // Retrieve recent contact ids to boost their score
        Set<Long> recentContactIds = getRecentContacts(userId);

        // Search in Elasticsearch
        return contactSearchRepository.searchContacts(userId, keyword, recentContactIds);
    }

    @Override
    public List<String> analyze(String text, String analyzer) {
        return contactSearchRepository.analyze(text, analyzer);
    }

    @Override
    public List<String> suggestContacts(Long userId, String prefix) {
        log.info("Suggesting contacts for user: {} with prefix: {}", userId, prefix);
        return contactSearchRepository.suggestContacts(prefix);
    }

    /**
     * 首屏推荐联系人。
     *
     * <p>三段式降级：Redis 行为信号 → 不足部分用 MySQL 最近新增补齐 →
     * 仍为空则完全由 MySQL 兜底。Redis 不可用时静默降级，接口绝不返回 500。</p>
     */
    @Override
    public RecommendResponseDTO recommendContacts(Long userId, int limit, String scene) {
        long startNanos = System.nanoTime();
        int safeLimit = limit <= 0
                ? Math.min(DEFAULT_RECOMMEND_LIMIT, recommendProperties.getMaxLimit())
                : Math.min(limit, recommendProperties.getMaxLimit());
        safeLimit = Math.max(1, safeLimit);
        long now = System.currentTimeMillis();

        Map<Long, Long> recentLastTransfer = safeReadRecentLastTransfer(userId);
        Map<Long, Double> freq30d = safeReadFreq(userId);

        double freqWeight = recommendProperties.getFreqWeight();
        if ("collect".equals(normalizeScene(scene))) {
            freqWeight *= recommendProperties.getCollectFreqMultiplier();
        }

        List<Long> behaviorOrder = rankBehavior(recentLastTransfer, freq30d, now, freqWeight);

        Map<Long, Contact> contactById = new HashMap<>();
        List<Contact> fallbackOrdered = Collections.emptyList();
        if (behaviorOrder.size() < safeLimit) {
            fallbackOrdered = contactRepository.findTop50ByUserIdOrderByCreateTimeDesc(userId);
            fallbackOrdered.forEach(contact -> contactById.putIfAbsent(contact.getId(), contact));
        }

        List<Long> behaviorIds = behaviorOrder.subList(0, Math.min(behaviorOrder.size(), safeLimit));
        List<Long> missingIds = behaviorIds.stream()
                .filter(id -> !contactById.containsKey(id))
                .toList();
        if (!missingIds.isEmpty()) {
            contactRepository.findAllById(missingIds)
                    .forEach(contact -> contactById.put(contact.getId(), contact));
        }

        List<RecommendContactDTO> items = new ArrayList<>(safeLimit);
        List<Long> staleIds = new ArrayList<>();
        int fromBehavior = 0;
        for (Long id : behaviorIds) {
            Contact contact = contactById.get(id);
            if (contact == null) {
                staleIds.add(id);
                continue;
            }
            items.add(contactMapper.toRecommendDTO(
                    contact,
                    RecommendScorer.reason(recentLastTransfer.get(id), freq30d.getOrDefault(id, 0.0), now),
                    RecommendScorer.score(recentLastTransfer.get(id), freq30d.getOrDefault(id, 0.0), now,
                            recommendProperties.getRecentWeight(), freqWeight, recommendProperties.getTauDays()),
                    toLocalDateTime(recentLastTransfer.get(id))));
            fromBehavior++;
        }

        int fromFallback = 0;
        if (items.size() < safeLimit) {
            Set<Long> usedIds = new LinkedHashSet<>();
            for (RecommendContactDTO item : items) {
                usedIds.add(item.getId());
            }
            for (Contact contact : fallbackOrdered) {
                if (items.size() >= safeLimit) {
                    break;
                }
                if (!usedIds.add(contact.getId())) {
                    continue;
                }
                items.add(contactMapper.toRecommendDTO(contact, RecommendScorer.REASON_NEW, 0.0, null));
                fromFallback++;
            }
        }

        if (!staleIds.isEmpty()) {
            removeStaleBehavior(userId, staleIds);
        }

        RecommendResponseDTO response = new RecommendResponseDTO();
        response.setItems(items);
        response.setSource(resolveSource(items.size(), fromBehavior, fromFallback));
        response.setTook(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos));

        log.info("Recommended {} contacts for user {} (source={}, behavior={}, fallback={}, stale={}, took={}ms)",
                items.size(), userId, response.getSource(), fromBehavior, fromFallback, staleIds.size(),
                response.getTook());
        return response;
    }

    @Override
    public void recordTransfer(Long userId, Long contactId) {
        if (userId == null || contactId == null) {
            log.warn("Ignore transfer event with null userId or contactId");
            return;
        }
        long now = System.currentTimeMillis();
        String member = String.valueOf(contactId);

        String recentKey = recentKey(userId);
        ZSetOperations<String, String> zSet = stringRedisTemplate.opsForZSet();
        zSet.add(recentKey, member, now);
        trimAndExpire(recentKey, recommendProperties.getRecentTtlDays());

        String freqKey = freqKey(userId);
        zSet.incrementScore(freqKey, member, 1.0);
        trimAndExpire(freqKey, recommendProperties.getFreqTtlDays());

        log.info("Recorded transfer of user {} to contact {}", userId, contactId);
    }

    @Override
    public Set<Long> getRecentContacts(Long userId) {
        return safeReadRecentLastTransfer(userId).keySet();
    }

    @Override
    public void addRecentContact(Long userId, String contactName) {
        if (userId == null || contactName == null || contactName.isBlank()) {
            log.warn("Ignore recent contact request with null/blank arguments");
            return;
        }
        // 兼容 v1 手工接口：先按姓名解析出 contactId，再走统一的转账记录逻辑。
        contactRepository.findFirstByUserIdAndContactName(userId, contactName)
                .ifPresentOrElse(
                        contact -> recordTransfer(userId, contact.getId()),
                        () -> log.warn("Contact [{}] not found for user {}, skip recording", contactName, userId));
    }

    private List<Long> rankBehavior(Map<Long, Long> recentLastTransfer, Map<Long, Double> freq30d,
                                    long now, double freqWeight) {
        Set<Long> candidateIds = new LinkedHashSet<>();
        candidateIds.addAll(recentLastTransfer.keySet());
        candidateIds.addAll(freq30d.keySet());

        Comparator<Long> byScoreDesc = Comparator.comparingDouble((Long id) -> RecommendScorer.score(
                recentLastTransfer.get(id), freq30d.getOrDefault(id, 0.0), now,
                recommendProperties.getRecentWeight(), freqWeight, recommendProperties.getTauDays())).reversed();

        return candidateIds.stream()
                .sorted(byScoreDesc.thenComparingLong(id -> id))
                .toList();
    }

    private RecommendSource resolveSource(int itemCount, int fromBehavior, int fromFallback) {
        if (itemCount == 0) {
            return RecommendSource.EMPTY;
        }
        if (fromBehavior == 0) {
            return RecommendSource.FALLBACK;
        }
        return fromFallback > 0 ? RecommendSource.MIXED : RecommendSource.BEHAVIOR;
    }

    private Map<Long, Long> safeReadRecentLastTransfer(Long userId) {
        try {
            return readRecentLastTransfer(userId);
        } catch (RuntimeException e) {
            log.warn("Failed to read recent contacts from Redis for user {}, degrade to MySQL", userId, e);
            return Collections.emptyMap();
        }
    }

    private Map<Long, Double> safeReadFreq(Long userId) {
        try {
            return readFreq(userId);
        } catch (RuntimeException e) {
            log.warn("Failed to read contact frequency from Redis for user {}, degrade to MySQL", userId, e);
            return Collections.emptyMap();
        }
    }

    private Map<Long, Long> readRecentLastTransfer(Long userId) {
        Set<ZSetOperations.TypedTuple<String>> tuples = stringRedisTemplate.opsForZSet()
                .reverseRangeWithScores(recentKey(userId), 0, recommendProperties.getKeepPerUser() - 1L);
        Map<Long, Long> result = new LinkedHashMap<>();
        if (tuples == null) {
            return result;
        }
        for (ZSetOperations.TypedTuple<String> tuple : tuples) {
            Long contactId = parseContactId(tuple.getValue());
            if (contactId != null && tuple.getScore() != null) {
                result.put(contactId, tuple.getScore().longValue());
            }
        }
        return result;
    }

    private Map<Long, Double> readFreq(Long userId) {
        Set<ZSetOperations.TypedTuple<String>> tuples = stringRedisTemplate.opsForZSet()
                .reverseRangeWithScores(freqKey(userId), 0, recommendProperties.getKeepPerUser() - 1L);
        Map<Long, Double> result = new LinkedHashMap<>();
        if (tuples == null) {
            return result;
        }
        for (ZSetOperations.TypedTuple<String> tuple : tuples) {
            Long contactId = parseContactId(tuple.getValue());
            if (contactId != null && tuple.getScore() != null) {
                result.put(contactId, tuple.getScore());
            }
        }
        return result;
    }

    private Long parseContactId(String value) {
        if (value == null) {
            return null;
        }
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException e) {
            log.warn("Ignore non-numeric recent contact member: {}", value);
            return null;
        }
    }

    private void removeStaleBehavior(Long userId, List<Long> staleIds) {
        // 读时兜底保留：写时已清理，这里只处理跨版本/事件丢失等异常残留。
        staleIds.forEach(id -> forgetContact(userId, id));
        log.warn("Dropped {} stale recommended contact(s) for user {}: {}", staleIds.size(), userId, staleIds);
    }

    private void validateContactFields(ContactDTO contactDTO) {
        String contactName = contactDTO.getContactName();
        if (contactName == null || contactName.isBlank()) {
            throw new InvalidContactException("contactName is required");
        }
        String accountNo = contactDTO.getAccountNo();
        if (accountNo != null && !accountNo.isBlank() && !accountNo.matches("\\d{6,32}")) {
            throw new InvalidContactException("accountNo must be 6-32 digits");
        }
        String phone = contactDTO.getPhone();
        if (phone != null && !phone.isBlank() && !phone.matches("\\+?[0-9\\- ]{6,20}")) {
            throw new InvalidContactException("phone must be 6-20 digits, optionally with +, - or spaces");
        }
    }

    private boolean isDeletedMarkerPresent(Long userId, Long contactId) {
        try {
            return Boolean.TRUE.equals(stringRedisTemplate.hasKey(deletedContactKey(userId, contactId)));
        } catch (RuntimeException e) {
            log.warn("Failed to read delete marker for contact {} of user {}: {}", contactId, userId, e.getMessage());
            return false;
        }
    }

    private void markDeleted(Long userId, Long contactId) {
        long ttlHours = deleteIdempotencyHours > 0 ? deleteIdempotencyHours : DEFAULT_DELETE_IDEMPOTENCY_HOURS;
        try {
            stringRedisTemplate.opsForValue()
                    .setIfAbsent(deletedContactKey(userId, contactId), "1", Duration.ofHours(ttlHours));
        } catch (RuntimeException e) {
            log.warn("Failed to write delete marker for contact {} of user {}: {}", contactId, userId, e.getMessage());
        }
    }

    private void trimAndExpire(String key, int ttlDays) {
        ZSetOperations<String, String> zSet = stringRedisTemplate.opsForZSet();
        zSet.removeRange(key, 0, -(recommendProperties.getKeepPerUser() + 1L));
        if (ttlDays > 0) {
            stringRedisTemplate.expire(key, Duration.ofDays(ttlDays));
        }
    }

    private static String normalizeScene(String scene) {
        return scene == null ? "default" : scene.trim().toLowerCase(Locale.ROOT);
    }

    private static LocalDateTime toLocalDateTime(Long epochMillis) {
        if (epochMillis == null || epochMillis <= 0) {
            return null;
        }
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), ZoneId.systemDefault());
    }

    private static String recentKey(Long userId) {
        return RECENT_CONTACTS_KEY_PREFIX + userId;
    }

    private static String freqKey(Long userId) {
        return FREQ_CONTACTS_KEY_PREFIX + userId;
    }

    private static String deletedContactKey(Long userId, Long contactId) {
        return DELETED_CONTACT_KEY_PREFIX + userId + ":" + contactId;
    }
}
