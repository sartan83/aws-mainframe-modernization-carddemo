package com.carddemo.data.repository;

import com.carddemo.data.entity.PendingAuthDetailEntity;
import com.carddemo.data.entity.PendingAuthDetailId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PendingAuthDetailRepository extends JpaRepository<PendingAuthDetailEntity, PendingAuthDetailId> {

    List<PendingAuthDetailEntity> findByAcctIdOrderByAuthDate9cAscAuthTime9cAsc(Long acctId);

    Page<PendingAuthDetailEntity> findByAcctIdOrderByAuthDate9cAscAuthTime9cAsc(Long acctId, Pageable pageable);

    List<PendingAuthDetailEntity> findByCardNumOrderByAuthDate9cAscAuthTime9cAsc(String cardNum);

    List<PendingAuthDetailEntity> findByMatchStatus(String matchStatus);

    List<PendingAuthDetailEntity> findByAuthFraud(String authFraud);
}
