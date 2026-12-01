package com.nhom10.tmdt.rest;

import com.nhom10.tmdt.config.GlobalExceptionHandler;
import com.nhom10.tmdt.dto.factory.FactoryBankAccountRequest;
import com.nhom10.tmdt.enums.*;
import com.nhom10.tmdt.model.*;
import com.nhom10.tmdt.repo.*;
import com.nhom10.tmdt.security.FactoryAccess;
import com.nhom10.tmdt.service.order.SettlementService;
import jakarta.persistence.*;
import org.junit.jupiter.api.*;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class FactoryBankAccountTest {
    private final UserRepository users = mock(UserRepository.class);
    private final FactoryRepository factories = mock(FactoryRepository.class);
    private final OrderRepository orders = mock(OrderRepository.class);
    private final SettlementPaymentRepository payments = mock(SettlementPaymentRepository.class);
    private final EntityManager entityManager = mock(EntityManager.class);
    private final SettlementService service = new SettlementService(factories, orders, payments, new FactoryAccess(users), entityManager);
    private final Factory factory = Factory.builder().id(1L).name("Xưởng kiểm thử").bankName("Old Bank")
            .accountNumber("00112233").accountHolder("OLD OWNER").build();
    private final User user = User.builder().email("owner@example.invalid").status(UserStatus.ACTIVE)
            .factory(factory).factoryRole(FactoryRole.OWNER).build();
    private MockMvc mvc;
    private static final String REQUEST = """
            {"bankName":"  Vietcombank  ","accountNumber":"000012345678",
             "accountHolder":"Trần Minh Thư","confirmed":true}
            """;

    @BeforeEach void authenticate() {
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(entityManager.find(Factory.class, 1L, LockModeType.PESSIMISTIC_WRITE)).thenReturn(factory);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user.getEmail(), null, List.of()));
        mvc = MockMvcBuilders.standaloneSetup(new SettlementController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    @Test void ownerUpdatesOnlyOwnFactoryAndKeepsLeadingZeros() throws Exception {
        mvc.perform(put("/manager/settlements/bank-account").contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.bankName").value("Vietcombank"))
                .andExpect(jsonPath("$.data.accountNumber").value("000012345678"))
                .andExpect(jsonPath("$.data.accountHolder").value("TRAN MINH THU"));
        assertEquals("000012345678", factory.getAccountNumber());
        verify(entityManager).find(Factory.class, 1L, LockModeType.PESSIMISTIC_WRITE);
        verifyNoInteractions(payments, orders, factories);
    }
    @Test void staffCannotChangeBeneficiaryEvenByCallingApiDirectly() throws Exception {
        user.setFactoryRole(FactoryRole.STAFF);
        mvc.perform(put("/manager/settlements/bank-account").contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isForbidden());
        assertEquals("00112233", factory.getAccountNumber());
        verifyNoInteractions(entityManager, payments);
    }
    @Test void inactiveOwnerCannotChangeBeneficiary() throws Exception {
        user.setStatus(UserStatus.INACTIVE);
        mvc.perform(put("/manager/settlements/bank-account").contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isForbidden());
        verifyNoInteractions(entityManager);
    }
    @Test void validatesInputAndRequiresExplicitConfirmation() throws Exception {
        for (String invalid : List.of(
                REQUEST.replace("000012345678", "123abc"), REQUEST.replace("000012345678", "123"),
                REQUEST.replace("Vietcombank", ""), REQUEST.replace("Trần Minh Thư", "12345"),
                REQUEST.replace("true", "false"), REQUEST.replace("true", "null"))) {
            mvc.perform(put("/manager/settlements/bank-account").contentType(MediaType.APPLICATION_JSON).content(invalid))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(entityManager, payments);
    }
    @Test void historicalReceiptsKeepTheirOriginalBeneficiary() {
        var receipt = SettlementPayment.builder().id(7L).factory(factory).bankName("Old Bank")
                .accountNumber("00112233").accountHolder("OLD OWNER").build();
        when(payments.findByFactoryIdOrderByIdDesc(1L)).thenReturn(List.of(receipt));
        service.updateBankAccount(new FactoryBankAccountRequest("New Bank", "00998877", "NEW OWNER", true));
        var history = service.history(1L).getFirst();
        assertEquals("Old Bank", history.get("bankName"));
        assertEquals("00112233", history.get("accountNumber"));
        assertEquals("OLD OWNER", history.get("accountHolder"));
        verify(payments, never()).saveAndFlush(any());
    }
    @Test void summaryAdvertisesEditPermissionAndActualBank() {
        assertEquals(true, service.currentSummary().get("canEditBankAccount"));
        user.setFactoryRole(FactoryRole.STAFF);
        assertEquals(false, service.currentSummary().get("canEditBankAccount"));
        assertEquals("Old Bank", service.summary(factory, null).get("bankName"));
    }
}
