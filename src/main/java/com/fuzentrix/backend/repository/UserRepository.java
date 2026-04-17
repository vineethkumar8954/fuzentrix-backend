package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByEmail(String email);

    // Used by PermissionResolver.hasRole() — traverses User.roles collection
    boolean existsByIdAndRolesName(UUID userId, String roleName);
}
