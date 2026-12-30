package com.project.fintech.repository;

import com.project.fintech.entity.IdempotencyRecord;
import com.project.fintech.entity.IdempotencyStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecord, Long> {

    Optional<IdempotencyRecord> findByUserIdAndIdempotencyKey(Long userId, String idempotencyKey);

    @Modifying
    @Transactional
    @Query("delete from IdempotencyRecord r where r.status = :status and r.updatedAt < :before")
    int deleteByStatusAndUpdatedAtBefore(@Param("status") IdempotencyStatus status, @Param("before") Instant before);
}
