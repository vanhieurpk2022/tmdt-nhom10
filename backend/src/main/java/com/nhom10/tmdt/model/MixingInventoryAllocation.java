package com.nhom10.tmdt.model;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;

/** Lưu số ml thực tế đã xuất cho từng nguyên liệu để hủy/hoàn kho đúng công thức lúc đặt. */
@Entity
@Table(name = "mixing_inventory_allocation")
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class MixingInventoryAllocation {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "order_id", nullable = false)
    private Order order;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "product_id", nullable = false)
    private Product product;
    @Column(name = "volume_ml", precision = 19, scale = 4, nullable = false)
    private BigDecimal volumeMl;
}
