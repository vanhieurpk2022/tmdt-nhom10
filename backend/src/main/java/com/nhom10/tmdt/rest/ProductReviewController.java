package com.nhom10.tmdt.rest;

import com.nhom10.tmdt.dto.ApiResponse;
import com.nhom10.tmdt.dto.order.*;
import com.nhom10.tmdt.service.order.ProductReviewService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.security.Principal;
import java.util.List;

@RestController @RequiredArgsConstructor @RequestMapping("/orders/{orderId}")
public class ProductReviewController {
    private final ProductReviewService reviews;

    @GetMapping("/reviews")
    public ResponseEntity<ApiResponse<List<OrderItemReviewResponse>>> list(Principal principal, @PathVariable Long orderId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new ApiResponse<>(200, "Đánh giá sản phẩm trong đơn hàng", reviews.list(email(principal), orderId)));
    }

    @PostMapping("/items/{itemId}/review")
    public ResponseEntity<ApiResponse<OrderItemReviewResponse>> create(Principal principal, @PathVariable Long orderId,
            @PathVariable Long itemId, @Valid @RequestBody CreateProductReviewRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(new ApiResponse<>(201, "Đã gửi đánh giá sản phẩm", reviews.create(email(principal), orderId, itemId, request)));
    }

    private String email(Principal principal) {
        if (principal == null || principal.getName() == null || principal.getName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập để đánh giá sản phẩm");
        }
        return principal.getName();
    }
}
