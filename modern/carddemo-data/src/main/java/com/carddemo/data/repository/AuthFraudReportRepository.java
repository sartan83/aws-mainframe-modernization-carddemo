package com.carddemo.data.repository;

import com.carddemo.data.entity.AuthFraudReportEntity;
import com.carddemo.data.entity.AuthFraudReportId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AuthFraudReportRepository extends JpaRepository<AuthFraudReportEntity, AuthFraudReportId> {

    List<AuthFraudReportEntity> findByCardNumOrderByAuthTsDesc(String cardNum);

    List<AuthFraudReportEntity> findByAcctIdOrderByAuthTsDesc(Long acctId);

    List<AuthFraudReportEntity> findByCustIdOrderByAuthTsDesc(Long custId);
}
