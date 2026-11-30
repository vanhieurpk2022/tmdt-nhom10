package com.nhom10.tmdt.service.order;

import com.nhom10.tmdt.dto.order.*;
import com.nhom10.tmdt.enums.*;
import com.nhom10.tmdt.model.*;
import com.nhom10.tmdt.repo.*;
import com.nhom10.tmdt.service.imp.OrderService;
import com.nhom10.tmdt.service.payment.*;
import com.nhom10.tmdt.service.shipping.ShippingFeeService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Supplier;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = {
    "spring.datasource.url=${OILIA_TEST_DATABASE_URL}", "spring.datasource.username=oilia", "spring.datasource.password=123456",
    "spring.jpa.show-sql=false", "logging.level.root=ERROR", "logging.level.org.hibernate.SQL=OFF", "debug=false",
    "vnpay.enabled=false", "vnpay.tmn-code=MFTEST01", "jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
    "cloudinary.cloud-name=test", "cloudinary.api-key=test", "cloudinary.api-secret=test",
    "spring.mail.username=test@checkout.test", "spring.mail.password=test", "logging.level.com.nhom10.tmdt=ERROR"
})
@EnabledIfEnvironmentVariable(named = "OILIA_TEST_DATABASE_URL", matches = "jdbc:mysql://localhost:3306/oilia_multi_[0-9a-f]{10}.*")
class MultiFactoryCheckoutIntegrationTest {
    @Autowired OrderService orders;
    @Autowired CheckoutPricing pricing;
    @Autowired OrderCancellationService cancellations;
    @Autowired OrderRepository orderRows;
    @Autowired EntityManager entityManager;
    @Autowired PlatformTransactionManager transactions;
    @Autowired VnPayPaymentService payments;
    @Autowired PaymentAttemptRepository attempts;
    @Autowired PaymentAllocationRepository allocations;
    @Autowired RefundService refunds;
    @Autowired PaymentEventRepository events;
    @MockitoBean VnPayGatewayProvider gateways;
    @MockitoBean ShippingFeeService shipping;
    @MockitoBean PaymentJobs jobs;
    @MockitoSpyBean InventoryReservationService inventory;
    @MockitoSpyBean java.time.Clock clock;

    record Fixture(String email, Long userId, Long addressId, List<Long> cartIds, List<Long> variantIds, List<Integer> stocks) {
        CreateOrderRequest request(String voucher) { return new CreateOrderRequest(addressId, cartIds, PaymentMethod.COD, null, null, voucher); }
        CreateOrderRequest vnpay() { return new CreateOrderRequest(addressId, cartIds, PaymentMethod.VNPAY, null, null, null); }
    }
    <T> T tx(Supplier<T> action) { return new TransactionTemplate(transactions).execute(status -> action.get()); }

    @BeforeEach void mockShipping() {
        reset(inventory, clock);
        when(gateways.gateway()).thenReturn(new VnPayGateway("MFTEST01", "test-secret",
            java.net.URI.create("https://sandbox.vnpayment.vn/paymentv2/vpcpay.html"),
            java.net.URI.create("http://localhost:8080/payments/vnpay/return"), java.time.Clock.systemUTC()));
        when(shipping.calculateFee(any(), anyList(), anyDouble())).thenAnswer(call -> {
            List<CartItem> items = call.getArgument(1);
            return items.getFirst().getProduct().getFactory().getId() == 1L ? 10000 : 20000;
        });
    }
    Fixture fixture() {
        return tx(() -> {
            String tag = UUID.randomUUID().toString();
            User user = User.builder().email(tag + "@checkout.test").username(tag).fullname("Checkout test").password("test-only").build();
            entityManager.persist(user);
            Address address = Address.builder().user(user).recipentName("Checkout test").phoneNumber("0900000000")
                .street("1 Test").ward("Test").district("Test").city("Test").build();
            entityManager.persist(address);
            Cart cart = Cart.builder().user(user).build(); entityManager.persist(cart);
            List<Long> ids = new ArrayList<>(), variants = new ArrayList<>(); List<Integer> stocks = new ArrayList<>();
            for (Long productId : List.of(1L, 46L)) {
                Product product = entityManager.find(Product.class, productId);
                ProductMil variant = product.getProductMils().stream().filter(ProductMil::isActive)
                    .filter(item -> item.getStockQuantity() > 5).findFirst().orElseThrow();
                CartItem item = CartItem.builder().cart(cart).product(product).productMil(variant).quantity(1).build();
                entityManager.persist(item); ids.add(item.getId()); variants.add(variant.getId()); stocks.add(variant.getStockQuantity());
            }
            entityManager.flush();
            return new Fixture(user.getEmail(), user.getId(), address.getId(), ids, variants, stocks);
        });
    }
    Voucher voucher(boolean factoryOnly) {
        return tx(() -> {
            Voucher voucher = Voucher.builder().code("MF" + UUID.randomUUID().toString().substring(0,8)).discountType("FIXED")
                .discountValue(10001.0).usageLimit(10).status(VoucherStatus.ACTIVE)
                .startDate(LocalDateTime.now().minusDays(1)).endDate(LocalDateTime.now().plusDays(1))
                .factory(factoryOnly ? entityManager.find(Factory.class,1L) : null).build();
            entityManager.persist(voucher); entityManager.flush(); return voucher;
        });
    }
    int stock(Long id) { return tx(() -> entityManager.find(ProductMil.class,id).getStockQuantity()); }

