package com.carddemo.online.users;

import com.carddemo.data.entity.UserSecurityEntity;
import com.carddemo.data.repository.UserSecurityRepository;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * Registers CardDemo JPA entities and repositories when {@code carddemo-online-users}
 * is scanned by {@code CardDemoApplication}.
 */
@Configuration
@Profile("!users-unit-test")
@EntityScan(basePackageClasses = UserSecurityEntity.class)
@EnableJpaRepositories(basePackageClasses = UserSecurityRepository.class)
public class UsersDataJpaConfiguration {
}
