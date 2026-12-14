package com.carddemo.data.config;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactoryBean;

import javax.sql.DataSource;

/**
 * Canonical Spring Boot auto-configuration that registers {@code carddemo-data} JPA entities
 * and repositories whenever a {@link DataSource} is present and no other configuration has
 * already registered JPA repositories.
 *
 * <p>Stays inactive in {@code @WebMvcTest} and unit-test slices without a {@link DataSource}.
 */
@AutoConfiguration(
        after = DataSourceAutoConfiguration.class,
        before = {HibernateJpaAutoConfiguration.class, JpaRepositoriesAutoConfiguration.class}
)
@ConditionalOnClass({DataSource.class, JpaRepositoryFactoryBean.class})
@ConditionalOnBean(DataSource.class)
@ConditionalOnMissingBean(JpaRepositoryFactoryBean.class)
@EntityScan("com.carddemo.data.entity")
@EnableJpaRepositories("com.carddemo.data.repository")
public class CardDemoDataJpaConfiguration {
}
