package com.oracle.dev.jdbc.controllers;

import java.time.DateTimeException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.oracle.dev.jdbc.services.WorkflowService;
import com.oracle.dev.jdbc.util.DateUtils;

@Controller
public class WebController {

  public static final String DEFAULT_LOCATION = "Dublin";

  private static final Logger log = LoggerFactory.getLogger(WebController.class);

  private final WorkflowService workflowService;

  public WebController(WorkflowService workflowService) {
    this.workflowService = workflowService;
  }

  @GetMapping("/")
  public String index(Model model) {
    log.info("GUI GET / received; rendering search form with defaults");
    addDefaults(model);
    return "index";
  }

  @GetMapping("/search")
  public String search(@RequestParam String location, @RequestParam(required = false) String date,
      @RequestParam(defaultValue = "false") boolean forceRefresh, Model model) {
    try {
      log.info("GUI GET /search received: location='{}', date='{}', forceRefresh={}", location, date, forceRefresh);
      WorkflowService.WorkflowResult result = workflowService.run(location, date, forceRefresh);
      log.info("GUI GET /search completed: location='{}', requestedDate={}, memoryHit={}", result.location(),
          result.requestedDate(), result.memoryHit());
      model.addAttribute("result", result);
      return "result";
    } catch (IllegalArgumentException | DateTimeException e) {
      log.warn("GUI GET /search validation failed: {}", e.getMessage());
      model.addAttribute("error", e.getMessage());
    } catch (Exception e) {
      log.error("GUI GET /search failed unexpectedly", e);
      model.addAttribute("error", "Unexpected error: " + e.getMessage());
    }
    addDefaults(model);
    model.addAttribute("submittedLocation", location);
    return "index";
  }

  @GetMapping("/history")
  public String history(Model model) throws Exception {
    log.info("GUI GET /history received");
    var locations = workflowService.rememberedLocations();
    log.info("GUI GET /history completed: {} remembered locations", locations.size());
    model.addAttribute("locations", locations);
    return "history";
  }

  @GetMapping("/forget")
  public String forget(@RequestParam String location) throws Exception {
    log.info("GUI GET /forget received: location='{}'", location);
    workflowService.forget(location);
    log.info("GUI GET /forget completed: location='{}'", location);
    return "redirect:/history";
  }

  private void addDefaults(Model model) {
    model.addAttribute("defaultLocation", DEFAULT_LOCATION);
    model.addAttribute("defaultDate", DateUtils.defaultDate());
  }
}
