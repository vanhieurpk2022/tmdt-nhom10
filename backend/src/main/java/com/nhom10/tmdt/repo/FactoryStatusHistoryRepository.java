package com.nhom10.tmdt.repo;

import com.nhom10.tmdt.model.FactoryStatusHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.rest.core.annotation.RepositoryRestResource;
import java.util.List;

@RepositoryRestResource(exported = false)
public interface FactoryStatusHistoryRepository extends JpaRepository<FactoryStatusHistory,Long> {
    List<FactoryStatusHistory> findTop20ByFactoryIdOrderByIdDesc(Long factoryId);
}
