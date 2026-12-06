package com.uie.manager.repository;

import com.uie.manager.entity.HandoffTicket;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface HandoffTicketRepository extends JpaRepository<HandoffTicket, Long> {

    Optional<HandoffTicket> findByTicket(String ticket);

    boolean existsByTicket(String ticket);

    List<HandoffTicket> findByArchivedFalseOrderByModelAscSeqDesc();

    List<HandoffTicket> findByArchivedTrueOrderByModelAscSeqDesc();

    List<HandoffTicket> findByBranchPathOrderBySeqAsc(String branchPath);

    List<HandoffTicket> findByModelAndBranchOrderBySeqAsc(String model, String branch);

    @Modifying
    @Transactional
    void deleteByTicket(String ticket);
}
