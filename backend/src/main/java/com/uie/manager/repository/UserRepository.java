package com.uie.manager.repository;

import com.uie.manager.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByUsername(String username);

    boolean existsByUsername(String username);

    List<User> findByRoleOrderByDisplayNameAsc(String role);

    List<User> findByRoleAndEnabledTrueOrderByDisplayNameAsc(String role);

    List<User> findByMentorIdOrderByDisplayNameAsc(Long mentorId);

    List<User> findAllByOrderByIdAsc();

    long countByRole(String role);

    long countByRoleAndEnabledTrue(String role);

    long countByMentorId(Long mentorId);
}
