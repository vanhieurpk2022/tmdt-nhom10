package com.nhom10.tmdt.dto.admin.dashboard;

import com.nhom10.tmdt.enums.RefundStatus;
import com.nhom10.tmdt.model.*;
import java.time.LocalDateTime;

/** Không nạp lại toàn bộ đơn và tài khoản qua quan hệ của khoản hoàn tiền. */
public record ReportRefund(Long id, Long orderId, RefundStatus status, Long amountVnd,
        Long paymentAttemptId, LocalDateTime processedAt, LocalDateTime createdAt) {
    public static ReportRefund fromRefund(Refund refund) {
        return new ReportRefund(refund.getId(), refund.getOrder().getId(), refund.getStatus(), refund.getAmountVnd(),
                refund.getPaymentAttemptId(), refund.getProcessedAt(), refund.getCreatedAt());
    }

    public Refund toRefund(Order order) {
        return Refund.builder().id(id).order(order).status(status).amountVnd(amountVnd)
                .paymentAttemptId(paymentAttemptId).processedAt(processedAt).createdAt(createdAt).build();
    }
}
