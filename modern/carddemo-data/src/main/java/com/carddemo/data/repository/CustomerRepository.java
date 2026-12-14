package com.carddemo.data.repository;

import com.carddemo.data.entity.CustomerEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CustomerRepository extends JpaRepository<CustomerEntity, Long> {

    List<CustomerEntity> findByLastNameIgnoreCase(String lastName);

    Page<CustomerEntity> findAllByOrderByCustIdAsc(Pageable pageable);
}
