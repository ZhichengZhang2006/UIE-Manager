package com.uie.manager.repository;

import com.uie.manager.entity.Project;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface ProjectRepository extends JpaRepository<Project, Long> {

    List<Project> findByOwnerIdOrderByOrderNoAscTitleAsc(Long ownerId);

    Optional<Project> findByOwnerIdAndSlug(Long ownerId, String slug);

    boolean existsByOwnerIdAndSlug(Long ownerId, String slug);

    long countByOwnerId(Long ownerId);

    List<Project> findByOwnerId(Long ownerId);

    List<Project> findAllByOrderByOrderNoAscTitleAsc();

    @Modifying
    @Transactional
    void deleteByOwnerId(Long ownerId);

    @Modifying
    @Transactional
    void deleteByOwnerIdAndSlug(Long ownerId, String slug);
}
