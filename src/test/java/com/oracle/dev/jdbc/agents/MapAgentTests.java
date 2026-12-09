package com.oracle.dev.jdbc.agents;

import java.util.List;
import java.util.Map;

import com.oracle.dev.jdbc.map.MapService;
import com.oracle.dev.jdbc.map.MapTools;
import com.oracle.dev.jdbc.services.AgentExecutionTracker;
import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.state.AgentState;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MapAgentTests {

  @Test
  void usesWeatherAgentCoordinatesForTheMapLookup() {
    ChatClient.Builder builder = mock(ChatClient.Builder.class);
    ChatClient chatClient = mock(ChatClient.class);
    MapService mapService = mock(MapService.class);
    when(builder.defaultSystem(anyString())).thenReturn(builder);
    when(builder.build()).thenReturn(chatClient);
    when(chatClient.prompt()).thenThrow(new IllegalStateException("LLM unavailable"));

    MapService.PlaceInfo place = new MapService.PlaceInfo("Dublin, Ireland", 53.3498, -6.2603, "city");
    when(mapService.lookup(53.3498, -6.2603)).thenReturn(place);
    when(mapService.buildMap(place)).thenReturn(Map.of("place", place.displayName()));

    MapAgent agent = new MapAgent(builder, mapService, new MapTools(mapService), new AgentExecutionTracker());
    AgentState state = new AgentState(Map.of("location", "Dublin", "coordinates",
        Map.of("latitude", 53.3498, "longitude", -6.2603), "agents", List.of(WeatherAgent.NAME)));

    Map<String, Object> result = agent.apply(state, RunnableConfig.builder().build());

    verify(mapService).lookup(53.3498, -6.2603);
    assertEquals(List.of(WeatherAgent.NAME, MapAgent.NAME), result.get("agents"));
    assertEquals("Dublin, Ireland", ((Map<?, ?>) result.get("map")).get("place"));
  }

  @Test
  void marksTheLookupStepAsFailedWhenTheMapProviderFails() {
    ChatClient.Builder builder = mock(ChatClient.Builder.class);
    ChatClient chatClient = mock(ChatClient.class);
    MapService mapService = mock(MapService.class);
    AgentExecutionTracker tracker = new AgentExecutionTracker();
    String runId = tracker.start();
    when(builder.defaultSystem(anyString())).thenReturn(builder);
    when(builder.build()).thenReturn(chatClient);
    when(mapService.lookup(53.3498, -6.2603)).thenThrow(new IllegalStateException("Map provider unavailable"));

    MapAgent agent = new MapAgent(builder, mapService, new MapTools(mapService), tracker);
    AgentState state = new AgentState(Map.of("coordinates", Map.of("latitude", 53.3498, "longitude", -6.2603)));
    RunnableConfig config = RunnableConfig.builder().putMetadata("runId", runId).build();

    assertThrows(IllegalStateException.class, () -> agent.apply(state, config));

    AgentExecutionTracker.Step step = tracker.progress(runId).orElseThrow().steps().getFirst();
    assertEquals(AgentExecutionTracker.Status.FAILED, step.status());
    assertEquals("Map provider unavailable", step.error());
  }
}
