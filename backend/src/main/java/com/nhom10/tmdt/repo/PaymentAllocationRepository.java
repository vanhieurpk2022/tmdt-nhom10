package com.nhom10.tmdt.repo;

import com.nhom10.tmdt.model.PaymentAllocation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.rest.core.annotation.RepositoryRestResource;
import java.util.*;

@RepositoryRestResource(exported = false)
public interface PaymentAllocationRepository extends JpaRepository<PaymentAllocation, Long> {
    List<PaymentAllocation> findByAttemptIdOrderByOrderIdAsc(Long attemptId);
    Optional<PaymentAllocation> findByAttemptIdAndOrderId(Long attemptId, Long orderId);
}
