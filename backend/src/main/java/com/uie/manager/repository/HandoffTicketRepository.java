package com.uie.manager.repository;

import com.uie.manager.entity.HandoffTicket;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface HandoffTicketRepository extends JpaRepository<HandoffTicket, Long> {

    Optional<HandoffTicket> findByOwnerIdAndTicket(Long ownerId, String ticket);

    boolean existsByOwnerIdAndTicket(Long ownerId, String ticket);

    List<HandoffTicket> findByOwnerIdAndArchivedFalseOrderByModelAscSeqDesc(Long ownerId);

    List<HandoffTicket> findByOwnerIdAndArchivedTrueOrderByModelAscSeqDesc(Long ownerId);

    List<HandoffTicket> findByOwnerId(Long ownerId);

    long countByOwnerId(Long ownerId);

    @Modifying
    @Transactional
    void deleteByOwnerId(Long ownerId);

    @Modifying
    @Transactional
    void deleteByOwnerIdAndTicket(Long ownerId, String ticket);
}
