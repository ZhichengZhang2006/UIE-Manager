package com.uie.manager.repository;

import com.uie.manager.entity.ExperimentVersion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface ExperimentVersionRepository extends JpaRepository<ExperimentVersion, Long> {

    List<ExperimentVersion> findByProjectIdOrderByOrderNoAscTitleAsc(Long projectId);

    Optional<ExperimentVersion> findByProjectIdAndSlug(Long projectId, String slug);

    boolean existsByProjectIdAndSlug(Long projectId, String slug);

    long countByProjectId(Long projectId);

    @Modifying
    @Transactional
    void deleteByProjectId(Long projectId);

    @Modifying
    @Transactional
    void deleteByProjectIdAndSlug(Long projectId, String slug);
}
