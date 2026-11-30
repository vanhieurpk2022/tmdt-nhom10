package com.nhom10.tmdt.service.factory;

import com.nhom10.tmdt.enums.FactoryStatus;
import com.nhom10.tmdt.model.Factory;
import com.nhom10.tmdt.repo.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FactoryPublicVisibilityTest {
    final FactoryRepository factories = mock(FactoryRepository.class);
    final ProductRepository products = mock(ProductRepository.class);
    final FactoryServiceImp service = new FactoryServiceImp(factories, products, mock(OrderRepository.class), mock(UserRepository.class));

    @Test void publicListHidesUnavailableFactoriesIncludingPendingRegistrations() {
        List<Factory> all = new ArrayList<>();
        for (FactoryStatus status : FactoryStatus.values()) {
            all.add(Factory.builder().id((long)status.ordinal() + 1).factoryStatus(status).build());
        }
        all.add(Factory.builder().id(99L).build()); // Dữ liệu cũ chưa ghi trạng thái được coi là ACTIVE.
        when(factories.findAll()).thenReturn(all);
        when(products.countByFactory()).thenReturn(List.of());
        assertEquals(List.of(1L, 99L), service.getAllFactories().stream().map(item -> item.id()).toList());
    }

    @Test void directLinkToLockedFactoryIsUnavailableAndReopeningRestoresIt() {
        var factory = Factory.builder().id(42L).factoryStatus(FactoryStatus.SUSPENDED).build();
        when(factories.findById(42L)).thenReturn(Optional.of(factory));
        var error = assertThrows(ResponseStatusException.class, () -> service.getFactoryDetail(42L));
        assertEquals(404, error.getStatusCode().value());
        factory.setFactoryStatus(FactoryStatus.ACTIVE);
        when(products.countByFactory()).thenReturn(List.of());
        assertEquals(42L, service.getFactoryDetail(42L).id());
    }
}
