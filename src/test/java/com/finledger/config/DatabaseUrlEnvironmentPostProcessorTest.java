package com.finledger.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class DatabaseUrlEnvironmentPostProcessorTest {

  private final DatabaseUrlEnvironmentPostProcessor processor = new DatabaseUrlEnvironmentPostProcessor();

  @Test
  void convertsHostedPostgresUrl() {
    Map<String, Object> p = DatabaseUrlEnvironmentPostProcessor.toProperties(
        "postgresql://finledger:p%40ss+w0rd@dpg-example-a:5432/finledger?sslmode=require");
    assertThat(p).containsEntry("spring.datasource.url", "jdbc:postgresql://dpg-example-a:5432/finledger?sslmode=require")
        .containsEntry("spring.datasource.username", "finledger")
        .containsEntry("spring.datasource.password", "p@ss+w0rd");
  }

  @Test
  void hostWithoutPort() {
    assertThat(DatabaseUrlEnvironmentPostProcessor.toProperties("postgres://u:x@db/app"))
        .containsEntry("spring.datasource.url", "jdbc:postgresql://db/app");
  }

  @Test
  void rejectsOtherSchemes() {
    assertThatThrownBy(() -> DatabaseUrlEnvironmentPostProcessor.toProperties("mysql://u:p@h/db"))
        .isInstanceOf(IllegalStateException.class).hasMessageNotContaining("u:p");
  }

  @Test
  void explicitDbUrlWins() {
    MockEnvironment env = new MockEnvironment()
        .withProperty("DATABASE_URL", "postgresql://u:p@h/db").withProperty("DB_URL", "jdbc:postgresql://other/db");
    processor.postProcessEnvironment(env, null);
    assertThat(env.getPropertySources().contains(DatabaseUrlEnvironmentPostProcessor.SOURCE_NAME)).isFalse();
  }

  @Test
  void appliedWhenOnlyDatabaseUrlIsSet() {
    MockEnvironment env = new MockEnvironment().withProperty("DATABASE_URL", "postgresql://u:p@h:5432/db");
    processor.postProcessEnvironment(env, null);
    assertThat(env.getProperty("spring.datasource.url")).isEqualTo("jdbc:postgresql://h:5432/db");
    assertThat(env.getProperty("spring.datasource.password")).isEqualTo("p");
  }
}
