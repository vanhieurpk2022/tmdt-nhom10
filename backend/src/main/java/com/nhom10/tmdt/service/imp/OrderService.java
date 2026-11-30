package com.nhom10.tmdt.service.imp;

import com.nhom10.tmdt.dto.order.CreateOrderRequest;
import com.nhom10.tmdt.dto.order.OrderItemResponse;
import com.nhom10.tmdt.dto.order.OrderResponse;
import com.nhom10.tmdt.enums.OrderStatus;
import com.nhom10.tmdt.enums.PaymentMethod;
import com.nhom10.tmdt.enums.PaymentStatus;
import com.nhom10.tmdt.service.payment.InventoryReservationService;
import com.nhom10.tmdt.model.Address;
import com.nhom10.tmdt.model.CartItem;
import com.nhom10.tmdt.model.Order;
import com.nhom10.tmdt.model.OrderItem;
import com.nhom10.tmdt.model.Product;
import com.nhom10.tmdt.model.ProductImage;
import com.nhom10.tmdt.repo.CartItemRepository;
import com.nhom10.tmdt.repo.OrderItemRepository;
import com.nhom10.tmdt.repo.OrderRepository;
import com.nhom10.tmdt.repo.UserRepository;
import com.nhom10.tmdt.service.order.CheckoutIdentity;
import com.nhom10.tmdt.service.order.CheckoutPricing;
import com.nhom10.tmdt.model.CheckoutGroup;
import com.nhom10.tmdt.repo.CheckoutGroupRepository;
import com.nhom10.tmdt.dto.order.CheckoutResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.time.Instant;
import java.util.Objects;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class OrderService {

    private final CartItemRepository cartItemRepository;
    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final PurchaseItemService purchaseItems;
    private final InventoryReservationService inventory;
    private final UserRepository userRepository;
    private final CheckoutPricing checkoutPricing;
    private final CheckoutGroupRepository checkoutGroups;

    @org.springframework.beans.factory.annotation.Value("${settlement.fee-rate:0.08}")
    private double platformFeeRate = 0.08;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderResponse createOrderFromCart(String email, CreateOrderRequest request, String key) {
        if (request.paymentMethod() != PaymentMethod.COD) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng tạo thanh toán qua /payments/vnpay/checkout");
        }
        CheckoutIdentity identity = CheckoutIdentity.from(key, request);
        userRepository.lockByEmail(email).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản"));
        var existing = orderRepository.findByUserEmailAndCheckoutKey(email, key);
        if (existing.isPresent()) {
            identity.verify(existing.get());
            return response(existing.get());
        }
        Order order = placeOrder(email, request, key, identity.fingerprint(), null);
        return toResponse(order, order.getOrderItems());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Order createVnpayOrder(String email, CreateOrderRequest request, String checkoutKey,
                                  String fingerprint, Instant holdUntil) {
        if (request.paymentMethod() != PaymentMethod.VNPAY || holdUntil == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Phương thức thanh toán không hợp lệ");
        }
        return placeOrder(email, request, checkoutKey, fingerprint, holdUntil);
    }

    private Order placeOrder(String email, CreateOrderRequest request, String checkoutKey,
                             String fingerprint, Instant holdUntil) {
        var prepared = checkoutPricing.reserve(email, request);
        var quote = prepared.quote();
        if (prepared.parts().size() > 1 && request.paymentMethod() == PaymentMethod.VNPAY) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thanh toán VNPay nhiều xưởng chưa được hỗ trợ");
        }
        CheckoutGroup group = prepared.parts().size() > 1 ? checkoutGroups.saveAndFlush(CheckoutGroup.builder()
            .user(prepared.address().getUser()).checkoutKey(checkoutKey).checkoutFingerprint(fingerprint)
            .paymentMethod(request.paymentMethod()).subtotalVnd(quote.subtotalPrice()).shippingVnd(quote.shippingFee())
            .discountVnd(quote.discountAmount()).totalVnd(quote.totalPrice()).appliedVoucher(prepared.voucher()).build()) : null;
        List<Order> created = new java.util.ArrayList<>();
        for (var part : prepared.parts()) {
            var allocations = inventory.reserve(part.items());
            Order order = Order.builder().checkoutGroup(group).factory(part.factory()).platformFeeRate(platformFeeRate)
                .user(prepared.address().getUser()).status(holdUntil == null ? OrderStatus.PENDING : OrderStatus.PENDING_PAYMENT)
                .paymentStatus(PaymentStatus.PENDING).payableAmountVnd(part.total()).stockHeld(holdUntil != null)
                .reservationExpiresAt(holdUntil).checkoutKey(created.isEmpty() ? checkoutKey : null)
                .checkoutFingerprint(fingerprint).subtotalPrice((double) part.subtotal()).discountAmount((double) part.discount())
                .appliedVoucher(part.voucher()).shippingFee((double) part.shippingFee()).totalPrice((double) part.total())
                .paymentMethod(request.paymentMethod()).recipientName(prepared.address().getRecipentName())
                .phoneNumber(prepared.address().getPhoneNumber()).shippingAddress(formatShippingAddress(prepared.address()))
                .note(normalizeNote(request.note())).build();
            allocations.variants().forEach(allocation -> allocation.setOrder(order));
            allocations.mixing().forEach(allocation -> allocation.setOrder(order));
            order.setInventoryAllocations(allocations.variants());
            order.setMixingInventoryAllocations(allocations.mixing());
            Order saved = orderRepository.saveAndFlush(order);
            saved.setOrderItems(orderItemRepository.saveAllAndFlush(part.items().stream()
                .map(item -> toOrderItem(saved, item)).toList()));
            created.add(saved);
        }
        if (request.buyNow() == null) cartItemRepository.deleteAll(prepared.parts().stream().flatMap(part -> part.items().stream()).toList());
        return created.getFirst();
    }
    @Transactional(readOnly = true)
    public OrderResponse getOrder(String email, Long id) {
        Order order = orderRepository.findByIdAndUserEmail(id, email).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng"));
        return response(order);
    }

    @Transactional(readOnly = true)
    public CheckoutResponse getCheckout(String email, Long id) {
        CheckoutGroup group = checkoutGroups.findByIdAndUserEmail(id, email).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lượt đặt hàng"));
        return new CheckoutResponse(group.getId(), group.getSubtotalVnd(), group.getShippingVnd(),
            group.getDiscountVnd(), group.getTotalVnd(), group.getPaymentMethod(), group.getCreatedAt(),
            orderRepository.findByCheckoutGroupIdOrderByIdAsc(id).stream().map(this::response).toList());
    }

    @Transactional(readOnly = true)
    public OrderResponse recoverCheckout(String email, String key) {
        CheckoutIdentity.validateKey(key);
        Order order = orderRepository.findByUserEmailAndCheckoutKey(email, key).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy yêu cầu đặt hàng"));
        return response(order);
    }

    public OrderResponse response(Order order) { return toResponse(order, order.getOrderItems()); }

    private OrderItem toOrderItem(Order order, CartItem cartItem) {
        Product product = cartItem.getProduct();
        return OrderItem.builder()
                .order(order)
                .product(product)
                .productMil(purchaseItems.variant(cartItem))
                .quantity(cartItem.getQuantity())
                .unitPrice(purchaseItems.price(cartItem))
                .build();
    }

    private OrderResponse toResponse(Order order, List<OrderItem> items) {
        return new OrderResponse(
                order.getId(),
                order.getStatus(),
                order.getPaymentMethod(),
                order.getRecipientName(),
                order.getPhoneNumber(),
                order.getShippingAddress(),
                order.getNote(),
                valueOrZero(order.getSubtotalPrice()),
                valueOrZero(order.getShippingFee()),
                valueOrZero(order.getTotalPrice()),
                order.getCreatedAt(),
                items.stream().map(this::toItemResponse).toList(),
                order.getPaymentStatus(),
                order.getCancelReason(),
                order.getCancelledAt(),
                order.getCancellationNote(),
                order.getCheckoutGroup() == null ? null : order.getCheckoutGroup().getId(),
                order.getFactory() == null ? null : order.getFactory().getId(),
                order.getFactory() == null ? null : order.getFactory().getName(),
                valueOrZero(order.getDiscountAmount())
        );
    }

    private OrderItemResponse toItemResponse(OrderItem item) {
        Product product = item.getProduct();
        double lineTotal = item.getUnitPrice() * item.getQuantity();
        return new OrderItemResponse(
                item.getId(),
                product.getId(),
                product.getName(),
                product.getFactory() != null ? product.getFactory().getName() : null,
                getThumbnailUrl(product),
                item.getQuantity(),
                item.getUnitPrice(),
                lineTotal,
                item.getProductMil() == null ? null : item.getProductMil().getId(),
                item.getProductMil() == null ? null : item.getProductMil().getMil()
        );
    }

    private String formatShippingAddress(Address address) {
        return String.join(", ", Stream.of(
                address.getStreet(),
                address.getWard(),
                address.getDistrict(),
                address.getCity()
        ).filter(value -> value != null && !value.isBlank()).toList());
    }

    private String normalizeNote(String note) {
        return note == null || note.isBlank() ? null : note.trim();
    }

    private String getThumbnailUrl(Product product) {
        if (product.getProductImages() == null || product.getProductImages().isEmpty()) {
            return null;
        }
        return product.getProductImages().stream()
                .map(ProductImage::getImageUrl)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    private double valueOrZero(Double value) {
        return value == null ? 0 : value;
    }
}
