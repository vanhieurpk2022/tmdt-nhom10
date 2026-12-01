package com.nhom10.tmdt.model;

import com.nhom10.tmdt.enums.ProductStatus;
import com.nhom10.tmdt.enums.ProductType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Formula;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.math.BigDecimal;
import java.util.List;

@Entity
@org.hibernate.annotations.DynamicUpdate
@Table(name="product")
@Getter
@Setter
@ToString
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Product {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    private String name;
    @Column(columnDefinition = "TEXT")
    private String description;


    @Column(name="min_price")
    private Double price;

    @Column(name="min_base_price")
    private Double minBasePrice;

    /** Giá nguyên liệu cho phối hương, độc lập với giá bán lẻ của các biến thể. */
    @Column(name = "mixing_price_per_ml", precision = 19, scale = 4)
    private BigDecimal mixingPricePerMl;

    @Column(name = "mixing_stock_ml", precision = 19, scale = 4)
    private BigDecimal mixingStockMl;

    @Column(name="total_sold")
    private Long totalSold;

    @Column(name="views")
    @Builder.Default
    private Long views = 0L;

    @Column(name="created_at")
    @CreationTimestamp
    private LocalDateTime createdAt ;

    @Column(name="updated_at")
    @UpdateTimestamp
    private LocalDateTime updatedAt;

    @Column(name="product_type")
    @Enumerated(EnumType.STRING)
    private ProductType productType;

    @OneToMany(mappedBy = "product")
    private List<ProductCustomItem> productCustomItems;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_custom_id")
    private ProductCustom productCustom;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name="category_id")
    private Category category;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name="factory_id")
    private Factory factory;

    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL)
    @BatchSize(size = 32)
    private List<ProductImage> productImages;

    // here
    @ManyToOne(fetch =  FetchType.LAZY)
    @JoinColumn(name="wish_list_id")
    private WishList wishList;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name="sale_id")
    private Sales sale;

    @OneToMany(mappedBy = "product")
    @BatchSize(size = 32)
    private List<ProductMil> productMils;

    @OneToMany(mappedBy = "product")
    @BatchSize(size = 32)
    private List<Review> reviews;

    @Enumerated(EnumType.STRING)
    @Builder.Default
    private ProductStatus status = ProductStatus.ACTIVE;
}
