package com.finledger.config;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Accepts a {@code DATABASE_URL} of the form {@code postgresql://user:password@host:port/database}
 * (as provided by Render, Heroku and similar hosts) and turns it into the JDBC URL, user name and
 * password Spring Boot expects. It is used only when {@code DATABASE_URL} is set and
 * {@code DB_URL} is not; otherwise the {@code DB_*} variables apply unchanged.
 */
public class DatabaseUrlEnvironmentPostProcessor implements EnvironmentPostProcessor {

  static final String SOURCE_NAME = "databaseUrl";

  @Override
  public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
    String databaseUrl = environment.getProperty("DATABASE_URL");
    if (databaseUrl == null || databaseUrl.isBlank() || environment.containsProperty("DB_URL")) {
      return;
    }
    environment.getPropertySources().addFirst(new MapPropertySource(SOURCE_NAME, toProperties(databaseUrl)));
  }

  static Map<String, Object> toProperties(String databaseUrl) {
    URI uri;
    try {
      uri = URI.create(databaseUrl.trim());
    } catch (IllegalArgumentException e) {
      throw new IllegalStateException("DATABASE_URL is not a valid URL", e);
    }
    String scheme = uri.getScheme();
    if (!"postgres".equals(scheme) && !"postgresql".equals(scheme)) {
      throw new IllegalStateException("DATABASE_URL must start with postgresql://");
    }
    if (uri.getHost() == null || uri.getPath() == null || uri.getPath().length() < 2) {
      throw new IllegalStateException("DATABASE_URL must contain a host and a database name");
    }
    StringBuilder jdbc = new StringBuilder("jdbc:postgresql://").append(uri.getHost());
    if (uri.getPort() > 0) {
      jdbc.append(':').append(uri.getPort());
    }
    jdbc.append(uri.getRawPath());
    if (uri.getRawQuery() != null) {
      jdbc.append('?').append(uri.getRawQuery());
    }
    Map<String, Object> properties = new HashMap<>();
    properties.put("spring.datasource.url", jdbc.toString());
    String userInfo = uri.getRawUserInfo();
    if (userInfo != null) {
      int colon = userInfo.indexOf(':');
      String user = colon < 0 ? userInfo : userInfo.substring(0, colon);
      properties.put("spring.datasource.username", decode(user));
      if (colon >= 0) {
        properties.put("spring.datasource.password", decode(userInfo.substring(colon + 1)));
      }
    }
    return properties;
  }

  private static String decode(String value) {
    return URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8);
  }
}
