package com.uie.manager.repository;

import com.uie.manager.entity.Project;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface ProjectRepository extends JpaRepository<Project, Long> {

    List<Project> findAllByOrderByOrderNoAscTitleAsc();

    Optional<Project> findBySlug(String slug);

    boolean existsBySlug(String slug);

    @Modifying
    @Transactional
    void deleteBySlug(String slug);
}
