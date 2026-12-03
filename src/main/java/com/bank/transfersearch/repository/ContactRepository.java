package com.bank.transfersearch.repository;

import com.bank.transfersearch.entity.Contact;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ContactRepository extends JpaRepository<Contact, Long> {
    List<Contact> findByUserId(Long userId);

    /** 首屏推荐的兜底数据源：该用户最近新增的联系人。 */
    List<Contact> findTop50ByUserIdOrderByCreateTimeDesc(Long userId);

    /** 供兼容接口按姓名解析 contactId 使用。 */
    Optional<Contact> findFirstByUserIdAndContactName(Long userId, String contactName);
}
