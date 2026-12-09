package com.oracle.dev.jdbc.weather;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "openweather")
public record WeatherProperties(String apiKey, String baseUrl, String geocodingPath, String reverseGeocodingPath,
    String currentWeatherPath, String forecastPath) {
}
