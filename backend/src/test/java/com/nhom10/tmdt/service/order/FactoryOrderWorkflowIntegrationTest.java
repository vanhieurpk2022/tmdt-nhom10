package com.nhom10.tmdt.service.order;

import com.nhom10.tmdt.dto.admin.UpdateOrderStatusRequest;
import com.nhom10.tmdt.dto.order.OrderResponse;
import com.nhom10.tmdt.enums.*;
import com.nhom10.tmdt.model.*;
import com.nhom10.tmdt.service.factory.FactoryOrderService;
import db.migration.V16__SplitPendingLegacyFactoryOrders;
import org.flywaydb.core.api.migration.Context;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named = "OILIA_TEST_DATABASE_URL", matches = "jdbc:mysql://localhost:3306/oilia_multi_[0-9a-f]{10}.*")
class FactoryOrderWorkflowIntegrationTest extends MultiFactoryCheckoutIntegrationTest {
    @Autowired FactoryOrderService factoryOrders;

    UserDetails actor(Long factoryId) {
        String email = tx(() -> {
            String tag = UUID.randomUUID().toString();
            User user = User.builder().email(tag + "@factory.test").username(tag).fullname("Factory test")
                .password("test-only").factory(entityManager.find(Factory.class,factoryId)).build();
            entityManager.persist(user); return user.getEmail();
        });
        return org.springframework.security.core.userdetails.User.withUsername(email).password("test-only").roles("FACTORY").build();
    }
    UpdateOrderStatusRequest status(OrderStatus status) { return UpdateOrderStatusRequest.builder().status(status).build(); }
    OrderResponse child(List<OrderResponse> children, long factoryId) {
        return children.stream().filter(order -> order.factoryId() == factoryId).findFirst().orElseThrow();
    }
    OrderStatus storedStatus(Long id) { return tx(() -> entityManager.find(Order.class,id).getStatus()); }
    void denied(Runnable action) {
        assertEquals(403,assertThrows(ResponseStatusException.class,action::run).getStatusCode().value());
    }

    @Test void factoriesSeeAndApproveOnlyTheirOwnChild() {
        var fixture = fixture();
        var first = orders.createOrderFromCart(fixture.email(),fixture.request(null),UUID.randomUUID().toString());
        var children = orders.getCheckout(fixture.email(),first.checkoutGroupId()).orders();
        var a = child(children,1L); var b = child(children,2L);
        var factoryA = actor(1L); var factoryB = actor(2L);
        var visibleA = factoryOrders.getOrders(factoryA,0,1000,null,null,null,null).getContent();
        var visibleB = factoryOrders.getOrders(factoryB,0,1000,null,null,null,null).getContent();
        assertTrue(visibleA.stream().anyMatch(row -> row.getId().equals(a.id())));
        assertFalse(visibleA.stream().anyMatch(row -> row.getId().equals(b.id())));
        assertTrue(visibleB.stream().anyMatch(row -> row.getId().equals(b.id())));
        assertFalse(visibleB.stream().anyMatch(row -> row.getId().equals(a.id())));
        assertNotNull(factoryOrders.getOrderDetail(factoryA,a.id()));
        denied(() -> factoryOrders.getOrderDetail(factoryA,b.id()));
        denied(() -> factoryOrders.updateOrderStatus(factoryA,b.id(),status(OrderStatus.CONFIRMED)));
        denied(() -> factoryOrders.deleteOrder(factoryA,b.id()));
        denied(() -> factoryOrders.updateOrderStatus(factoryB,a.id(),status(OrderStatus.CONFIRMED)));
        factoryOrders.updateOrderStatus(factoryA,a.id(),status(OrderStatus.CONFIRMED));
        assertEquals(OrderStatus.CONFIRMED,storedStatus(a.id()));
        assertEquals(OrderStatus.PENDING,storedStatus(b.id()));
        factoryOrders.updateOrderStatus(factoryB,b.id(),status(OrderStatus.CONFIRMED));
        assertEquals(OrderStatus.CONFIRMED,storedStatus(b.id()));
        for (int i=0;i<2;i++) assertEquals(fixture.stocks().get(i)-1,stock(fixture.variantIds().get(i)));
    }

