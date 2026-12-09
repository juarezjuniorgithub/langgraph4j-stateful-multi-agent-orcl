package com.oracle.dev.jdbc.config;

import java.sql.Connection;
import java.util.Arrays;
import javax.sql.DataSource;

import com.oracle.dev.jdbc.WorkflowApplication;
import oracle.ucp.admin.UniversalConnectionPoolManager;
import oracle.ucp.admin.UniversalConnectionPoolManagerImpl;
import oracle.ucp.jdbc.PoolDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OracleConfigTests {

  @Test
  void ucpPropertiesAreAppliedAndPoolIsDestroyedOnContextClose() throws Exception {
    ConfigurableApplicationContext context = SpringApplication.run(WorkflowApplication.class, "--server.port=0");

    UniversalConnectionPoolManager manager = UniversalConnectionPoolManagerImpl.getUniversalConnectionPoolManager();

    try {
      DataSource dataSource = context.getBean(DataSource.class);
      PoolDataSource poolDataSource = dataSource.unwrap(PoolDataSource.class);

      // The spring.datasource.oracleucp.* properties must be bound to the pool
      assertEquals("oracleMultiAgentPool", poolDataSource.getConnectionPoolName());
      assertEquals("oracle.jdbc.pool.OracleDataSource", poolDataSource.getConnectionFactoryClassName());
      assertEquals(2, poolDataSource.getInitialPoolSize());
      assertEquals(2, poolDataSource.getMinPoolSize());
      assertEquals(10, poolDataSource.getMaxPoolSize());
      assertTrue(poolDataSource.getValidateConnectionOnBorrow());
      assertEquals("jackson-json-provider",
          poolDataSource.getConnectionProperties().getProperty("oracle.jdbc.provider.json"));

      // Borrow a connection to force UCP to actually start the pool
      try (Connection ignored = dataSource.getConnection()) {
        assertTrue(Arrays.asList(manager.getConnectionPoolNames()).contains("oracleMultiAgentPool"));
      }
    } finally {
      context.close();
    }

    // OracleConfig @PreDestroy must have destroyed the pool
    assertFalse(Arrays.asList(manager.getConnectionPoolNames()).contains("oracleMultiAgentPool"));
  }
}
