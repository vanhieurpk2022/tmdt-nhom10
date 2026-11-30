package com.nhom10.tmdt.dto.order;

import com.nhom10.tmdt.dto.product.ReviewResponse;

public record OrderItemReviewResponse(Long orderItemId, Long productId, boolean canReview, ReviewResponse review) {}