    @Test void cannotSkipStepsOrCancelAfterShippingAndSiblingRemainsPending() {
        var fixture = fixture();
        var first = orders.createOrderFromCart(fixture.email(),fixture.request(null),UUID.randomUUID().toString());
        var children = orders.getCheckout(fixture.email(),first.checkoutGroupId()).orders();
        var a = child(children,1L); var b = child(children,2L); var factory = actor(1L);
        assertEquals(409,assertThrows(ResponseStatusException.class,() -> factoryOrders.updateOrderStatus(factory,a.id(),status(OrderStatus.DELIVERED))).getStatusCode().value());
        assertEquals(PaymentStatus.PENDING,orders.getOrder(fixture.email(),a.id()).paymentStatus());
        for (var step : List.of(OrderStatus.CONFIRMED,OrderStatus.PROCESSING,OrderStatus.SHIPPED)) {
            factoryOrders.updateOrderStatus(factory,a.id(),status(step));
        }
        assertThrows(ResponseStatusException.class,() -> factoryOrders.deleteOrder(factory,a.id()));
        factoryOrders.updateOrderStatus(factory,a.id(),status(OrderStatus.DELIVERING));
        factoryOrders.updateOrderStatus(factory,a.id(),status(OrderStatus.DELIVERED));
        assertEquals(PaymentStatus.PAID,orders.getOrder(fixture.email(),a.id()).paymentStatus());
        assertEquals(OrderStatus.PENDING,storedStatus(b.id()));
        for (int i=0;i<2;i++) assertEquals(fixture.stocks().get(i)-1,stock(fixture.variantIds().get(i)));
    }

    @Test void unpaidVnPayCannotBeApprovedAndFactoryCancellationRefundsOnlyItsShare() {
        var fixture = fixture();
        var payment = payments.checkout(fixture.email(),fixture.vnpay(),UUID.randomUUID().toString(),"127.0.0.1");
        var a = child(payment.checkout().orders(),1L); var b = child(payment.checkout().orders(),2L); var factory = actor(1L);
        assertEquals(409,assertThrows(ResponseStatusException.class,() -> factoryOrders.updateOrderStatus(factory,a.id(),status(OrderStatus.CONFIRMED))).getStatusCode().value());
        payments.apply(callback(payment,"00","00"));
        factoryOrders.updateOrderStatus(factory,a.id(),status(OrderStatus.CONFIRMED));
        factoryOrders.deleteOrder(factory,a.id());
        assertEquals(OrderStatus.CANCELLED,storedStatus(a.id()));
        assertEquals(PaymentStatus.REFUND_PENDING,orders.getOrder(fixture.email(),a.id()).paymentStatus());
        assertEquals((long)a.totalPrice(),refunds.list(a.id(),null,0).getFirst().amountVnd());
        assertEquals(OrderStatus.PENDING,storedStatus(b.id()));
        assertEquals(PaymentStatus.PAID,orders.getOrder(fixture.email(),b.id()).paymentStatus());
        assertEquals(fixture.stocks().getFirst(),stock(fixture.variantIds().getFirst()));
        assertEquals(fixture.stocks().getLast()-1,stock(fixture.variantIds().getLast()));
    }

