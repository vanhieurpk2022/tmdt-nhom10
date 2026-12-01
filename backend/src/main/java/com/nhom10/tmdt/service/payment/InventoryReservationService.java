package com.nhom10.tmdt.service.payment;

import com.nhom10.tmdt.model.*;
import com.nhom10.tmdt.repo.ProductMilRepository;
import com.nhom10.tmdt.repo.ProductRepository;
import com.nhom10.tmdt.service.imp.PurchaseItemService;
import com.nhom10.tmdt.service.imp.CustomScentPricing;
import com.nhom10.tmdt.enums.ProductType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.math.BigDecimal;

@Service
@RequiredArgsConstructor
public class InventoryReservationService {
    private final ProductMilRepository variants;
    private final ProductRepository products;
    private final PurchaseItemService purchases;
    private final EntityManager entityManager;
    private final Clock clock;
    private final com.nhom10.tmdt.service.order.VoucherService vouchers;

    public record Reservation(List<InventoryAllocation> variants, List<MixingInventoryAllocation> mixing) {}

    // Khóa kho ml theo product_id trước, rồi kho chai theo variant_id, luôn theo thứ tự tăng dần.
    @Transactional(propagation = Propagation.MANDATORY)
    public Reservation reserve(List<CartItem> items) {
        Map<Long, Integer> quantities = new TreeMap<>();
        Map<Long, BigDecimal> mixingVolumes = new TreeMap<>();
        for (CartItem item : items) {
            if (item.getProduct().getProductType() == ProductType.CUSTOM) {
                CustomScentPricing.requirements(item.getProduct()).forEach((product, volume) ->
                        mixingVolumes.merge(product.getId(), volume.multiply(BigDecimal.valueOf(item.getQuantity())), BigDecimal::add));
            } else {
                quantities.merge(purchases.variant(item).getId(), item.getQuantity(), Math::addExact);
            }
        }
        List<MixingInventoryAllocation> mixingAllocations = new ArrayList<>();
        for (var entry : mixingVolumes.entrySet()) {
            Product product = lockedProduct(entry.getKey());
            if (!CustomScentPricing.isConfiguredMixingProduct(product)
                    || CustomScentPricing.stockMl(product).compareTo(entry.getValue()) < 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Nguyên liệu phối vừa thay đổi hoặc không đủ ml, vui lòng kiểm tra lại");
            }
            product.setMixingStockMl(CustomScentPricing.stockMl(product).subtract(entry.getValue()));
            mixingAllocations.add(MixingInventoryAllocation.builder().product(product).volumeMl(entry.getValue()).build());
        }
        List<InventoryAllocation> allocations = new ArrayList<>();
        for (var entry : quantities.entrySet()) {
            ProductMil variant = locked(entry.getKey());
            if (!variant.isActive() || variant.getStockQuantity() < entry.getValue()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Sản phẩm vừa hết hàng, vui lòng chọn lại");
            }
            for (CartItem item : items) {
                if (Objects.equals(purchases.variant(item).getId(), variant.getId())) item.setProductMil(variant);
            }
            variant.setStockQuantity(variant.getStockQuantity() - entry.getValue());
            allocations.add(InventoryAllocation.builder().variant(variant).quantity(entry.getValue()).build());
        }
        return new Reservation(allocations, mixingAllocations);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void release(Order order) {
        if (!order.isStockHeld()) return;
        restore(order);
    }

    // Caller must hold the order lock before locking its variants.
    @Transactional(propagation = Propagation.MANDATORY)
    public void restore(Order order) {
        if (order.getStockRestoredAt() != null) return;
        if (order.getOrderItems() == null || order.getOrderItems().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Đơn hàng thiếu dữ liệu để hoàn kho");
        }
        try {
            Map<Long, Integer> quantities = new TreeMap<>();
            Map<Long, BigDecimal> mixingVolumes = new TreeMap<>();
            var retailAllocations = order.getInventoryAllocations() == null ? List.<InventoryAllocation>of() : order.getInventoryAllocations();
            var mixingAllocations = order.getMixingInventoryAllocations() == null ? List.<MixingInventoryAllocation>of() : order.getMixingInventoryAllocations();
            if (!retailAllocations.isEmpty() || !mixingAllocations.isEmpty()) {
                for (var allocation : retailAllocations) {
                    if (allocation.getVariant() == null || allocation.getQuantity() <= 0) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT, "Dữ liệu xuất kho không hợp lệ");
                    }
                    quantities.merge(allocation.getVariant().getId(), allocation.getQuantity(), Math::addExact);
                }
                for (var allocation : mixingAllocations) {
                    if (allocation.getProduct() == null || allocation.getVolumeMl() == null || allocation.getVolumeMl().signum() <= 0) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT, "Dữ liệu xuất kho nguyên liệu không hợp lệ");
                    }
                    mixingVolumes.merge(allocation.getProduct().getId(), allocation.getVolumeMl(), BigDecimal::add);
                }
            } else for (OrderItem item : order.getOrderItems()) {
                if (item.getProductMil() == null || item.getProduct() == null || item.getQuantity() <= 0
                        || item.getProductMil().getProduct() == null
                        || !Objects.equals(item.getProductMil().getProduct().getId(), item.getProduct().getId())) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Chi tiết đơn hàng cần được kiểm tra trước khi hoàn kho");
                }
                quantities.merge(item.getProductMil().getId(), item.getQuantity(), Math::addExact);
            }
            mixingVolumes.forEach((id, volume) -> {
                Product product = lockedProduct(id);
                product.setMixingStockMl(CustomScentPricing.validateMixingStock(CustomScentPricing.stockMl(product).add(volume)));
            });
            quantities.forEach((id, quantity) -> {
                ProductMil variant = locked(id);
                variant.setStockQuantity(Math.addExact(variant.getStockQuantity(), quantity));
            });
        } catch (ArithmeticException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Số lượng hoàn kho vượt giới hạn cho phép");
        }
        order.setStockHeld(false);
        order.setStockRestoredAt(clock.instant().truncatedTo(ChronoUnit.MICROS));
        if (order.getCheckoutGroup() == null) {
            vouchers.release(order.getAppliedVoucher());
        } else if (order.getAppliedVoucher() != null && !order.getCheckoutGroup().isVoucherReleased()) {
            long remaining = entityManager.createQuery("""
                select count(o) from Order o where o.checkoutGroup.id = :groupId
                    and o.appliedVoucher.id = :voucherId and o.stockRestoredAt is null
                """, Long.class).setParameter("groupId", order.getCheckoutGroup().getId())
                .setParameter("voucherId", order.getAppliedVoucher().getId()).getSingleResult();
            if (remaining == 0) {
                vouchers.release(order.getAppliedVoucher());
                order.getCheckoutGroup().setVoucherReleased(true);
            }
        }
    }

    private ProductMil locked(Long id) {
        ProductMil variant = variants.lockById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.CONFLICT, "Không tìm thấy dung tích sản phẩm"));
        // The catalog may already be in the persistence context; refresh after acquiring the lock.
        entityManager.refresh(variant, LockModeType.PESSIMISTIC_WRITE);
        return variant;
    }

    private Product lockedProduct(Long id) {
        Product product = products.lockById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.CONFLICT, "Không tìm thấy nguyên liệu phối hương"));
        entityManager.refresh(product, LockModeType.PESSIMISTIC_WRITE);
        return product;
    }
}
