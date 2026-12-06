package com.uie.manager.repository;

import com.uie.manager.entity.ExperimentBranch;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface ExperimentBranchRepository extends JpaRepository<ExperimentBranch, Long> {

    List<ExperimentBranch> findByVersionIdOrderByOrderNoAscTitleAsc(Long versionId);

    Optional<ExperimentBranch> findByVersionIdAndSlug(Long versionId, String slug);

    boolean existsByVersionIdAndSlug(Long versionId, String slug);

    long countByVersionId(Long versionId);

    @Modifying
    @Transactional
    void deleteByVersionId(Long versionId);

    @Modifying
    @Transactional
    void deleteByVersionIdAndSlug(Long versionId, String slug);
}
