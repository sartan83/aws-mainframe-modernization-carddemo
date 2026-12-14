package com.carddemo.data.repository;

import com.carddemo.data.entity.AccountEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AccountRepository extends JpaRepository<AccountEntity, Long> {

    List<AccountEntity> findByActiveStatus(String activeStatus);

    List<AccountEntity> findByGroupId(String groupId);

    Page<AccountEntity> findAllByOrderByAcctIdAsc(Pageable pageable);
}