    long legacyOrder(Fixture fixture, Voucher voucher) {
        return tx(() -> {
            var items = fixture.cartIds().stream().map(id -> entityManager.find(CartItem.class,id)).toList();
            var reserved = inventory.reserve(items);
            double subtotal = items.stream().mapToDouble(item -> item.getProductMil().getPrice() * item.getQuantity()).sum();
            var legacy = Order.builder().user(entityManager.find(User.class,fixture.userId())).status(OrderStatus.PENDING)
                .paymentMethod(PaymentMethod.COD).paymentStatus(PaymentStatus.PENDING).subtotalPrice(subtotal)
                .shippingFee(10001.0).discountAmount(voucher == null ? 0.0 : 10001.0)
                .totalPrice(subtotal + (voucher == null ? 10001 : 0)).payableAmountVnd((long)subtotal + (voucher == null ? 10001 : 0))
                .checkoutKey(UUID.randomUUID().toString()).appliedVoucher(voucher).build();
            reserved.variants().forEach(allocation -> allocation.setOrder(legacy));
            reserved.mixing().forEach(allocation -> allocation.setOrder(legacy));
            legacy.setInventoryAllocations(reserved.variants()); legacy.setMixingInventoryAllocations(reserved.mixing());
            entityManager.persist(legacy);
            for (var item : items) entityManager.persist(OrderItem.builder().order(legacy).product(item.getProduct())
                .productMil(item.getProductMil()).quantity(item.getQuantity()).unitPrice(item.getProductMil().getPrice()).build());
            if (voucher != null) entityManager.find(Voucher.class,voucher.getId()).setUsedCount(1);
            entityManager.flush(); return legacy.getId();
        });
    }
    void migrateLegacyOrders() {
        tx(() -> {
            entityManager.flush();
            entityManager.unwrap(org.hibernate.Session.class).doWork(connection -> {
                Context context = mock(Context.class); when(context.getConnection()).thenReturn(connection);
                try { new V16__SplitPendingLegacyFactoryOrders().migrate(context); }
                catch (Exception ex) { throw new java.sql.SQLException("Legacy migration test",ex); }
            });
            entityManager.clear(); return null;
        });
    }

    @Test void legacySplitPreservesMoneyInventoryAndCheckoutRecoveryAndRunsOnlyOnce() {
        var fixture = fixture(); var voucher = voucher(false); long id = legacyOrder(fixture,voucher);
        var before = orders.getOrder(fixture.email(),id);
        String key = tx(() -> entityManager.find(Order.class,id).getCheckoutKey());
        migrateLegacyOrders();
        var migrated = orders.recoverCheckout(fixture.email(),key);
        var group = orders.getCheckout(fixture.email(),migrated.checkoutGroupId());
        assertEquals(id,migrated.id()); assertEquals(2,group.orders().size());
        assertEquals((long)before.totalPrice(),group.totalPrice());
        assertEquals(group.totalPrice(),group.orders().stream().mapToLong(order -> (long)order.totalPrice()).sum());
        assertEquals(10001,group.orders().stream().mapToLong(order -> (long)order.shippingFee()).sum());
        assertEquals(10001,group.orders().stream().mapToLong(order -> (long)order.discountAmount()).sum());
        assertEquals(1,tx(() -> entityManager.find(Voucher.class,voucher.getId()).getUsedCount()));
        migrateLegacyOrders();
        assertEquals(group.id(),orders.getOrder(fixture.email(),id).checkoutGroupId());
        assertEquals(2,orderRows.countByUserId(fixture.userId()));
        for (int i=0;i<2;i++) assertEquals(fixture.stocks().get(i)-1,stock(fixture.variantIds().get(i)));
        var a = child(group.orders(),1L); var b = child(group.orders(),2L);
        denied(() -> factoryOrders.getOrderDetail(actor(1L),b.id()));
        factoryOrders.deleteOrder(actor(1L),a.id());
        assertEquals(fixture.stocks().getFirst(),stock(fixture.variantIds().getFirst()));
        assertEquals(fixture.stocks().getLast()-1,stock(fixture.variantIds().getLast()));
        assertEquals(OrderStatus.PENDING,storedStatus(b.id()));
        factoryOrders.updateOrderStatus(actor(2L),b.id(),status(OrderStatus.CONFIRMED));
    }

    @Test void legacyMigrationLeavesPaidAndCompletedOrdersUntouched() {
        var paidFixture = fixture(); long paid = legacyOrder(paidFixture,null);
        var completedFixture = fixture(); long completed = legacyOrder(completedFixture,null);
        tx(() -> {
            entityManager.find(Order.class,paid).setPaymentStatus(PaymentStatus.PAID);
            var delivered = entityManager.find(Order.class,completed);
            delivered.setStatus(OrderStatus.DELIVERED); delivered.setPaymentStatus(PaymentStatus.PAID);
            return null;
        });
        migrateLegacyOrders();
        assertNull(orders.getOrder(paidFixture.email(),paid).checkoutGroupId());
        assertNull(orders.getOrder(completedFixture.email(),completed).checkoutGroupId());
        assertEquals(2,orders.getOrder(paidFixture.email(),paid).items().size());
        assertEquals(OrderStatus.DELIVERED,storedStatus(completed));
    }
}
