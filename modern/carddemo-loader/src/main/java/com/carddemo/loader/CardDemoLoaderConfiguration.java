package com.carddemo.loader;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Spring configuration for {@code carddemo-loader}.
 */
@Configuration
@EnableConfigurationProperties(CardDemoLoaderProperties.class)
public class CardDemoLoaderConfiguration {
}
