package com.sdmtechworld.ticketmanager.user;

import java.io.Console;
import java.util.Arrays;

import jakarta.validation.Validator;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import com.sdmtechworld.ticketmanager.security.AccountCredentials;
import com.sdmtechworld.ticketmanager.security.AccountCredentials.Identity;

/** Invoked only by the offline command. No web component or startup runner. */
public final class AdminBootstrap {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final Validator validator;

    public AdminBootstrap(JdbcTemplate jdbc, TransactionTemplate transactions, Validator validator) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.validator = validator;
    }

    public static void run(ApplicationContext context, Console console) {
        var bootstrap = new AdminBootstrap(context.getBean(JdbcTemplate.class),
                context.getBean(TransactionTemplate.class), context.getBean(Validator.class));
        String name = console.readLine("Administrator name: ");
        String email = console.readLine("Email: ");
        char[] password = console.readPassword("Password: ");
        if (password == null) {
            throw new IllegalArgumentException("Missing password");
        }
        try {
            if (name == null || email == null) {
                throw new IllegalArgumentException("Missing administrator details");
            }
            bootstrap.create(name, email, password);
            console.printf("Initial administrator created.%n");
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    public void create(String name, String email, char[] password) {
        var identity = new Identity(name, email);
        identity.validate(validator);
        String hash = AccountCredentials.hash(password);
        transactions.executeWithoutResult(status -> {
            // Serialize first-admin checks even when the users table is empty.
            jdbc.execute("LOCK TABLE users IN SHARE ROW EXCLUSIVE MODE");
            if (Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM users WHERE role = 'ADMIN' OR email = ?)
                    """, Boolean.class, identity.email()))) {
                throw new IllegalStateException("Administrator already exists or email is in use");
            }
            jdbc.update("""
                    INSERT INTO users (name, email, password_hash, role) VALUES (?, ?, ?, 'ADMIN')
                    """, identity.name(), identity.email(), hash);
        });
    }
}
