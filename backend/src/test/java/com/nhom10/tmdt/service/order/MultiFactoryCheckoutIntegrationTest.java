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
    "vnpay.enabled=false", "jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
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
    @MockitoBean ShippingFeeService shipping;
    @MockitoBean PaymentJobs jobs;
    @MockitoSpyBean InventoryReservationService inventory;

    record Fixture(String email, Long userId, Long addressId, List<Long> cartIds, List<Long> variantIds, List<Integer> stocks) {
        CreateOrderRequest request(String voucher) { return new CreateOrderRequest(addressId, cartIds, PaymentMethod.COD, null, null, voucher); }
    }
    <T> T tx(Supplier<T> action) { return new TransactionTemplate(transactions).execute(status -> action.get()); }

    @BeforeEach void mockShipping() {
        reset(inventory);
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
}
