package com.finledger;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The application runs on PostgreSQL with the schema created by Flyway (and validated by Hibernate at startup). */
class DatabaseSchemaTest extends IntegrationTest {
    @Test
    void runsOnPostgresWithFlywayMigrations() {
        assertThat(jdbc.queryForObject("select version()", String.class)).startsWith("PostgreSQL 16");
        assertThat(jdbc.queryForObject("select count(*) from flyway_schema_history where success", Integer.class)).isPositive();
        assertThat(jdbc.queryForList("select code from accounts where owner_id is null order by id", String.class))
            .containsExactly("SYS-BANK", "SYS-CLEARING");
        assertThat(jdbc.queryForObject("select count(*) from information_schema.triggers where trigger_name = 'trg_journal_entry_balanced'",
            Integer.class)).isPositive();
    }
}
