package com.carddemo.data.repository;

import com.carddemo.data.entity.TransactionEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TransactionRepository extends JpaRepository<TransactionEntity, String> {

    List<TransactionEntity> findByTranCardNumOrderByTranProcTsAsc(String tranCardNum);

    Page<TransactionEntity> findByTranCardNum(String tranCardNum, Pageable pageable);

    Page<TransactionEntity> findByTranIdGreaterThanEqualOrderByTranIdAsc(String tranId, Pageable pageable);

    Page<TransactionEntity> findByTranIdLessThanEqualOrderByTranIdDesc(String tranId, Pageable pageable);

    List<TransactionEntity> findByTranProcTsBetweenOrderByTranProcTsAscTranIdAsc(String startTs, String endTs);

    List<TransactionEntity> findByTranCardNumInAndTranProcTsBetweenOrderByTranProcTsAscTranIdAsc(
            Collection<String> cardNums, String startTs, String endTs);

    Optional<TransactionEntity> findTopByOrderByTranIdDesc();
}
