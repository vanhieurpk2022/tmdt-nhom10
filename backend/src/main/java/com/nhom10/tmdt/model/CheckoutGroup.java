package com.nhom10.tmdt.model;

import com.nhom10.tmdt.enums.PaymentMethod;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import java.time.LocalDateTime;

@Entity
@Table(name = "checkout_group", uniqueConstraints =
        @UniqueConstraint(name = "uk_checkout_group_key", columnNames = {"user_id", "checkout_key"}))
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class CheckoutGroup {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;
    @Column(name = "checkout_key", nullable = false, updatable = false, length = 80)
    private String checkoutKey;
    @Column(name = "checkout_fingerprint", nullable = false, updatable = false, length = 64)
    private String checkoutFingerprint;
    @Enumerated(EnumType.STRING) @Column(name = "payment_method", nullable = false, updatable = false, length = 16)
    private PaymentMethod paymentMethod;
    @Column(name = "subtotal_vnd", nullable = false, updatable = false)
    private long subtotalVnd;
    @Column(name = "shipping_vnd", nullable = false, updatable = false)
    private long shippingVnd;
    @Column(name = "discount_vnd", nullable = false, updatable = false)
    private long discountVnd;
    @Column(name = "total_vnd", nullable = false, updatable = false)
    private long totalVnd;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "applied_voucher_id", updatable = false)
    private Voucher appliedVoucher;
    @Column(name = "voucher_released", nullable = false)
    private boolean voucherReleased;
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
