package com.nhom10.tmdt.service.order;

import com.nhom10.tmdt.dto.order.*;
import com.nhom10.tmdt.dto.product.ReviewResponse;
import com.nhom10.tmdt.enums.OrderStatus;
import com.nhom10.tmdt.model.*;
import com.nhom10.tmdt.repo.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service @RequiredArgsConstructor @Transactional(readOnly = true)
public class ProductReviewService {
    private final OrderRepository orders;
    private final ReviewRepository reviews;
    private final OrderLocks locks;

    public List<OrderItemReviewResponse> list(String email, Long orderId) {
        Order order = ownedOrder(email, orderId);
        Map<Long, Review> saved = reviews.findByOrderId(orderId).stream()
                .collect(Collectors.toMap(review -> review.getOrderItem().getId(), Function.identity()));
        return order.getOrderItems().stream().map(item -> {
            Review review = saved.get(item.getId());
            return new OrderItemReviewResponse(item.getId(), item.getProduct() == null ? null : item.getProduct().getId(),
                    order.getStatus() == OrderStatus.DELIVERED && item.getProduct() != null && item.getQuantity() > 0 && review == null,
                    review == null ? null : ReviewResponse.from(review));
        }).toList();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderItemReviewResponse create(String email, Long orderId, Long itemId, CreateProductReviewRequest request) {
        // Kiểm tra sở hữu trước khi khóa; dùng cùng thứ tự khóa với luồng cập nhật đơn/hoàn tiền.
        ownedOrder(email, orderId);
        Order order = locks.lock(orderId);
        if (order.getUser() == null || !Objects.equals(order.getUser().getEmail(), email)) throw notFound();
        if (order.getStatus() != OrderStatus.DELIVERED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Chỉ được đánh giá sản phẩm sau khi đơn hàng giao thành công");
        }
        OrderItem item = order.getOrderItems().stream()
                .filter(line -> Objects.equals(line.getId(), itemId) && line.getProduct() != null && line.getQuantity() > 0)
                .findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Sản phẩm không thuộc đơn hàng này"));
        if (reviews.existsByOrderItemId(itemId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Bạn đã đánh giá sản phẩm này trong đơn hàng. Vui lòng tải lại để xem đánh giá");
        }
        Review saved = reviews.saveAndFlush(Review.builder().orderItem(item).user(order.getUser()).product(item.getProduct())
                .rating(request.rating()).comment(request.comment() == null ? "" : request.comment().strip()).build());
        return new OrderItemReviewResponse(itemId, item.getProduct().getId(), false, ReviewResponse.from(saved));
    }

    private Order ownedOrder(String email, Long id) {
        return orders.findByIdAndUserEmail(id, email).orElseThrow(ProductReviewService::notFound);
    }
    private static ResponseStatusException notFound() { return new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng thuộc tài khoản của bạn"); }
}
