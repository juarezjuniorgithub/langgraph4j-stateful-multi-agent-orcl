package com.oracle.dev.jdbc.map;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "openstreetmap")
public record OpenStreetMapProperties(String nominatimBaseUrl, String embedBaseUrl, String userAgent) {
}
