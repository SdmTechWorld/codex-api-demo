package com.sdmtechworld.ticketmanager;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import jakarta.validation.Validator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

import com.sdmtechworld.ticketmanager.user.AdminBootstrap;
import com.sdmtechworld.ticketmanager.user.Role;
import com.sdmtechworld.ticketmanager.user.UserRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AdminBootstrapTest extends PostgresTestSupport {
    @Autowired
    private UserRepository users;
    @Autowired
    private Validator validator;
    @Autowired
    private TransactionTemplate transactions;

    private static final String PASSWORD = "  bootstrap test  ";

    private void create(String email) {
        new AdminBootstrap(jdbc, transactions, validator).create(" Sam ", email, PASSWORD.toCharArray());
    }

    @AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM users WHERE email IN ('first@example.org', 'second@example.org')");
    }

    @Test
    void createsOneAdminAndPreservesPasswordWhitespace() {
        create(" First@Example.org ");
        var user = users.findByEmail("first@example.org").orElseThrow();
        assertThat(user.getName()).isEqualTo("Sam");
        assertThat(user.getRole()).isEqualTo(Role.ADMIN);
        assertThat(new BCryptPasswordEncoder().matches(PASSWORD, user.getPasswordHash())).isTrue();
        assertThatThrownBy(() -> create("second@example.org")).isInstanceOf(IllegalStateException.class);
        assertThat(users.findByEmail("second@example.org")).isEmpty();
    }

    @Test
    void neverPromotesExistingCustomer() {
        jdbc.update(INSERT_USER, "Original", "first@example.org", "original-hash", "CUSTOMER");
        assertThatThrownBy(() -> create(" FIRST@example.org ")).isInstanceOf(IllegalStateException.class);
        var user = users.findByEmail("first@example.org").orElseThrow();
        assertThat(user.getRole()).isEqualTo(Role.CUSTOMER);
        assertThat(user.getPasswordHash()).isEqualTo("original-hash");
    }

    @Test
    void rejectsInvalidIdentityBeforeWriting() {
        assertThatThrownBy(() -> create("invalid")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AdminBootstrap(jdbc, transactions, validator)
                .create(" ", "first@example.org", PASSWORD.toCharArray())).isInstanceOf(IllegalArgumentException.class);
        assertThat(users.findByEmail("first@example.org")).isEmpty();
    }

    @Test
    void concurrentAttemptsHaveOneWinner() throws Exception {
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> attempt(start, "first@example.org"));
            var second = pool.submit(() -> attempt(start, "second@example.org"));
            start.countDown();
            assertThat(first.get()).isNotEqualTo(second.get());
            assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE role = 'ADMIN'", Integer.class))
                    .isOne();
        }
    }

    private boolean attempt(CountDownLatch start, String email) throws InterruptedException {
        start.await();
        try {
            create(email);
            return true;
        } catch (IllegalStateException conflict) {
            assertThat(conflict).hasMessage("Administrator already exists or email is in use");
            return false;
        }
    }
}
