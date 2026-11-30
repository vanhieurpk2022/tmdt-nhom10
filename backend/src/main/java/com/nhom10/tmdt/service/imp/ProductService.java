package com.nhom10.tmdt.service.imp;

import com.nhom10.tmdt.dto.product.*;
import com.nhom10.tmdt.enums.OrderStatus;
import com.nhom10.tmdt.enums.PaymentStatus;
import com.nhom10.tmdt.model.*;
import com.nhom10.tmdt.repo.CategoryRepository;
import com.nhom10.tmdt.repo.FactoryRepository;
import com.nhom10.tmdt.repo.OrderItemRepository;
import com.nhom10.tmdt.repo.ProductRepository;
import jakarta.persistence.criteria.*;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class ProductService {

    private static final int DEFAULT_HOME_PRODUCT_LIMIT = 4;
    private static final int MAX_HOME_PRODUCT_LIMIT = 12;
    private static final EnumSet<OrderStatus> EXCLUDED_SOLD_ORDER_STATUSES = EnumSet.of(
            OrderStatus.PENDING_PAYMENT, OrderStatus.CANCELLED, OrderStatus.RETURNED, OrderStatus.REFUNDED);
    private static final EnumSet<PaymentStatus> EXCLUDED_SOLD_PAYMENT_STATUSES = EnumSet.of(
            PaymentStatus.FAILED, PaymentStatus.REFUND_PENDING, PaymentStatus.REFUNDED);

    private final ProductRepository productRepo;
    private final CategoryRepository categoryRepo;
    private final FactoryRepository factoryRepo;
    private final OrderItemRepository orderItemRepo;
    private final PurchaseItemService purchases;
    private final ProductRecommendationService recommendationService;
    private final FrequentlyBoughtTogetherService boughtTogetherService;

    public ProductService(
            ProductRepository productRepo,
            CategoryRepository categoryRepo,
            FactoryRepository factoryRepo,
            OrderItemRepository orderItemRepo,
            PurchaseItemService purchases,
            ProductRecommendationService recommendationService,
            FrequentlyBoughtTogetherService boughtTogetherService
    ) {
        this.productRepo = productRepo;
        this.categoryRepo = categoryRepo;
        this.factoryRepo = factoryRepo;
        this.orderItemRepo = orderItemRepo;
        this.purchases = purchases;
        this.recommendationService = recommendationService;
        this.boughtTogetherService = boughtTogetherService;
    }

    // Lấy metadata cho sidebar
    public FilterMetaResponse getFilterMeta() {
        // Đếm sản phẩm theo category
        Map<Long, Long> catCount = productRepo.countByCategory().stream()
                .collect(Collectors.toMap(r -> (Long) r[0], r -> (Long) r[1]));

        List<CategoryDto> categories = categoryRepo.findAll().stream()
                .map(c -> new CategoryDto(c.getId(), c.getName(), catCount.getOrDefault(c.getId(), 0L)))
                .filter(c -> c.productCount() > 0)
                .toList();

        // Hiển thị cả xưởng mới chưa có sản phẩm trong bộ lọc.
        Map<Long, Long> facCount = productRepo.countByFactory().stream()
                .collect(Collectors.toMap(r -> (Long) r[0], r -> (Long) r[1]));

        List<FactoryDto> factories = factoryRepo.findAll().stream()
                .filter(f -> f.getFactoryStatus() == null || f.getFactoryStatus() == com.nhom10.tmdt.enums.FactoryStatus.ACTIVE)
                .map(f -> {
                    String avatarUrl = null;
                    if (f.getFactoryImages() != null && !f.getFactoryImages().isEmpty()) {
                        avatarUrl = f.getFactoryImages().stream()
                                .filter(img -> img.isAvatar() && img.getImageUrl() != null && !img.getImageUrl().isBlank())
                                .map(img -> img.getImageUrl())
                                .findFirst()
                                .orElse(f.getFactoryImages().get(0).getImageUrl());
                    }
                    return new FactoryDto(f.getId(), f.getName(), facCount.getOrDefault(f.getId(), 0L), avatarUrl);
                })
                .toList();

        return new FilterMetaResponse(categories, factories);
    }

    public List<CategoryDto> getFactoryCategories(Long factoryId) {
        if (!factoryRepo.existsById(factoryId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy xưởng");
        }
        return productRepo.findCategoriesByFactoryId(factoryId);
    }

    // Lọc & phân trang sản phẩm
    public ProductPageResponse filterProducts(ProductFilterRequest req) {
        Specification<Product> spec = buildSpec(req);

        // Thứ tự bán chạy phải dùng cùng một giá trị với totalSold hiển thị trên card.
        // Một số dữ liệu cũ chưa đồng bộ cột product.total_sold nên tổng hợp trực tiếp từ order_item.
        if ("bestseller".equalsIgnoreCase(req.sort())) {
            return filterBySales(spec, req);
        }

        Sort sort = buildSort(req.sort());
        Pageable pageable = PageRequest.of(req.page(), req.size(), sort);

        Page<Product> page = productRepo.findAll(spec, pageable);

        List<ProductCardResponse> cards = toCards(page.getContent());

        return new ProductPageResponse(cards, page.getTotalElements(), page.getTotalPages(), page.getNumber());
    }

    // Product sections for the home page
    public List<ProductCardResponse> getNewestProducts(Integer limit) {
        List<Product> products = productRepo.findAll().stream().filter(RecommendationEligibility::isPublic)
                .sorted(Comparator.comparing(Product::getId).reversed()).limit(normalizeHomeProductLimit(limit))
                .toList();
        return toCards(products);
    }

    public List<ProductCardResponse> getBestSellerProducts(Integer limit) {
        int productLimit = normalizeHomeProductLimit(limit);
        Map<Long, Long> soldMap = loadSoldMap();
        return productRepo.findAll().stream()
                .filter(RecommendationEligibility::isPublic)
                .sorted((left, right) -> compareBySales(left, right, soldMap))
                .limit(productLimit)
                .map(p -> toCard(p, soldMap))
                .toList();
    }

    public List<ProductCardResponse> getMostViewedProducts(Integer limit) {
        List<Product> products = productRepo.findAll().stream().filter(RecommendationEligibility::isPublic)
                .sorted(Comparator.comparingLong((Product p) -> p.getViews() == null ? 0 : p.getViews()).reversed())
                .limit(normalizeHomeProductLimit(limit))
                .toList();
        return toCards(products);
    }

    /**
     * Đọc dữ liệu hiện tại, vector hóa TF-IDF và xếp hạng bằng Cosine Similarity.
     */
    public List<ProductCardResponse> getSimilarProducts(Long productId, Integer limit) {
        Product target = productRepo.findById(productId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm với id: " + productId));

        List<Product> similar = recommendationService.findSimilarProducts(
                target, productRepo.findAll(), normalizeHomeProductLimit(limit));

        return toCards(similar);
    }

    /**
     * Gợi ý mua kèm từ luật kết hợp đủ support, confidence và lift.
     * Không đủ lịch sử mua chung thì trả danh sách rỗng.
     */
    public List<ProductCardResponse> getBoughtTogetherProducts(Long productId, Integer limit) {
        if (productRepo.findById(productId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm với id: " + productId);
        }
        int topK = normalizeHomeProductLimit(limit);
        List<Product> result = boughtTogetherService.findBoughtTogether(productId, topK);
        return toCards(result);
    }

    private ProductPageResponse filterBySales(Specification<Product> spec, ProductFilterRequest req) {
        Map<Long, Long> soldMap = loadSoldMap();
        List<Product> filteredProducts = productRepo.findAll(spec).stream()
                .sorted((left, right) -> compareBySales(left, right, soldMap))
                .toList();

        int page = Math.max(req.page(), 0);
        int size = req.size() > 0 ? req.size() : 12;
        int fromIndex = Math.min(page * size, filteredProducts.size());
        int toIndex = Math.min(fromIndex + size, filteredProducts.size());

        List<ProductCardResponse> cards = filteredProducts.subList(fromIndex, toIndex).stream()
                .map(p -> toCard(p, soldMap))
                .toList();
        int totalPages = (int) Math.ceil((double) filteredProducts.size() / size);

        return new ProductPageResponse(cards, filteredProducts.size(), totalPages, page);
    }

    private int compareBySales(Product left, Product right, Map<Long, Long> soldMap) {
        int salesComparison = Long.compare(resolveTotalSold(right, soldMap), resolveTotalSold(left, soldMap));
        if (salesComparison != 0) {
            return salesComparison;
        }

        Long leftId = left.getId();
        Long rightId = right.getId();
        return Long.compare(rightId == null ? 0 : rightId, leftId == null ? 0 : leftId);
    }

    private int normalizeHomeProductLimit(Integer limit) {
        if (limit == null || limit <= 0) {
            return DEFAULT_HOME_PRODUCT_LIMIT;
        }
        return Math.min(limit, MAX_HOME_PRODUCT_LIMIT);
    }

    // Build JPA Specification từ filter request
    private Specification<Product> buildSpec(ProductFilterRequest req) {
        return ProductPublication.publicProducts().and((root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            // Tìm trên toàn bộ sản phẩm trước khi đếm và phân trang, không lọc trên một trang mẫu.
            if (!req.keyword().isBlank()) {
                String normalized = java.text.Normalizer.normalize(req.keyword(), java.text.Normalizer.Form.NFD)
                        .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replace('đ', 'd');
                var factory = root.join("factory", JoinType.LEFT);
                var category = root.join("category", JoinType.LEFT);
                List<Expression<String>> fields = List.of(root.get("name"), root.get("description"),
                        factory.get("name"), category.get("name"));
                List<Expression<String>> searchable = fields.stream()
                        .map(field -> cb.function("replace", String.class, cb.lower(cb.coalesce(field, "")),
                                cb.literal("đ"), cb.literal("d"))).toList();
                for (String word : normalized.split("\\s+")) {
                    String pattern = "%" + word.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
                    Predicate[] matches = searchable.stream().map(field -> cb.like(field, pattern, '!')).toArray(Predicate[]::new);
                    predicates.add(cb.or(matches));
                }
            }

            // Lọc theo danh mục
            if (req.categoryIds() != null && !req.categoryIds().isEmpty()) {
                predicates.add(root.get("category").get("id").in(req.categoryIds()));
            }

            // Lọc theo gian hàng
            if (req.factoryIds() != null && !req.factoryIds().isEmpty()) {
                predicates.add(root.get("factory").get("id").in(req.factoryIds()));
            }

            Subquery<Double> variantPrice = query.subquery(Double.class);
            Root<ProductMil> variant = variantPrice.from(ProductMil.class);
            Expression<Double> listedPrice = cb.coalesce(variant.<Double>get("basePrice"), variant.<Double>get("price"));
            variantPrice.select(cb.min(listedPrice)).where(
                    cb.equal(variant.get("product"), root), cb.isTrue(variant.get("isActive")),
                    cb.greaterThan(variant.get("mil"), 0), cb.ge(variant.get("stockQuantity"), 0), cb.greaterThan(listedPrice, 0.0));
            Expression<Double> productPrice = cb.coalesce(variantPrice,
                    cb.coalesce(root.<Double>get("minBasePrice"), root.<Double>get("price")));
            if (req.minPrice() != null) {
                predicates.add(cb.greaterThanOrEqualTo(productPrice, req.minPrice()));
            }
            if (req.maxPrice() != null) {
                predicates.add(cb.lessThanOrEqualTo(productPrice, req.maxPrice()));
            }
            if (query.getResultType() != Long.class) {
                if ("price-asc".equals(req.sort())) query.orderBy(cb.asc(productPrice), cb.asc(root.get("id")));
                if ("price-desc".equals(req.sort())) query.orderBy(cb.desc(productPrice), cb.asc(root.get("id")));
            }

            // Lọc theo rating trung bình
            if (req.minRating() != null) {
                // Subquery: AVG(review.rating) cho product này
                Subquery<Double> ratingSubquery = query.subquery(Double.class);
                Root<Review> reviewRoot = ratingSubquery.from(Review.class);
                ratingSubquery.select(cb.avg(reviewRoot.get("rating")))
                        .where(cb.equal(reviewRoot.get("product"), root));
                predicates.add(cb.greaterThanOrEqualTo(ratingSubquery, (double) req.minRating()));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        });
    }

    // Build Sort từ tham số sort
    private Sort buildSort(String sort) {
        if (sort == null) return Sort.by(Sort.Direction.ASC, "id");
        return switch (sort) {
            case "newest"     -> Sort.by(Sort.Direction.DESC, "createdAt", "id");
            case "views", "most-viewed" -> Sort.by(Sort.Direction.DESC, "views", "id");
            case "price-asc", "price-desc" -> Sort.unsorted();
            default           -> Sort.by(Sort.Direction.ASC, "id"); // popular / mặc định: ID tăng dần
        };
    }

    private Map<Long, Long> loadSoldMap() {
        return toSoldMap(orderItemRepo.sumSoldGroupedByProduct(
                EXCLUDED_SOLD_ORDER_STATUSES, EXCLUDED_SOLD_PAYMENT_STATUSES));
    }

    private Map<Long, Long> loadSoldMap(Collection<Product> products) {
        if (products == null || products.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Long> ids = products.stream()
                .map(Product::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return Collections.emptyMap();
        }
        return toSoldMap(orderItemRepo.sumSoldByProductIds(
                ids, EXCLUDED_SOLD_ORDER_STATUSES, EXCLUDED_SOLD_PAYMENT_STATUSES));
    }

    private Map<Long, Long> toSoldMap(List<Object[]> rows) {
        Map<Long, Long> result = new HashMap<>();
        for (Object[] row : rows) {
            if (row[0] instanceof Number id && row[1] instanceof Number qty) {
                result.put(id.longValue(), qty.longValue());
            }
        }
        return result;
    }

    /**
     * Dùng chung cho xếp hạng và số liệu hiển thị trên card.
     * Tổng hợp số lượng từ order_item hợp lệ để luôn khớp đơn hàng thực tế, giữ giá trị total_sold cũ nếu lớn hơn.
     */
    private long resolveTotalSold(Product product, Map<Long, Long> soldMap) {
        long fromOrders = product.getId() != null ? soldMap.getOrDefault(product.getId(), 0L) : 0L;
        long stored = (product.getTotalSold() != null && product.getTotalSold() > 0) ? product.getTotalSold() : 0L;
        return Math.max(fromOrders, stored);
    }

    public List<ProductCardResponse> toCards(Collection<Product> products) {
        if (products == null || products.isEmpty()) {
            return List.of();
        }
        Map<Long, Long> soldMap = loadSoldMap(products);
        return products.stream().map(p -> toCard(p, soldMap)).toList();
    }

    // Chuyển Product entity sang DTO ProductCardResponse
    public ProductCardResponse toCard(Product p) {
        return toCard(p, loadSoldMap(List.of(p)));
    }

    private ProductCardResponse toCard(Product p, Map<Long, Long> soldMap) {
        // Ảnh thumbnail: ưu tiên ảnh đánh dấu isThumbnail, fallback ảnh đầu tiên
        String thumbnail = null;
        if (p.getProductImages() != null && !p.getProductImages().isEmpty()) {
            thumbnail = p.getProductImages().stream()
                    .filter(img -> img.isThumbnail() && img.getImageUrl() != null && !img.getImageUrl().isBlank())
                    .map(ProductImage::getImageUrl)
                    .findFirst()
                    .orElse(p.getProductImages().get(0).getImageUrl());
        }

        // Rating trung bình
        double avgRating = 0;
        if (p.getReviews() != null && !p.getReviews().isEmpty()) {
            avgRating = p.getReviews().stream()
                    .mapToInt(Review::getRating).average().orElse(0);
        }

        // Tổng số đã bán
        long totalSold = resolveTotalSold(p, soldMap);

        // Tình trạng kho: tổng stockQuantity từ tất cả ProductMil
        int totalStock = 0;
        if (p.getProductMils() != null) {
            totalStock = p.getProductMils().stream()
                    .filter(RecommendationEligibility::isAvailableVariant)
                    .mapToInt(ProductMil::getStockQuantity).sum();
        }
        String stockStatus = totalStock > 10 ? "Còn hàng" : totalStock > 0 ? "Sắp hết" : "Hết hàng";

        Double fallbackPrice = p.getMinBasePrice() != null ? p.getMinBasePrice() : p.getPrice();
        Double displayPrice = p.getProductMils() == null ? fallbackPrice : p.getProductMils().stream()
                .filter(ProductPublication::isConfiguredVariant).map(purchases::price).filter(price -> price > 0)
                .min(Double::compareTo).orElse(fallbackPrice);

        return new ProductCardResponse(
                p.getId(),
                p.getName(),
                p.getDescription(),
                p.getFactory() != null ? p.getFactory().getName() : null,
                displayPrice,
                Math.round(avgRating * 10.0) / 10.0,
                totalSold,
                stockStatus,
                thumbnail,
                p.getViews() != null ? p.getViews() : 0L
        );
    }

    @Transactional
    public ProductDetailResponse getProductDetail(Long id) {
        Product p = productRepo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm với id: " + id));
        if (p.getProductType() != com.nhom10.tmdt.enums.ProductType.CUSTOM && !ProductPublication.isPublic(p)
                || p.getStatus() != null && p.getStatus() != com.nhom10.tmdt.enums.ProductStatus.ACTIVE
                || p.getFactory() != null && p.getFactory().getFactoryStatus() != null
                && p.getFactory().getFactoryStatus() != com.nhom10.tmdt.enums.FactoryStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sản phẩm hiện chưa mở bán");
        }

        long currentViews = (p.getViews() != null ? p.getViews() : 0L) + 1L;
        p.setViews(currentViews);
        productRepo.save(p);

        // Danh sách đường dẫn hình ảnh chi tiết của sản phẩm
        List<String> imageUrls = (p.getProductImages() != null && !p.getProductImages().isEmpty())
                ? p.getProductImages().stream().map(ProductImage::getImageUrl).filter(Objects::nonNull).toList()
                : Collections.emptyList();

        // Tính điểm đánh giá trung bình và tổng số đánh giá
        double avgRating = 0;
        int reviewCount = 0;
        if (p.getReviews() != null && !p.getReviews().isEmpty()) {
            reviewCount = p.getReviews().size();
            avgRating = p.getReviews().stream()
                    .mapToInt(Review::getRating).average().orElse(0);
        }

        // Tính tổng số lượng đã bán
        long totalSold = resolveTotalSold(p, loadSoldMap(List.of(p)));

        // Danh sách các variant dung tích (10ml, 50ml, ...) sắp xếp tăng dần
        List<ProductMilResponse> variants = (p.getProductMils() != null)
                ? p.getProductMils().stream()
                        .sorted(Comparator.comparingInt(ProductMil::getMil))
                        .map(m -> new ProductMilResponse(
                                m.getId(),
                                m.getMil(),
                                purchases.price(m),
                                m.getStockQuantity(),
                                m.isActive()
                        ))
                        .toList()
                : Collections.emptyList();

        // Tính tổng tồn kho và xác định trạng thái kho hàng
        long totalStock = variants.stream()
                .mapToLong(ProductMilResponse::stockQuantity)
                .sum();
        String stockStatus = totalStock > 10 ? "Còn hàng" : totalStock > 0 ? "Sắp hết" : "Hết hàng";

        // Danh sách đánh giá sản phẩm sắp xếp theo thời gian mới nhất
        List<ReviewResponse> reviews = (p.getReviews() != null)
                ? p.getReviews().stream()
                        .sorted((r1, r2) -> {
                            if (r1.getCreatedAt() == null) return 1;
                            if (r2.getCreatedAt() == null) return -1;
                            return r2.getCreatedAt().compareTo(r1.getCreatedAt());
                        })
                        .map(r -> new ReviewResponse(
                                r.getId(),
                                r.getRating(),
                                r.getComment(),
                                r.getUser() != null
                                        ? (r.getUser().getFullname() != null && !r.getUser().getFullname().isBlank()
                                                ? r.getUser().getFullname()
                                                : r.getUser().getUsername())
                                        : "Khách hàng",
                                r.getCreatedAt()
                        ))
                        .toList()
                : Collections.emptyList();

        return new ProductDetailResponse(
                p.getId(),
                p.getName(),
                p.getDescription(),
                p.getCategory() != null ? p.getCategory().getName() : null,
                p.getFactory() != null ? p.getFactory().getName() : null,
                p.getFactory() != null ? p.getFactory().getAddress() : null,
                Math.round(avgRating * 10.0) / 10.0,
                totalSold,
                reviewCount,
                totalStock,
                stockStatus,
                imageUrls,
                variants,
                reviews,
                currentViews
        );
    }

    @jakarta.annotation.PostConstruct
    @Transactional
    public void initViewsIfNull() {
        try {
            List<Product> products = productRepo.findAll();
            boolean changed = false;
            for (Product p : products) {
                if (p.getViews() == null || p.getViews() == 0L) {
                    long baseSold = p.getTotalSold() != null && p.getTotalSold() > 0 ? p.getTotalSold() : 15L;
                    long initialViews = Math.max(60L, baseSold * 5 + (p.getId() != null ? (p.getId() * 37) % 250 : 20));
                    p.setViews(initialViews);
                    changed = true;
                }
            }
            if (changed) {
                productRepo.saveAll(products);
            }
        } catch (Exception ignored) {
        }
    }
}
