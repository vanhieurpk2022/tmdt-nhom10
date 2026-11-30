package com.nhom10.tmdt.dto.product;

import java.time.LocalDateTime;

public record ReviewResponse(
        Long id,
        int rating,
        String comment,
        String reviewerName,
        LocalDateTime createdAt,
        boolean verifiedPurchase,
        Integer mil
) {
    public static ReviewResponse from(com.nhom10.tmdt.model.Review review) {
        var user = review.getUser();
        String name = user == null ? null : user.getFullname();
        if (name == null || name.isBlank()) name = user == null ? null : user.getUsername();
        if (name == null || name.isBlank()) name = "Khách hàng";
        var item = review.getOrderItem();
        return new ReviewResponse(review.getId(), review.getRating(), review.getComment(), name,
                review.getCreatedAt(), item != null, item == null || item.getProductMil() == null ? null : item.getProductMil().getMil());
    }
}
