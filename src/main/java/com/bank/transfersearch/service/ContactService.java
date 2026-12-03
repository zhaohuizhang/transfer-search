package com.bank.transfersearch.service;

import com.bank.transfersearch.dto.ContactDTO;
import com.bank.transfersearch.dto.RecommendResponseDTO;
import com.bank.transfersearch.dto.SearchResponseDTO;

import java.util.List;
import java.util.Set;

public interface ContactService {
    ContactDTO addContact(ContactDTO contactDTO);

    /** 全量更新；记录不存在或归属不符返回 404。 */
    ContactDTO updateContact(Long id, ContactDTO contactDTO);

    /** 删除并清理缓存/事件；重复删除幂等。 */
    void deleteContact(Long id, Long userId);

    /** 从推荐行为信号（recent/freq ZSet）中移除联系人。 */
    void forgetContact(Long userId, Long contactId);

    SearchResponseDTO searchContacts(Long userId, String keyword);

    List<String> analyze(String text, String analyzer);

    List<String> suggestContacts(Long userId, String prefix);

    /**
     * 首屏推荐联系人。
     *
     * @param limit 期望条数，最终会被钳制在 [1, search.recommend.max-limit]
     * @param scene 场景：transfer / collect / default
     */
    RecommendResponseDTO recommendContacts(Long userId, int limit, String scene);

    /** 记录一次转账成功事件（推荐功能的行为信号来源）。 */
    void recordTransfer(Long userId, Long contactId);

    /** 最近联系人 id 集合，按最近转账时间倒序。 */
    Set<Long> getRecentContacts(Long userId);

    /** 兼容旧接口：按姓名手工记录一次最近联系人（自动解析 contactId）。 */
    void addRecentContact(Long userId, String contactName);
}
