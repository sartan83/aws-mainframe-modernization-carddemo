package com.carddemo.data.repository;

import com.carddemo.data.entity.CardEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CardRepository extends JpaRepository<CardEntity, String> {

    List<CardEntity> findByAcctId(Long acctId);

    List<CardEntity> findByAcctIdOrderByCardNumAsc(Long acctId);

    Page<CardEntity> findByAcctId(Long acctId, Pageable pageable);

    Page<CardEntity> findByCardNumGreaterThanEqualOrderByCardNumAsc(String cardNum, Pageable pageable);

    Page<CardEntity> findByCardNumLessThanEqualOrderByCardNumDesc(String cardNum, Pageable pageable);
}