    @Test void createsOneOrderPerFactoryAndRecoversWithoutDuplicating() {
        Fixture fixture = fixture(); String key = UUID.randomUUID().toString();
        var quote = pricing.preview(fixture.email(),fixture.request(null));
        assertEquals(2,quote.factories().size()); assertEquals(30000,quote.shippingFee());
        var first = orders.createOrderFromCart(fixture.email(),fixture.request(null),key);
        var group = orders.getCheckout(fixture.email(),first.checkoutGroupId());
        assertEquals(2,group.orders().size());
        assertEquals(quote.totalPrice(),group.totalPrice());
        assertEquals(group.totalPrice(),group.orders().stream().mapToLong(order -> (long)order.totalPrice()).sum());
        assertEquals(2,group.orders().stream().map(OrderResponse::factoryId).distinct().count());
        assertEquals(first.id(),orders.createOrderFromCart(fixture.email(),fixture.request(null),key).id());
        assertEquals(first.id(),orders.recoverCheckout(fixture.email(),key).id());
        assertEquals(2,orderRows.countByUserId(fixture.userId()));
        for(int i=0;i<2;i++) assertEquals(fixture.stocks().get(i)-1,stock(fixture.variantIds().get(i)));
        assertThrows(ResponseStatusException.class, () -> orders.getCheckout("another@checkout.test",group.id()));
    }
    @Test void rollsBackAllOrdersAndInventoryWhenSecondFactoryFails() {
        Fixture fixture = fixture(); Voucher voucher = voucher(false);
        tx(() -> {
            doThrow(new IllegalStateException("second factory failure")).when(inventory).reserve(argThat(items ->
                items != null && !items.isEmpty() && items.getFirst().getProduct().getFactory().getId() != 1L));
            return null;
        });
        assertThrows(IllegalStateException.class, () -> orders.createOrderFromCart(fixture.email(),fixture.request(voucher.getCode()),UUID.randomUUID().toString()));
        assertEquals(0,orderRows.countByUserId(fixture.userId()));
        for(int i=0;i<2;i++) assertEquals(fixture.stocks().get(i),stock(fixture.variantIds().get(i)));
        assertEquals(0,tx(() -> entityManager.find(Voucher.class,voucher.getId()).getUsedCount()));
    }
    @Test void allocatesPlatformVoucherExactlyAndReleasesUsageOnce() {
        Fixture fixture = fixture(); Voucher voucher = voucher(false);
        var first = orders.createOrderFromCart(fixture.email(),fixture.request(voucher.getCode()),UUID.randomUUID().toString());
        var group = orders.getCheckout(fixture.email(),first.checkoutGroupId());
        assertEquals(10001,group.orders().stream().mapToLong(order -> (long)order.discountAmount()).sum());
        assertEquals(1,tx(() -> entityManager.find(Voucher.class,voucher.getId()).getUsedCount()));
        var request = new CancelOrderRequest(CancelReason.CUSTOMER_CHANGED_MIND,null,null);
        cancellations.cancel(fixture.email(),group.orders().getFirst().id(),request);
        assertEquals(1,tx(() -> entityManager.find(Voucher.class,voucher.getId()).getUsedCount()));
        cancellations.cancel(fixture.email(),group.orders().getLast().id(),request);
        cancellations.cancel(fixture.email(),group.orders().getLast().id(),request);
        assertEquals(0,tx(() -> entityManager.find(Voucher.class,voucher.getId()).getUsedCount()));
        for(int i=0;i<2;i++) assertEquals(fixture.stocks().get(i),stock(fixture.variantIds().get(i)));
    }
    @Test void factoryVoucherOnlyDiscountsItsOwnOrder() {
        Fixture fixture = fixture(); Voucher voucher = voucher(true);
        var quote = pricing.preview(fixture.email(),fixture.request(voucher.getCode()));
        assertEquals(10001,quote.factories().stream().filter(part -> part.factoryId()==1L).findFirst().orElseThrow().discountAmount());
        assertEquals(0,quote.factories().stream().filter(part -> part.factoryId()!=1L).findFirst().orElseThrow().discountAmount());
    }
    VnPayGateway.Callback callback(PaymentResponse response, String code, String status) {
        return new VnPayGateway.Callback(response.txnRef(), "MFTEST01", response.checkout() == null
            ? (long) response.order().totalPrice() : response.checkout().totalPrice(), code, status,
            Long.toString(System.nanoTime() % 1_000_000_000_000_000L), "NCB", "20261130100000");
    }
    @Test void capturesGroupOnceAndKeepsOneAllocationPerFactory() {
        Fixture fixture = fixture(); String key = UUID.randomUUID().toString();
        var response = payments.checkout(fixture.email(),fixture.vnpay(),key,"127.0.0.1");
        assertEquals(2,response.checkout().orders().size());
        assertTrue(response.paymentUrl().contains("vnp_Amount=" + response.checkout().totalPrice() * 100));
        assertEquals(response.txnRef(),payments.checkout(fixture.email(),fixture.vnpay(),key,"127.0.0.1").txnRef());
        var callback = callback(response,"00","00");
        assertEquals("00",payments.apply(callback)); assertEquals("02",payments.apply(callback));
        var group = orders.getCheckout(fixture.email(),response.checkout().id());
        assertTrue(group.orders().stream().allMatch(order -> order.paymentStatus()==PaymentStatus.PAID && order.status()==OrderStatus.PENDING));
        var attempt = attempts.findByTxnRef(response.txnRef()).orElseThrow();
        assertEquals(group.totalPrice(),allocations.findByAttemptIdOrderByOrderIdAsc(attempt.getId()).stream().mapToLong(PaymentAllocation::getAmountVnd).sum());
        assertEquals(1,attempts.findByCheckoutGroupIdOrderByIdDesc(group.id()).size());
        assertEquals(PaymentStatus.PAID,payments.status(fixture.email(),group.orders().getLast().id(),null).paymentStatus());
        for(int i=0;i<2;i++) assertEquals(fixture.stocks().get(i)-1,stock(fixture.variantIds().get(i)));
        assertThrows(ResponseStatusException.class, () -> payments.status("another@checkout.test",null,response.txnRef()));
    }
    @Test void failedGroupPaymentCanRetryFromEitherChildWithoutDuplicateAttempt() {
        Fixture fixture = fixture();
        var response = payments.checkout(fixture.email(),fixture.vnpay(),UUID.randomUUID().toString(),"127.0.0.1");
        assertEquals("00",payments.apply(callback(response,"24","02")));
        assertEquals(PaymentStatus.FAILED,payments.status(fixture.email(),null,response.txnRef()).paymentStatus());
        String key = UUID.randomUUID().toString();
        var retry = payments.retry(fixture.email(),response.checkout().orders().getLast().id(),key,"127.0.0.1");
        assertNotEquals(response.txnRef(),retry.txnRef());
        assertEquals(retry.txnRef(),payments.retry(fixture.email(),response.order().id(),key,"127.0.0.1").txnRef());
        assertEquals("00",payments.apply(callback(retry,"00","00")));
        assertEquals(2,attempts.findByCheckoutGroupIdOrderByIdDesc(response.checkout().id()).size());
    }
    @Test void mismatchedAmountDoesNotPayOrdersAndUnknownResultBlocksRetry() {
        Fixture fixture = fixture();
        var response = payments.checkout(fixture.email(),fixture.vnpay(),UUID.randomUUID().toString(),"127.0.0.1");
        var valid = callback(response,"00","00");
        assertEquals("04",payments.apply(new VnPayGateway.Callback(valid.txnRef(),valid.merchantCode(),valid.amountVnd()+1,
            "00","00",valid.transactionNo(),valid.bankCode(),valid.payDate())));
        assertTrue(orders.getCheckout(fixture.email(),response.checkout().id()).orders().stream().allMatch(order -> order.status()==OrderStatus.PENDING_PAYMENT));
        assertEquals("00",payments.apply(callback(response,"99","99")));
        assertFalse(payments.status(fixture.email(),null,response.txnRef()).canRetry());
        assertThrows(ResponseStatusException.class, () -> payments.retry(fixture.email(),response.order().id(),UUID.randomUUID().toString(),"127.0.0.1"));
    }
    @Test void singleFactoryPaymentKeepsLegacyResponseAndRetryBehavior() {
        Fixture fixture = fixture();
        var request = new CreateOrderRequest(fixture.addressId(),List.of(fixture.cartIds().getFirst()),PaymentMethod.VNPAY,null,null,null);
        var response = payments.checkout(fixture.email(),request,UUID.randomUUID().toString(),"127.0.0.1");
        assertNull(response.checkout()); assertNull(response.order().checkoutGroupId());
        assertEquals("00",payments.apply(callback(response,"00","00")));
        assertEquals(PaymentStatus.PAID,payments.status(fixture.email(),null,response.txnRef()).paymentStatus());
        cancellations.cancel(fixture.email(),response.order().id(),paidCancellation());
        var refund = refunds.list(response.order().id(),null,0).getFirst();
        assertEquals((long)response.order().totalPrice(),refund.amountVnd());
        refunds.approve(refund.id(),"admin@checkout.test"); refunds.complete(refund.id(),true,null,"admin@checkout.test");
        assertEquals(PaymentStatus.REFUNDED,payments.status(fixture.email(),null,response.txnRef()).paymentStatus());
    }
    CancelOrderRequest paidCancellation() {
        return new CancelOrderRequest(CancelReason.CUSTOMER_CHANGED_MIND,null,
            new RefundBankAccount("NCB","1234567890","CHECKOUT TEST",true));
    }
    @Test void cancellingPaidChildRefundsOnlyItsAllocationAndPreservesOtherFactory() {
        Fixture fixture = fixture(); Voucher voucher = voucher(false);
        var request = new CreateOrderRequest(fixture.addressId(),fixture.cartIds(),PaymentMethod.VNPAY,null,null,voucher.getCode());
        var response = payments.checkout(fixture.email(),request,UUID.randomUUID().toString(),"127.0.0.1");
        payments.apply(callback(response,"00","00"));
        var child = response.checkout().orders().getLast();
        assertThrows(ResponseStatusException.class, () -> cancellations.cancel(fixture.email(),child.id(),new CancelOrderRequest(CancelReason.CUSTOMER_CHANGED_MIND,null,null)));
        cancellations.cancel(fixture.email(),child.id(),paidCancellation());
        cancellations.cancel(fixture.email(),child.id(),paidCancellation());
        var history = refunds.list(child.id(),null,0);
        assertEquals(1,history.size()); assertEquals((long)child.totalPrice(),history.getFirst().amountVnd());
        assertEquals("1234567890",history.getFirst().refundAccount().accountNumber());
        Long id = history.getFirst().id(); refunds.approve(id,"admin@checkout.test");
        refunds.complete(id,false,"Transfer failed","admin@checkout.test");
        refunds.approve(id,"admin@checkout.test"); refunds.complete(id,true,null,"admin@checkout.test");
        refunds.complete(id,true,null,"admin@checkout.test");
        var group = orders.getCheckout(fixture.email(),response.checkout().id());
        assertEquals(PaymentStatus.PAID,group.orders().getFirst().paymentStatus());
        assertEquals(PaymentStatus.REFUNDED,group.orders().getLast().paymentStatus());
        assertEquals(fixture.stocks().getLast(),stock(fixture.variantIds().getLast()));
        assertEquals(fixture.stocks().getFirst()-1,stock(fixture.variantIds().getFirst()));
    }
    @Test void lateGroupCaptureRefundsCancelledChildAndPaysRemainingChild() {
        Fixture fixture = fixture();
        var response = payments.checkout(fixture.email(),fixture.vnpay(),UUID.randomUUID().toString(),"127.0.0.1");
        var cancelled = response.checkout().orders().getFirst();
        cancellations.cancel(fixture.email(),cancelled.id(),new CancelOrderRequest(CancelReason.CUSTOMER_CHANGED_MIND,null,null));
        assertEquals("00",payments.apply(callback(response,"00","00")));
        assertEquals((long)cancelled.totalPrice(),refunds.list(cancelled.id(),null,0).getFirst().amountVnd());
        var group = orders.getCheckout(fixture.email(),response.checkout().id());
        assertEquals(OrderStatus.CANCELLED,group.orders().getFirst().status());
        assertEquals(PaymentStatus.REFUND_PENDING,group.orders().getFirst().paymentStatus());
        assertEquals(PaymentStatus.PAID,group.orders().getLast().paymentStatus());
    }
    @Test void retryExcludesCancelledChildAndLateOldPaymentCannotDoubleFulfil() {
        Fixture fixture = fixture();
        var response = payments.checkout(fixture.email(),fixture.vnpay(),UUID.randomUUID().toString(),"127.0.0.1");
        var cancelled = response.checkout().orders().getFirst(); var active = response.checkout().orders().getLast();
        cancellations.cancel(fixture.email(),cancelled.id(),new CancelOrderRequest(CancelReason.CUSTOMER_CHANGED_MIND,null,null));
        var retry = payments.retry(fixture.email(),active.id(),UUID.randomUUID().toString(),"127.0.0.1");
        var retryAttempt = attempts.findByTxnRef(retry.txnRef()).orElseThrow();
        assertEquals((long)active.totalPrice(),retryAttempt.getAmountVnd());
        assertEquals(1,allocations.findByAttemptIdOrderByOrderIdAsc(retryAttempt.getId()).size());
        var paid = callback(retry,"00","00");
        payments.apply(new VnPayGateway.Callback(paid.txnRef(),paid.merchantCode(),retryAttempt.getAmountVnd(),
            paid.responseCode(),paid.transactionStatus(),paid.transactionNo(),paid.bankCode(),paid.payDate()));
        payments.apply(callback(response,"00","00"));
        assertEquals((long)active.totalPrice(),refunds.list(active.id(),null,0).getFirst().amountVnd());
        assertEquals(response.checkout().totalPrice(),refunds.list(active.id(),null,0).getFirst().amountVnd()+refunds.list(cancelled.id(),null,0).getFirst().amountVnd());
        var firstRefund = refunds.list(cancelled.id(),null,0).getFirst();
        refunds.approve(firstRefund.id(),"admin@checkout.test"); refunds.complete(firstRefund.id(),true,null,"admin@checkout.test");
        assertTrue(events.findByAttemptIdAndStatusOrderByIdAsc(attempts.findByTxnRef(response.txnRef()).orElseThrow().getId(),"OPEN")
            .stream().anyMatch(event -> event.getOrderId().equals(active.id()) && event.getType().equals("OVERPAYMENT")));
        assertEquals(PaymentStatus.PAID,orders.getCheckout(fixture.email(),response.checkout().id()).orders().getLast().paymentStatus());
    }
    @Test void concurrentDuplicateCallbacksAndCancellationSerializeWithoutDoubleRefund() throws Exception {
        Fixture fixture = fixture();
        var response = payments.checkout(fixture.email(),fixture.vnpay(),UUID.randomUUID().toString(),"127.0.0.1");
        var callback = callback(response,"00","00");
        var child = response.checkout().orders().getLast();
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(3)) {
            var start = new java.util.concurrent.CountDownLatch(1);
            var first = pool.submit(() -> { start.await(); return payments.apply(callback); });
            var second = pool.submit(() -> { start.await(); return payments.apply(callback); });
            var cancel = pool.submit(() -> { start.await(); return cancellations.cancel(fixture.email(),child.id(),paidCancellation()); });
            start.countDown(); first.get(20,java.util.concurrent.TimeUnit.SECONDS); second.get(20,java.util.concurrent.TimeUnit.SECONDS); cancel.get(20,java.util.concurrent.TimeUnit.SECONDS);
        }
        assertEquals(1,refunds.list(child.id(),null,0).size());
        assertEquals((long)child.totalPrice(),refunds.list(child.id(),null,0).getFirst().amountVnd());
        assertEquals(fixture.stocks().getLast(),stock(fixture.variantIds().getLast()));
        assertEquals(PaymentStatus.PAID,orders.getCheckout(fixture.email(),response.checkout().id()).orders().getFirst().paymentStatus());
    }
    @Test void expiredGroupReleasesEachStockOnceButUnknownPaymentKeepsReservations() {
        for(boolean unknown : List.of(false,true)) {
            Fixture fixture = fixture();
            var response = payments.checkout(fixture.email(),fixture.vnpay(),UUID.randomUUID().toString(),"127.0.0.1");
            if(unknown) payments.apply(callback(response,"99","99"));
            var expiredAt = clock.instant().plusSeconds(1900);
            doReturn(expiredAt).when(clock).instant();
            for(var child : response.checkout().orders()) { payments.expireOrder(child.id()); payments.expireOrder(child.id()); }
            var group = orders.getCheckout(fixture.email(),response.checkout().id());
            assertTrue(group.orders().stream().allMatch(order -> order.status()==(unknown?OrderStatus.PENDING_PAYMENT:OrderStatus.CANCELLED)));
            for(int i=0;i<2;i++) assertEquals(fixture.stocks().get(i)-(unknown?1:0),stock(fixture.variantIds().get(i)));
        }
    }
}
