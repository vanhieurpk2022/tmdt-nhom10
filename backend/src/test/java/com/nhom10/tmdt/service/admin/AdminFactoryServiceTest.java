package com.nhom10.tmdt.service.admin;

import com.nhom10.tmdt.dto.admin.*;
import com.nhom10.tmdt.enums.*;
import com.nhom10.tmdt.model.*;
import com.nhom10.tmdt.repo.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.server.ResponseStatusException;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AdminFactoryServiceTest {
    final FactoryRepository factories = mock(FactoryRepository.class);
    final UserRepository users = mock(UserRepository.class);
    final RoleRepository roles = mock(RoleRepository.class);
    final FactoryStatusHistoryRepository history = mock(FactoryStatusHistoryRepository.class);
    final EntityManager em = mock(EntityManager.class);
    final Clock clock = Clock.fixed(Instant.parse("2026-11-30T08:00:00Z"),ZoneOffset.UTC);
    final AdminFactoryService service = new AdminFactoryService(factories,users,roles,history,em,clock);
    Factory factory;
    User owner;

    @BeforeEach @SuppressWarnings("unchecked") void prepare() {
        factory = Factory.builder().id(99L).name("Xưởng kiểm thử").factoryStatus(FactoryStatus.PENDING).factoryImages(List.of()).build();
        owner = User.builder().id(10L).email("owner@factory.test").status(UserStatus.ACTIVE).factory(factory).build();
        when(factories.lockById(99L)).thenReturn(Optional.of(factory));
        when(users.findByFactoryIdOrderByIdDesc(99L)).thenReturn(List.of(owner));
        when(history.findTop20ByFactoryIdOrderByIdDesc(99L)).thenReturn(List.of());
        TypedQuery<Object[]> query = mock(TypedQuery.class);
        when(em.createQuery(anyString(),eq(Object[].class))).thenReturn(query);
        when(query.setParameter(eq("ids"),any())).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of());
    }
    AdminFactoryStatusRequest change(FactoryStatus next, FactoryStatus expected) {
        return new AdminFactoryStatusRequest(next,expected,"Đã kiểm tra hồ sơ xưởng");
    }
    @Test void approvalGrantsOwnerAndFactoryRoleAndRecordsActor() {
        Role factoryRole = Role.builder().id(2L).name("FACTORY").build();
        when(roles.findByName("FACTORY")).thenReturn(Optional.of(factoryRole));
        service.changeStatus(99L,change(FactoryStatus.ACTIVE,FactoryStatus.PENDING),"admin@factory.test");
        assertEquals(FactoryStatus.ACTIVE,factory.getFactoryStatus());
        assertEquals(FactoryRole.OWNER,owner.getFactoryRole()); assertTrue(owner.getRoles().contains(factoryRole));
        var audit = ArgumentCaptor.forClass(FactoryStatusHistory.class); verify(history).save(audit.capture());
        assertEquals(FactoryStatus.PENDING,audit.getValue().getPreviousStatus());
        assertEquals("admin@factory.test",audit.getValue().getChangedBy()); assertEquals(clock.instant(),audit.getValue().getCreatedAt());
    }
    @Test void rejectionDoesNotGrantFactoryPermissions() {
        service.changeStatus(99L,change(FactoryStatus.REJECTED,FactoryStatus.PENDING),"admin@factory.test");
        assertEquals(FactoryStatus.REJECTED,factory.getFactoryStatus()); assertNull(owner.getFactoryRole()); assertTrue(owner.getRoles().isEmpty());
        verifyNoInteractions(roles); verify(users,never()).save(any());
    }
    @Test void suspensionKeepsIndividualAccountStatusButBlocksFactoryAccessUntilReopened() {
        factory.setFactoryStatus(FactoryStatus.ACTIVE); owner.setFactoryRole(FactoryRole.OWNER);
        service.changeStatus(99L,change(FactoryStatus.SUSPENDED,FactoryStatus.ACTIVE),"admin@factory.test");
        assertEquals(FactoryStatus.SUSPENDED,factory.getFactoryStatus()); assertEquals(UserStatus.ACTIVE,owner.getStatus());
        assertEquals(FactoryRole.OWNER,owner.getFactoryRole()); verify(users,never()).save(any());
        assertThrows(com.nhom10.tmdt.security.FactoryAccountBlockedException.class,
            () -> com.nhom10.tmdt.security.FactoryAccountPolicy.requireLoginAllowed(owner));
        service.changeStatus(99L,change(FactoryStatus.ACTIVE,FactoryStatus.SUSPENDED),"admin@factory.test");
        assertDoesNotThrow(() -> com.nhom10.tmdt.security.FactoryAccountPolicy.requireLoginAllowed(owner));
    }
    @Test void staleOrInvalidStatusAndBlankReasonCannotChangeFactory() {
        assertThrows(ResponseStatusException.class,() -> service.changeStatus(99L,change(FactoryStatus.SUSPENDED,FactoryStatus.ACTIVE),"admin"));
        assertThrows(ResponseStatusException.class,() -> service.changeStatus(99L,change(FactoryStatus.CLOSED,FactoryStatus.PENDING),"admin"));
        assertThrows(ResponseStatusException.class,() -> service.changeStatus(99L,new AdminFactoryStatusRequest(FactoryStatus.REJECTED,FactoryStatus.PENDING,"     "),"admin"));
        assertEquals(FactoryStatus.PENDING,factory.getFactoryStatus()); verify(factories,never()).saveAndFlush(any()); verify(history,never()).save(any());
    }
    @Test void missingOrAmbiguousOwnerCannotBeApproved() {
        when(users.findByFactoryIdOrderByIdDesc(99L)).thenReturn(List.of());
        assertThrows(ResponseStatusException.class,() -> service.changeStatus(99L,change(FactoryStatus.ACTIVE,FactoryStatus.PENDING),"admin"));
        when(users.findByFactoryIdOrderByIdDesc(99L)).thenReturn(List.of(owner,User.builder().id(11L).build()));
        assertThrows(ResponseStatusException.class,() -> service.changeStatus(99L,change(FactoryStatus.ACTIVE,FactoryStatus.PENDING),"admin"));
        assertEquals(FactoryStatus.PENDING,factory.getFactoryStatus()); verify(history,never()).save(any());
    }
    @Test void staleProfileCannotOverwriteNewerChanges() {
        factory.setUpdatedAt(LocalDateTime.of(2026,11,30,10,0));
        var request = new AdminFactoryUpdateRequest("Tên mới","Địa chỉ mới","0900000000","Đại diện","123","Mô tả",0,null);
        assertThrows(ResponseStatusException.class,() -> service.update(99L,request));
        assertEquals("Xưởng kiểm thử",factory.getName()); verify(factories,never()).saveAndFlush(any());
    }
}
