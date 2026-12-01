package com.nhom10.tmdt.model;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "payment_allocation", uniqueConstraints =
        @UniqueConstraint(name = "uk_payment_allocation", columnNames = {"attempt_id", "order_id"}))
@Getter @Builder @NoArgsConstructor @AllArgsConstructor
public class PaymentAllocation {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "attempt_id", nullable = false, updatable = false)
    private Long attemptId;
    @Column(name = "order_id", nullable = false, updatable = false)
    private Long orderId;
    @Column(name = "amount_vnd", nullable = false, updatable = false)
    private long amountVnd;
}
