package com.carddemo.data.repository;

import com.carddemo.data.entity.PendingAuthSummaryEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PendingAuthSummaryRepository extends JpaRepository<PendingAuthSummaryEntity, Long> {

    List<PendingAuthSummaryEntity> findByCustId(Long custId);

    Page<PendingAuthSummaryEntity> findAllByOrderByAcctIdAsc(Pageable pageable);
}
