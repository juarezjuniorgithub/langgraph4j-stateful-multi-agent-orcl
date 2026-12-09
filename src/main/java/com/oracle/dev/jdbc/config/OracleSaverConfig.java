package com.oracle.dev.jdbc.config;

import javax.sql.DataSource;

import org.bsc.langgraph4j.checkpoint.CreateOption;
import org.bsc.langgraph4j.checkpoint.OracleSaverV2;
import org.bsc.langgraph4j.checkpoint.OracleSaverV2Dashboard;
import org.bsc.langgraph4j.serializer.std.ObjectStreamStateSerializer;
import org.bsc.langgraph4j.state.AgentState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OracleSaverConfig {

  private static final Logger log = LoggerFactory.getLogger(OracleSaverConfig.class);

  @Bean
  public OracleSaverV2 oracleSaver(DataSource dataSource) throws Exception {
    log.info("Creating LangGraph4j OracleSaverV2 checkpoint saver with CREATE_IF_NOT_EXISTS");
    return OracleSaverV2.builder().dataSource(dataSource)
        .stateSerializer(new ObjectStreamStateSerializer<>(AgentState::new))
        .createOption(CreateOption.CREATE_IF_NOT_EXISTS).build();
  }

  @Bean
  public OracleSaverV2Dashboard oracleSaverDashboard(DataSource dataSource) throws Exception {
    log.info("Creating LangGraph4j OracleSaverV2Dashboard with CREATE_IF_NOT_EXISTS");
    return OracleSaverV2Dashboard.builder().dataSource(dataSource)
        .stateSerializer(new ObjectStreamStateSerializer<>(AgentState::new))
        .createOption(CreateOption.CREATE_IF_NOT_EXISTS).build();
  }
}
