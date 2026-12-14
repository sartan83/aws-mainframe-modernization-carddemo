package com.carddemo.online.transactions.config;

import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.context.annotation.Configuration;

@Configuration
@AutoConfigurationPackage(basePackages = "com.carddemo.data")
public class TransactionsModuleConfiguration {
}
