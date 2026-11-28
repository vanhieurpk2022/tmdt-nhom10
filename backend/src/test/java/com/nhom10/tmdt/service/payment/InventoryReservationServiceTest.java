package com.nhom10.tmdt.service.payment;

import com.nhom10.tmdt.enums.*;
import com.nhom10.tmdt.model.*;
import com.nhom10.tmdt.repo.ProductMilRepository;
import com.nhom10.tmdt.repo.ProductRepository;
import com.nhom10.tmdt.service.imp.PurchaseItemService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import java.time.Clock;
import java.util.*;
import java.math.BigDecimal;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InventoryReservationServiceTest {
    private final ProductMilRepository variants = mock(ProductMilRepository.class);
    private final ProductRepository products = mock(ProductRepository.class);
    private final PurchaseItemService purchases = mock(PurchaseItemService.class);
    private final EntityManager entities = mock(EntityManager.class);
    private final InventoryReservationService service = new InventoryReservationService(variants, products, purchases,
            entities, Clock.systemUTC(), mock(com.nhom10.tmdt.service.order.VoucherService.class));

    private Product ingredient() {
        return Product.builder().id(1L).factory(Factory.builder().id(1L).build()).status(ProductStatus.DRAFT)
                .productType(ProductType.NORMAL).mixingPricePerMl(new BigDecimal("2000"))
                .mixingStockMl(new BigDecimal("100")).build();
    }

    private CartItem custom(Product ingredient, double volume, int quantity) {
        var recipe = ProductCustom.builder().items(List.of(ProductCustomItem.builder().product(ingredient).volumeM1(volume).build())).build();
        var product = Product.builder().id(3L).factory(ingredient.getFactory()).productType(ProductType.CUSTOM).productCustom(recipe).build();
        return CartItem.builder().product(product).quantity(quantity).build();
    }

    private Order order(InventoryReservationService.Reservation reservation) {
        return Order.builder().stockHeld(true).inventoryAllocations(reservation.variants())
                .mixingInventoryAllocations(reservation.mixing()).orderItems(List.of(mock(OrderItem.class))).build();
    }

    @Test void mixingReservesExactMlAndRestoresTheSavedSnapshotOnce() {
        Product ingredient = ingredient();
        var item = custom(ingredient, 15.25, 2);
        when(products.lockById(1L)).thenReturn(Optional.of(ingredient));
        var reservation = service.reserve(List.of(item));
        assertEquals(0, ingredient.getMixingStockMl().compareTo(new BigDecimal("69.5")));
        assertTrue(reservation.variants().isEmpty());
        assertEquals(0, reservation.mixing().getFirst().getVolumeMl().compareTo(new BigDecimal("30.5")));
        item.getProduct().getProductCustom().setItems(List.of());
        var order = order(reservation);
        service.restore(order);
        service.restore(order);
        assertEquals(0, ingredient.getMixingStockMl().compareTo(new BigDecimal("100")));
        assertNotNull(order.getStockRestoredAt());
        verifyNoInteractions(variants, purchases);
        verify(products, times(2)).lockById(1L);
    }

    @Test void retailOrdersOnlyChangeBottleInventory() {
        Product ingredient = ingredient();
        var bottle = ProductMil.builder().id(2L).product(ingredient).stockQuantity(10).isActive(true).build();
        var item = CartItem.builder().product(ingredient).productMil(bottle).quantity(2).build();
        when(purchases.variant(item)).thenReturn(bottle);
        when(variants.lockById(2L)).thenReturn(Optional.of(bottle));
        var reservation = service.reserve(List.of(item));
        assertEquals(8, bottle.getStockQuantity());
        assertTrue(reservation.mixing().isEmpty());
        assertEquals(new BigDecimal("100"), ingredient.getMixingStockMl());
        service.restore(order(reservation));
        assertEquals(10, bottle.getStockQuantity());
        verifyNoInteractions(products);
    }

    @Test void mixedOrderDeductsBothWarehousesIndependentlyAndInConsistentLockOrder() {
        Product ingredient = ingredient();
        var bottle = ProductMil.builder().id(2L).product(ingredient).stockQuantity(10).isActive(true).build();
        var retailItem = CartItem.builder().product(ingredient).productMil(bottle).quantity(2).build();
        when(purchases.variant(retailItem)).thenReturn(bottle);
        when(variants.lockById(2L)).thenReturn(Optional.of(bottle));
        when(products.lockById(1L)).thenReturn(Optional.of(ingredient));
        var reservation = service.reserve(List.of(retailItem, custom(ingredient, 15, 2)));
        assertEquals(8, bottle.getStockQuantity());
        assertEquals(0, ingredient.getMixingStockMl().compareTo(new BigDecimal("70")));
        var locks = inOrder(products, variants);
        locks.verify(products).lockById(1L);
        locks.verify(variants).lockById(2L);
        service.restore(order(reservation));
        assertEquals(10, bottle.getStockQuantity());
        assertEquals(0, ingredient.getMixingStockMl().compareTo(new BigDecimal("100")));
    }

    @Test void ingredientSharedBySeveralRecipesIsReservedOnceWithTheCombinedMl() {
        Product ingredient = ingredient();
        when(products.lockById(1L)).thenReturn(Optional.of(ingredient));
        var reservation = service.reserve(List.of(custom(ingredient, 7.5, 2), custom(ingredient, 10.25, 2)));
        assertEquals(1, reservation.mixing().size());
        assertEquals(0, reservation.mixing().getFirst().getVolumeMl().compareTo(new BigDecimal("35.5")));
        verify(products).lockById(1L);
    }

    @Test void refreshesLockedStockAndRejectsAStaleQuoteBeforeOverdrawing() {
        Product ingredient = ingredient();
        when(products.lockById(1L)).thenReturn(Optional.of(ingredient));
        doAnswer(call -> { ingredient.setMixingStockMl(BigDecimal.ONE); return null; })
                .when(entities).refresh(ingredient, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        var error = assertThrows(ResponseStatusException.class, () -> service.reserve(List.of(custom(ingredient, 15, 2))));
        assertEquals(409, error.getStatusCode().value());
        assertEquals(BigDecimal.ONE, ingredient.getMixingStockMl());
        verifyNoInteractions(variants);
    }

    @Test void oldOrdersStillRestoreTheirRecordedRetailVariantAllocations() {
        var bottle = ProductMil.builder().id(2L).stockQuantity(6).isActive(true).build();
        when(variants.lockById(2L)).thenReturn(Optional.of(bottle));
        var order = Order.builder().inventoryAllocations(List.of(InventoryAllocation.builder().variant(bottle).quantity(4).build()))
                .orderItems(List.of(mock(OrderItem.class))).build();
        service.restore(order);
        service.restore(order);
        assertEquals(10, bottle.getStockQuantity());
        verifyNoInteractions(products);
    }
}
