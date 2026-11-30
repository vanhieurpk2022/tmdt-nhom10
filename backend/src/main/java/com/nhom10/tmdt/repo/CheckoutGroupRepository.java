package com.nhom10.tmdt.repo;

import com.nhom10.tmdt.model.CheckoutGroup;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.rest.core.annotation.RepositoryRestResource;
import java.util.Optional;

@RepositoryRestResource(exported = false)
public interface CheckoutGroupRepository extends JpaRepository<CheckoutGroup, Long> {
    Optional<CheckoutGroup> findByIdAndUserEmail(Long id, String email);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from CheckoutGroup g where g.id = :id")
    Optional<CheckoutGroup> lockById(Long id);
}
