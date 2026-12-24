package com.sdmtechworld.ticketmanager.user;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, UUID> {
    Optional<User> findByEmail(String email);

    @Query(value = "SELECT id FROM users WHERE role = 'ADMIN' ORDER BY id FOR UPDATE", nativeQuery = true)
    List<UUID> lockAdminIds();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findByIdForUpdate(UUID id);

    @Modifying
    @Query(value = """
            INSERT INTO users (name, email, password_hash, role)
            VALUES (:name, :email, :hash, 'CUSTOMER')
            ON CONFLICT (email) DO NOTHING
            """, nativeQuery = true)
    int insertCustomer(String name, String email, String hash);
}
