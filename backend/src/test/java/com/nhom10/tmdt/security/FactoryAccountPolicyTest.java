package com.nhom10.tmdt.security;

import com.nhom10.tmdt.enums.*;
import com.nhom10.tmdt.model.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class FactoryAccountPolicyTest {
    User account(FactoryStatus status, String role) {
        return User.builder().factory(Factory.builder().factoryStatus(status).build())
                .roles(Set.of(Role.builder().name(role).build())).build();
    }

    @ParameterizedTest @EnumSource(value = FactoryStatus.class, names = {"SUSPENDED", "CLOSED", "PENDING", "REJECTED"})
    void factoryRolesCannotLoginWhenWorkspaceIsBlocked(FactoryStatus status) {
        for (String role : new String[]{"FACTORY", "STAFF"}) {
            assertThrows(FactoryAccountBlockedException.class, () -> FactoryAccountPolicy.requireLoginAllowed(account(status, role)));
        }
    }

    @ParameterizedTest @EnumSource(value = FactoryStatus.class, names = {"ACTIVE", "INACTIVE", "MAINTENANCE"})
    void temporaryPauseDoesNotLockAccounts(FactoryStatus status) {
        assertDoesNotThrow(() -> FactoryAccountPolicy.requireLoginAllowed(account(status, "FACTORY")));
    }

    @Test void membershipAlsoBlocksAccountsWithoutLegacyGlobalRoles() {
        var user = account(FactoryStatus.SUSPENDED, "USER");
        user.setFactoryRole(FactoryRole.STAFF);
        assertThrows(FactoryAccountBlockedException.class, () -> FactoryAccountPolicy.requireLoginAllowed(user));
    }

    @Test void customersAwaitingApprovalAndAdministratorsAreNotLockedOut() {
        assertDoesNotThrow(() -> FactoryAccountPolicy.requireLoginAllowed(account(FactoryStatus.PENDING, "USER")));
        var admin = account(FactoryStatus.SUSPENDED, "ADMIN"); admin.setFactoryRole(FactoryRole.OWNER);
        assertDoesNotThrow(() -> FactoryAccountPolicy.requireLoginAllowed(admin));
        assertDoesNotThrow(() -> FactoryAccountPolicy.requireLoginAllowed(User.builder().build()));
    }
}
