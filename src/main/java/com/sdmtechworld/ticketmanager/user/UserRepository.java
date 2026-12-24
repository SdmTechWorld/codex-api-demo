package com.sdmtechworld.ticketmanager.user;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, UUID> {
    Optional<User> findByEmail(String email);

    @Modifying
    @Query(value = """
            INSERT INTO users (name, email, password_hash, role)
            VALUES (:name, :email, :hash, 'CUSTOMER')
            ON CONFLICT (email) DO NOTHING
            """, nativeQuery = true)
    int insertCustomer(String name, String email, String hash);
}
