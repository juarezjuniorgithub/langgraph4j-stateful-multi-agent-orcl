package com.oracle.dev.jdbc.config;

import jakarta.annotation.PreDestroy;

import oracle.ucp.admin.UniversalConnectionPoolManager;
import oracle.ucp.admin.UniversalConnectionPoolManagerImpl;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OracleConfig {

  private static final Logger log = LoggerFactory.getLogger(OracleConfig.class);

  @PreDestroy
  public void destroyConnectionPools() throws Exception {
    UniversalConnectionPoolManager manager = UniversalConnectionPoolManagerImpl.getUniversalConnectionPoolManager();
    for (String poolName : manager.getConnectionPoolNames()) {
      log.info("Destroying Oracle UCP connection pool '{}'", poolName);
      manager.destroyConnectionPool(poolName);
    }
  }
}
