package com.finsight;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import javax.sql.DataSource;
import java.sql.Connection;

import static org.assertj.core.api.Assertions.assertThat;

/** The live database was created by Hibernate, before migrations existed. */
class ExistingDatabaseUpgradeTest extends IntegrationTest {

    @Autowired
    private DataSource dataSource;

    @BeforeEach
    @AfterEach
    void dropLegacySchema() {
        jdbc.execute("DROP SCHEMA IF EXISTS legacy CASCADE");
    }

    @Test
    void upgradeKeepsExistingRowsEvenIfTheyBreakTheNewRules() throws Exception {
        jdbc.execute("CREATE SCHEMA legacy");
        try (Connection connection = dataSource.getConnection()) {
            connection.setSchema("legacy");
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V1__initial_schema.sql"));
            connection.setSchema("public");
        }
        jdbc.update("""
                INSERT INTO legacy.accounts VALUES
                (gen_random_uuid(), gen_random_uuid(), 'FS1', 'SAVINGS', -50, now())
                """);

        Flyway.configure().dataSource(dataSource).schemas("legacy").defaultSchema("legacy")
                .baselineOnMigrate(true).baselineVersion("1").load().migrate();

        assertThat(jdbc.queryForObject("SELECT balance FROM legacy.accounts", Integer.class)).isEqualTo(-50);
        assertThat(jdbc.queryForObject("SELECT to_regclass('legacy.idempotency_records') IS NOT NULL", Boolean.class))
                .isTrue();
    }
}
