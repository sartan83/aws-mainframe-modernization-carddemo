package com.carddemo.data.repository;

import com.carddemo.data.entity.TransactionCategoryBalanceEntity;
import com.carddemo.data.entity.TransactionCategoryBalanceId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TransactionCategoryBalanceRepository
        extends JpaRepository<TransactionCategoryBalanceEntity, TransactionCategoryBalanceId> {

    List<TransactionCategoryBalanceEntity> findByAcctIdOrderByTranTypeCdAscTranCatCdAsc(Long acctId);

    List<TransactionCategoryBalanceEntity> findAllByOrderByAcctIdAscTranTypeCdAscTranCatCdAsc();
}
