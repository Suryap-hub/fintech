package com.project.fintech.integration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Proves the database constraints protect data even if application code had a bug. */
class RepositoryIntegrationTest extends IntegrationTestBase {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void negativeBalance_isRejectedByCheckConstraint() throws Exception {
        TestUser user = newUser();
        long id = createAccount(user, "INR").get("id").asLong();
        assertThatThrownBy(() -> jdbc.update("update accounts set balance = -1 where id = ?", id))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_accounts_balance_non_negative");
    }

    @Test
    void duplicateAccountNumber_isRejectedByUniqueConstraint() throws Exception {
        TestUser user = newUser();
        String number = createAccount(user, "INR").get("accountNumber").asText();
        long otherId = createAccount(user, "INR").get("id").asLong();
        assertThatThrownBy(() -> jdbc.update("update accounts set account_number = ? where id = ?", number, otherId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void flywayCreatedAllTables() {
        Integer tables = jdbc.queryForObject("""
                select count(*) from information_schema.tables where table_schema = 'public' and table_name in
                ('users','roles','user_roles','accounts','transactions','transaction_entries','idempotency_keys',
                 'fraud_alerts','notifications','audit_logs')""", Integer.class);
        assertThat(tables).isEqualTo(10);
    }
}
