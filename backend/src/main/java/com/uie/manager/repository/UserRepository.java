package com.uie.manager.repository;

import com.uie.manager.entity.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> lockUser(@Param("id") Long id);

    // 按固定顺序锁定操作人、目标账号、相关导师与待交接学生。
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id in :ids or u.mentorId = :target order by u.id")
    List<User> lockAccessRows(@Param("ids") List<Long> ids, @Param("target") Long target);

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
