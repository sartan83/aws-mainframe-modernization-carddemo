package com.carddemo.data.repository;

import com.carddemo.data.entity.TransactionTypeEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TransactionTypeRepository extends JpaRepository<TransactionTypeEntity, String> {

    List<TransactionTypeEntity> findAllByOrderByTranTypeAsc();

    Page<TransactionTypeEntity> findByTranTypeGreaterThanEqualOrderByTranTypeAsc(String tranType, Pageable pageable);
}
