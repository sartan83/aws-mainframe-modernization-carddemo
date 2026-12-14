package com.carddemo.data.repository;

import com.carddemo.data.entity.CardXrefEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CardXrefRepository extends JpaRepository<CardXrefEntity, String> {

    List<CardXrefEntity> findByAcctId(Long acctId);

    List<CardXrefEntity> findByCustId(Long custId);

    Optional<CardXrefEntity> findFirstByAcctIdOrderByCardNumAsc(Long acctId);

    List<CardXrefEntity> findAllByOrderByCardNumAsc();
}
