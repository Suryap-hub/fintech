package com.project.fintech.repository;

import com.project.fintech.entity.FraudAlert;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface FraudAlertRepository extends JpaRepository<FraudAlert, Long>, JpaSpecificationExecutor<FraudAlert> {

    boolean existsByTransaction_IdAndRuleCode(Long transactionId, String ruleCode);

    long countByTransaction_Id(Long transactionId);

    @Override
    @EntityGraph(attributePaths = "transaction")
    Page<FraudAlert> findAll(Specification<FraudAlert> spec, Pageable pageable);
}
