package com.nhom10.tmdt.rest;

import com.nhom10.tmdt.config.GlobalExceptionHandler;
import com.nhom10.tmdt.dto.order.*;
import com.nhom10.tmdt.dto.product.ReviewResponse;
import com.nhom10.tmdt.service.order.ProductReviewService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.security.Principal;
import java.time.LocalDateTime;
import java.util.List;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ProductReviewControllerTest {
    final ProductReviewService reviews = mock(ProductReviewService.class);
    final Principal buyer = () -> "buyer@review.test";
    MockMvc mvc;
    @BeforeEach void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new ProductReviewController(reviews))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test void anonymousVisitorCannotReadOrSubmitReviewsForAnOrder() throws Exception {
        mvc.perform(get("/orders/100/reviews")).andExpect(status().isUnauthorized());
        mvc.perform(post("/orders/100/items/501/review").contentType("application/json").content("{\"rating\":5}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(reviews);
    }

    @Test void validatesStarRangeAndMaximumCommentLength() throws Exception {
        for (String body : List.of("{}", "{\"rating\":null}", "{\"rating\":0}", "{\"rating\":6}", "{\"rating\":-1}",
                "{\"rating\":5,\"comment\":\"" + "x".repeat(2001) + "\"}")) {
            mvc.perform(post("/orders/100/items/501/review").principal(buyer).contentType("application/json").content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(reviews);
    }

    @Test void submissionUsesAuthenticatedBuyerAndIdentifiersFromUrl() throws Exception {
        var result = new OrderItemReviewResponse(501L, 42L, false,
                new ReviewResponse(11L, 4, "Tốt", "Khách", LocalDateTime.of(2026, 12, 1, 10, 0), true, 10));
        when(reviews.create(eq(buyer.getName()), eq(100L), eq(501L), any())).thenReturn(result);
        mvc.perform(post("/orders/100/items/501/review").principal(buyer).param("userId", "999")
                .contentType("application/json").content("{\"rating\":4,\"comment\":\"Tốt\"}"))
                .andExpect(status().isCreated()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.review.verifiedPurchase").value(true))
                .andExpect(jsonPath("$.data.productId").value(42));
        verify(reviews).create(buyer.getName(), 100L, 501L, new CreateProductReviewRequest(4, "Tốt"));
    }

    @Test void listingIsPrivateAndNotCached() throws Exception {
        when(reviews.list(buyer.getName(), 100L)).thenReturn(List.of(new OrderItemReviewResponse(501L, 42L, true, null)));
        mvc.perform(get("/orders/100/reviews").principal(buyer).param("email", "other@review.test"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data[0].canReview").value(true));
        verify(reviews).list(buyer.getName(), 100L);
    }
}
