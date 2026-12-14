package com.carddemo.online.auth.config;

import com.carddemo.data.entity.UserSecurityEntity;
import com.carddemo.data.repository.UserSecurityRepository;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

import javax.sql.DataSource;

/**
 * Ensures {@link UserSecurityEntity} and {@link UserSecurityRepository} are registered when
 * {@code carddemo-online-auth} is assembled into {@code carddemo-app} (whose main class lives in
 * {@code com.carddemo.app} rather than {@code com.carddemo.data}), while staying inactive in
 * {@code @WebMvcTest} slices that have no {@link DataSource}.
 */
@AutoConfiguration(after = DataSourceAutoConfiguration.class, before = HibernateJpaAutoConfiguration.class)
@ConditionalOnClass({DataSource.class, UserSecurityRepository.class})
@ConditionalOnBean(DataSource.class)
@ConditionalOnMissingBean(UserSecurityRepository.class)
@EntityScan(basePackageClasses = UserSecurityEntity.class)
@EnableJpaRepositories(basePackageClasses = UserSecurityRepository.class)
public class OnlineAuthJpaAutoConfiguration {
}
