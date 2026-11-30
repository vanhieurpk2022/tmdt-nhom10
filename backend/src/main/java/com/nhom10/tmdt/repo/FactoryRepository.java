package com.nhom10.tmdt.repo;

import com.nhom10.tmdt.enums.FactoryStatus;
import com.nhom10.tmdt.model.Factory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;
import org.springframework.data.rest.core.annotation.RepositoryRestResource;

import java.util.List;
import java.util.Optional;

@RepositoryRestResource(path = "factory")
public interface FactoryRepository extends JpaRepository<Factory, Long>, JpaSpecificationExecutor<Factory> {
    List<Factory> findByFactoryStatus(FactoryStatus status);

    long countByFactoryStatus(FactoryStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from Factory f where f.id = :id")
    @org.springframework.data.rest.core.annotation.RestResource(exported = false)
    Optional<Factory> lockById(@org.springframework.data.repository.query.Param("id") Long id);

    @Query("select f.factoryStatus,count(f) from Factory f group by f.factoryStatus")
    List<Object[]> countStatuses();
}
