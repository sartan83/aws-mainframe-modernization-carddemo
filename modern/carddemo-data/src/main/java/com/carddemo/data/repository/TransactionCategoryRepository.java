package com.carddemo.data.repository;

import com.carddemo.data.entity.TransactionCategoryEntity;
import com.carddemo.data.entity.TransactionCategoryId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TransactionCategoryRepository extends JpaRepository<TransactionCategoryEntity, TransactionCategoryId> {

    List<TransactionCategoryEntity> findByTranTypeOrderByTranCatCdAsc(String tranType);

    List<TransactionCategoryEntity> findAllByOrderByTranTypeAscTranCatCdAsc();
}
