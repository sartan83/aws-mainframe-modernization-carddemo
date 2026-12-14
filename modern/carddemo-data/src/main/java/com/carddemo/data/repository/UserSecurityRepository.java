package com.carddemo.data.repository;

import com.carddemo.data.entity.UserSecurityEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UserSecurityRepository extends JpaRepository<UserSecurityEntity, String> {

    Page<UserSecurityEntity> findByUserIdGreaterThanEqualOrderByUserIdAsc(String userId, Pageable pageable);

    Page<UserSecurityEntity> findByUserIdLessThanEqualOrderByUserIdDesc(String userId, Pageable pageable);

    List<UserSecurityEntity> findByUserType(String userType);
}
