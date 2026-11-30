package com.nhom10.tmdt.service.order;

import com.nhom10.tmdt.dto.order.*;
import com.nhom10.tmdt.model.*;
import com.nhom10.tmdt.repo.AddressRepository;
import com.nhom10.tmdt.service.imp.PurchaseItemService;
import com.nhom10.tmdt.service.payment.VndMoney;
import com.nhom10.tmdt.service.payment.VnPayGateway;
import com.nhom10.tmdt.service.shipping.ShippingFeeService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import java.util.stream.Collectors;

@Service @RequiredArgsConstructor
public class CheckoutPricing {
    private final AddressRepository addresses;
    private final PurchaseItemService purchases;
    private final ShippingFeeService shipping;
    private final VoucherService vouchers;

    public record Part(Factory factory, List<CartItem> items, long subtotal, long shippingFee,
                       long discount, Voucher voucher) {
        public long total() { return Math.addExact(subtotal - discount, shippingFee); }
    }
    public record Prepared(Address address, List<Part> parts, Voucher voucher) {
        public CheckoutQuote quote() {
            return new CheckoutQuote(parts.stream().mapToLong(Part::subtotal).sum(),
                parts.stream().mapToLong(Part::shippingFee).sum(), parts.stream().mapToLong(Part::discount).sum(),
                parts.stream().mapToLong(Part::total).reduce(0L, Math::addExact), parts.stream().map(p -> new CheckoutQuote.FactoryQuote(
                    p.factory().getId(), p.factory().getName(), p.subtotal(), p.shippingFee(), p.discount(), p.total(),
                    p.items().stream().map(CartItem::getId).filter(Objects::nonNull).toList())).toList());
        }
    }
    @Transactional(readOnly = true)
    public CheckoutQuote preview(String email, CreateOrderRequest request) { return prepare(email, request, false).quote(); }

    @Transactional(propagation = Propagation.MANDATORY)
    public Prepared reserve(String email, CreateOrderRequest request) { return prepare(email, request, true); }

    private Prepared prepare(String email, CreateOrderRequest request, boolean reserve) {
        Address address = addresses.findByIdAndUserEmail(request.addressId(), email)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy địa chỉ giao hàng"));
        if (request.buyNow() != null && request.cartItemIds() != null) throw bad("Chỉ chọn một hình thức đặt hàng");
        List<CartItem> items = request.buyNow() == null ? purchases.selectCartItems(email, request.cartItemIds())
            : List.of(purchases.resolve(request.buyNow()));
        Map<Long, List<CartItem>> grouped = items.stream().collect(Collectors.groupingBy(
            item -> item.getProduct().getFactory().getId(), TreeMap::new, Collectors.toList()));
        Map<Long, Long> subtotals = subtotals(items);
        var discount = vouchers.checkoutDiscount(request.voucherCode(), subtotals, reserve);
        List<Part> parts = new ArrayList<>();
        for (var entry : grouped.entrySet()) {
            long subtotal = subtotals.get(entry.getKey());
            long fee = shipping.calculateFee(address, entry.getValue(), subtotal);
            long share = discount.amounts().getOrDefault(entry.getKey(), 0L);
            boolean eligible = discount.voucher() != null && (discount.voucher().getFactory() == null
                || discount.voucher().getFactory().getId().equals(entry.getKey()));
            parts.add(new Part(entry.getValue().getFirst().getProduct().getFactory(), entry.getValue(),
                subtotal, fee, share, eligible ? discount.voucher() : null));
        }
        Prepared result = new Prepared(address, List.copyOf(parts), discount.voucher());
        long total = result.quote().totalPrice();
        if (total <= 0 || total > VnPayGateway.MAX_AMOUNT_VND)
            throw bad("Số tiền đặt hàng vượt giới hạn thanh toán");
        return result;
    }
    public Map<Long, Long> subtotals(List<CartItem> items) {
        Map<Long, Long> result = new TreeMap<>();
        for (CartItem item : items) result.merge(item.getProduct().getFactory().getId(),
            Math.multiplyExact(VndMoney.exact(purchases.price(item)), item.getQuantity()), Math::addExact);
        return result;
    }
    private static ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
}
