package com.carddemo.data.repository;

import com.carddemo.data.entity.DisclosureGroupEntity;
import com.carddemo.data.entity.DisclosureGroupId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DisclosureGroupRepository extends JpaRepository<DisclosureGroupEntity, DisclosureGroupId> {

    List<DisclosureGroupEntity> findByAcctGroupId(String acctGroupId);

    Optional<DisclosureGroupEntity> findByAcctGroupIdAndTranTypeCdAndTranCatCd(
            String acctGroupId, String tranTypeCd, Integer tranCatCd);
}
