package com.nhom10.tmdt.service.order;

import com.nhom10.tmdt.dto.order.CreateProductReviewRequest;
import com.nhom10.tmdt.dto.product.ReviewResponse;
import com.nhom10.tmdt.enums.*;
import com.nhom10.tmdt.model.*;
import com.nhom10.tmdt.repo.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.web.server.ResponseStatusException;
import java.time.LocalDateTime;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ProductReviewServiceTest {
    final OrderRepository orders = mock(OrderRepository.class);
    final ReviewRepository reviews = mock(ReviewRepository.class);
    final OrderLocks locks = mock(OrderLocks.class);
    final ProductReviewService service = new ProductReviewService(orders, reviews, locks);
    final User buyer = User.builder().id(7L).email("buyer@review.test").fullname("Khách kiểm thử").build();
    Product product;
    Order order;
    OrderItem item;

    @BeforeEach void setUp() {
        product = Product.builder().id(42L).name("Tinh dầu kiểm thử").build();
        order = Order.builder().id(100L).user(buyer).status(OrderStatus.DELIVERED).build();
        item = OrderItem.builder().id(501L).order(order).product(product).quantity(2)
                .productMil(ProductMil.builder().id(3L).mil(10).build()).build();
        order.setOrderItems(List.of(item));
        when(orders.findByIdAndUserEmail(100L, buyer.getEmail())).thenReturn(Optional.of(order));
        when(locks.lock(100L)).thenReturn(order);
        when(reviews.saveAndFlush(any())).thenAnswer(call -> {
            Review review = call.getArgument(0); review.setId(11L);
            review.setCreatedAt(LocalDateTime.of(2026, 12, 1, 10, 30)); return review;
        });
    }
    CreateProductReviewRequest request() { return new CreateProductReviewRequest(4, "  Mùi hương dễ chịu  "); }

    @Test void deliveredPurchaseCreatesReviewForActualBuyerAndOrderedProduct() {
        var result = service.create(buyer.getEmail(), 100L, 501L, request());
        var saved = ArgumentCaptor.forClass(Review.class); verify(reviews).saveAndFlush(saved.capture());
        assertSame(buyer, saved.getValue().getUser()); assertSame(product, saved.getValue().getProduct());
        assertSame(item, saved.getValue().getOrderItem()); assertEquals(4, saved.getValue().getRating());
        assertEquals("Mùi hương dễ chịu", saved.getValue().getComment());
        assertEquals(501L, result.orderItemId()); assertFalse(result.canReview());
        assertTrue(result.review().verifiedPurchase()); assertEquals(10, result.review().mil());
        assertEquals("Khách kiểm thử", result.review().reviewerName());
        var sequence = inOrder(locks, reviews);
        sequence.verify(locks).lock(100L); sequence.verify(reviews).existsByOrderItemId(501L);
    }

    @ParameterizedTest @EnumSource(value = OrderStatus.class, names = "DELIVERED", mode = EnumSource.Mode.EXCLUDE)
    void everyOtherOrderStatusCannotBeReviewed(OrderStatus status) {
        order.setStatus(status);
        var error = assertThrows(ResponseStatusException.class, () -> service.create(buyer.getEmail(), 100L, 501L, request()));
        assertEquals(409, error.getStatusCode().value());
        verify(reviews, never()).saveAndFlush(any());
    }

    @Test void anotherAccountCannotReadOrReviewThisOrder() {
        assertEquals(404, assertThrows(ResponseStatusException.class, () -> service.list("other@review.test", 100L)).getStatusCode().value());
        assertEquals(404, assertThrows(ResponseStatusException.class, () -> service.create("other@review.test", 100L, 501L, request())).getStatusCode().value());
        verifyNoInteractions(locks, reviews);
    }

    @Test void cannotSubmitForItemOutsideTheSelectedFactoryOrder() {
        var error = assertThrows(ResponseStatusException.class, () -> service.create(buyer.getEmail(), 100L, 999L, request()));
        assertEquals(404, error.getStatusCode().value()); verify(reviews, never()).saveAndFlush(any());
    }

    @Test void repeatedSubmissionIsRejectedAndQuantityDoesNotGrantExtraReviews() {
        when(reviews.existsByOrderItemId(501L)).thenReturn(true);
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> service.create(buyer.getEmail(), 100L, 501L, request())).getStatusCode().value());
        verify(reviews, never()).saveAndFlush(any());
    }

    @Test void separatePurchaseOfSameProductCanHaveItsOwnReview() {
        Order second = Order.builder().id(101L).user(buyer).status(OrderStatus.DELIVERED).build();
        OrderItem secondItem = OrderItem.builder().id(502L).order(second).product(product).quantity(1).build();
        second.setOrderItems(List.of(secondItem));
        when(orders.findByIdAndUserEmail(101L, buyer.getEmail())).thenReturn(Optional.of(second));
        when(locks.lock(101L)).thenReturn(second);
        service.create(buyer.getEmail(), 100L, 501L, request());
        service.create(buyer.getEmail(), 101L, 502L, request());
        verify(reviews, times(2)).saveAndFlush(any());
    }

    @Test void deliveredChildDoesNotGrantReviewRightsForUndeliveredSibling() {
        var group = CheckoutGroup.builder().id(10L).build(); order.setCheckoutGroup(group);
        Order sibling = Order.builder().id(200L).user(buyer).checkoutGroup(group).status(OrderStatus.DELIVERING).build();
        sibling.setOrderItems(List.of(OrderItem.builder().id(602L).product(product).quantity(1).order(sibling).build()));
        when(orders.findByIdAndUserEmail(200L, buyer.getEmail())).thenReturn(Optional.of(sibling));
        when(locks.lock(200L)).thenReturn(sibling);
        service.create(buyer.getEmail(), 100L, 501L, request());
        assertThrows(ResponseStatusException.class, () -> service.create(buyer.getEmail(), 200L, 602L, request()));
        verify(reviews, times(1)).saveAndFlush(any());
    }

    @Test void listingReturnsSavedReviewAndEligibilityForOtherItems() {
        OrderItem second = OrderItem.builder().id(502L).order(order).product(product).quantity(1).build();
        order.setOrderItems(List.of(item, second));
        Review saved = Review.builder().id(11L).orderItem(item).user(buyer).product(product).rating(4).comment("Tốt").build();
        when(reviews.findByOrderId(100L)).thenReturn(List.of(saved));
        var rows = service.list(buyer.getEmail(), 100L);
        assertEquals(2, rows.size()); assertFalse(rows.get(0).canReview()); assertEquals(11L, rows.get(0).review().id());
        assertTrue(rows.get(1).canReview()); assertNull(rows.get(1).review());
        order.setStatus(OrderStatus.DELIVERING);
        assertTrue(service.list(buyer.getEmail(), 100L).stream().noneMatch(row -> row.canReview()));
    }

    @Test void laterProductOrFactorySuspensionDoesNotErasePurchaseReviewRights() {
        product.setStatus(ProductStatus.INACTIVE);
        product.setFactory(Factory.builder().factoryStatus(FactoryStatus.SUSPENDED).build());
        assertDoesNotThrow(() -> service.create(buyer.getEmail(), 100L, 501L, new CreateProductReviewRequest(5, null)));
        var saved = ArgumentCaptor.forClass(Review.class); verify(reviews).saveAndFlush(saved.capture());
        assertEquals("", saved.getValue().getComment());
    }

    @Test void legacyReviewsRemainVisibleWithoutClaimingVerifiedPurchase() {
        var legacy = ReviewResponse.from(Review.builder().id(1L).rating(5).comment("Cũ").build());
        assertFalse(legacy.verifiedPurchase()); assertNull(legacy.mil()); assertEquals("Khách hàng", legacy.reviewerName());
    }
}
