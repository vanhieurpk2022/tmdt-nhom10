package com.nhom10.tmdt.service.factory;

import com.nhom10.tmdt.config.AppException;
import com.nhom10.tmdt.dto.factory.*;
import com.nhom10.tmdt.enums.*;
import com.nhom10.tmdt.model.*;
import com.nhom10.tmdt.repo.*;
import com.nhom10.tmdt.service.imp.ProductPublication;
import com.nhom10.tmdt.service.imp.CustomScentPricing;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;


import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Comparator;

@Service
@RequiredArgsConstructor
public class FactoryDashboardServiceImp implements FactoryDashboardService {
    private final com.nhom10.tmdt.security.FactoryAccess access;
    private final OrderRepository orderRepository;
    private final ReviewRepository reviewRepository;
    private final RefundRepository refundRepository;
    private final OrderItemRepository orderItemRepository;
    private final UserRepository userRepository;
    private final ProductRepository productRepository;
    private final ProductMilRepository productMilRepository;
    private final CategoryRepository categoryRepository;
    private final ProductImageRepository productImageRepository;
    private final ProductCustomRepository productCustomRepository;
    private final ProductCustomItemRepository productCustomItemRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final FactoryRepository factoryRepository;
    private final FactoryImageRepository factoryImageRepository;

    public DashboardOverviewResponse getOverview(String email) {
        User user = userRepository.findByEmail(email).orElseThrow( () -> new AppException(ErrorCode.NOT_FOUND));
        Long factoryId = user.getFactory().getId();
        LocalDateTime from = LocalDateTime.now()
                .minusDays(30);

        // =========================
        // SUMMARY
        // =========================

        int newOrders = (int) orderRepository
                .countByFactoryIdAndStatus(
                        factoryId,
                        OrderStatus.PENDING
                );

        List<Object[]> deliveryStats =
                orderRepository.countDeliveryStats(factoryId, from);

        long deliveredOrders = 0;
        long onTimeOrders = 0;

        if (!deliveryStats.isEmpty()) {
            Object[] row = deliveryStats.get(0);

            deliveredOrders = row[0] != null
                    ? ((Number) row[0]).longValue()
                    : 0;

            onTimeOrders = row[1] != null
                    ? ((Number) row[1]).longValue()
                    : 0;
        }

        double onTimeDeliveryRate = deliveredOrders == 0
                ? 0
                : (double) onTimeOrders / deliveredOrders * 100;

        // Review
        Double ratingAverage =
                reviewRepository.findAverageRatingByFactoryId(factoryId);

        long ratingCount =
                reviewRepository.countByFactoryId(factoryId);

        // Dispute
        long openDisputes =
                refundRepository.countOpenByFactoryId(factoryId);


        DashboardOverviewResponse.Summary summary =
                new DashboardOverviewResponse.Summary(
                        newOrders,
                        onTimeDeliveryRate,
                        ratingAverage != null ? ratingAverage : 0,
                        (int) ratingCount,
                        (int) openDisputes
                );


        // =========================
        // CANCELLATION
        // =========================

        long totalOrders =
                orderRepository.countByFactoryId(factoryId, from);

        List<Object[]> cancelledData =
                orderRepository.countCancelledGroupByReason(
                        factoryId,
                        from
                );

        long cancelledOrders = cancelledData.stream()
                .mapToLong(row ->
                        ((Number) row[1]).longValue()
                )
                .sum();

        double cancellationRate = totalOrders == 0
                ? 0
                : (double) cancelledOrders / totalOrders * 100;

        List<DashboardOverviewResponse.ReasonCount> reasons =
                cancelledData.stream()
                        .map(row -> new DashboardOverviewResponse.ReasonCount(
                                (CancelReason) row[0],
                                ((Number) row[1]).longValue()
                        ))
                        .toList();

        // Ví dụ giới hạn tỷ lệ hủy là 10%
        double cancellationLimit = 10.0;

        DashboardOverviewResponse.Cancellation cancellation =
                new DashboardOverviewResponse.Cancellation(
                        cancellationRate,
                        cancellationLimit,
                        reasons
                );


        // =========================
        // REVENUE
        // =========================

        long totalRevenue =
                orderRepository.sumRevenueByFactoryId(
                        factoryId,
                        from
                );

        List<DashboardOverviewResponse.AmountItem> breakdown =
                List.of(
                        new DashboardOverviewResponse.AmountItem(
                                RevenueType.TOTAL,
                                totalRevenue
                        )
                );

        DashboardOverviewResponse.Revenue revenue =
                new DashboardOverviewResponse.Revenue(
                        totalRevenue,
                        breakdown
                );


        // =========================
        // RESPONSE
        // =========================

        return new DashboardOverviewResponse(
                summary,
                cancellation,
                revenue
        );
    }

    @Override
    public List<FactoryOrderDashBoardResponse> factoryGetUser(String email) {
        User user = userRepository.findByEmail(email).orElseThrow( () -> new AppException(ErrorCode.NOT_FOUND));

        if (user.getFactory() == null) {
            throw new AppException(ErrorCode.NOT_FOUND);
        }
        Long factoryId = user.getFactory().getId();
        List<Order> orders = orderRepository.findLatestOrders(
                factoryId,
                PageRequest.of(0, 5)
        );

        List<FactoryOrderDashBoardResponse> res = new ArrayList<>();
        for(Order o : orders) {
            int cnt = o.getOrderItems().size();
            res.add(new FactoryOrderDashBoardResponse(
                    o.getId(),
                    o.getExpectedDeliveryAt() == null ? null : o.getExpectedDeliveryAt().toString(),
                    o.getUser().getFullname(),
                    cnt,
                    o.getTotalPrice(),
                    o.getNote(),
                    o.getStatus()));

        }
        return res;
    }

    @Override
    public List<FactoryChartOrderResponse> getChartOrders(String email, LocalDate from, LocalDate to) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND));

        if (user.getFactory() == null) {
            throw new AppException(ErrorCode.NOT_FOUND);
        }
        Long factoryId = user.getFactory().getId();

        LocalDate effectiveFrom = from != null ? from : LocalDate.of(2000, 1, 1);
        LocalDate effectiveTo = to != null ? to : LocalDate.now();
        if (effectiveFrom.isAfter(effectiveTo)) {
            return List.of();
        }

        LocalDateTime fromDateTime = effectiveFrom.atStartOfDay();
        LocalDateTime toDateTime = effectiveTo.atTime(23, 59, 59, 999_999_999);

        List<Order> orders = orderRepository.findOrdersByFactoryIdAndDateRange(
                factoryId, fromDateTime, toDateTime);

        List<FactoryChartOrderResponse> res = new ArrayList<>();
        for (Order o : orders) {
            int totalQty = 0;
            double factoryTotal = 0;
            if (o.getOrderItems() != null) {
                for (OrderItem it : o.getOrderItems()) {
                    if (it.getProduct() != null && it.getProduct().getFactory() != null
                            && factoryId.equals(it.getProduct().getFactory().getId())) {
                        totalQty += it.getQuantity();
                        factoryTotal += it.getQuantity() * it.getUnitPrice();
                    }
                }
            }
            res.add(new FactoryChartOrderResponse(
                    o.getId(),
                    o.getCreatedAt() != null ? o.getCreatedAt().toString() : "",
                    totalQty > 0 ? totalQty : 1,
                    factoryTotal,
                    o.getStatus()));
        }
        return res;
    }

    @Override
    public List<FactoryOrderStatusCount> getOrderStatusCounts(String email) {
        return getOrderStatusCounts(email, null, null);
    }

    @Override
    public List<FactoryOrderStatusCount> getOrderStatusCounts(String email, LocalDate from, LocalDate to) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND));

        if (user.getFactory() == null) {
            throw new AppException(ErrorCode.NOT_FOUND);
        }
        Long factoryId = user.getFactory().getId();

        List<Object[]> rows;
        if (from != null || to != null) {
            LocalDate effectiveFrom = from != null ? from : LocalDate.of(2000, 1, 1);
            LocalDate effectiveTo = to != null ? to : LocalDate.now();
            if (effectiveFrom.isAfter(effectiveTo)) {
                return List.of();
            }
            rows = orderRepository.countOrdersGroupByStatusInDateRange(
                    factoryId,
                    effectiveFrom.atStartOfDay(),
                    effectiveTo.atTime(23, 59, 59, 999_999_999)
            );
        } else {
            rows = orderRepository.countOrdersGroupByStatus(factoryId);
        }

        List<FactoryOrderStatusCount> res = new ArrayList<>();
        for (Object[] r : rows) {
            if (r[0] != null) {
                OrderStatus st = (OrderStatus) r[0];
                long cnt = ((Number) r[1]).longValue();
                res.add(new FactoryOrderStatusCount(st, cnt));
            }
        }
        return res;
    }

    @Override
    @Transactional(readOnly = true)
    public FactoryProductResponse factoryProductRes(String email) {
        User user = userRepository.findByEmail(email).orElseThrow(()->new AppException(ErrorCode.NOT_FOUND));
        Long factoryId = user.getFactory().getId();
        List<FactoryProductItem> rawProducts = productRepository.getProducts(factoryId);

        List<FactoryProductItem> products = new ArrayList<>();
        for (FactoryProductItem item : rawProducts) {
            if (item.type() == ProductType.CUSTOM) {
                Long customStock = calculateCustomProductStock(item.id());
                products.add(new FactoryProductItem(
                        item.id(),
                        item.name(),
                        customStock,
                        item.sold(),
                        item.status(),
                        item.type(),
                        item.createdAt(),
                        item.category(),
                        item.thumbnailUrl(),
                        item.mixingPricePerMl(),
                        item.mixingStockMl()
                ));
            } else {
                products.add(item);
            }
        }

        long totalProducts = products.size();
        long forSale = products.stream().filter(p -> p.status() == ProductStatus.ACTIVE).count();
        long outOfStock = products.stream().filter(p -> p.stock() == null || p.stock() <= 0).count();
        long totalSold = products.stream().mapToLong(p -> p.sold() != null ? p.sold() : 0L).sum();

        FactoryProductStats stats = new FactoryProductStats(totalProducts, forSale, outOfStock, totalSold);

        return new FactoryProductResponse(stats, products);
    }

    /**
     * Tồn kho khả dụng của sản phẩm custom là lấy Min tồn kho của các sản phẩm có trong product_custom đó.
     */
    private Long calculateCustomProductStock(Long customProductId) {
        Product product = productRepository.findById(customProductId).orElse(null);
        access.product(product);
        if (product == null || product.getProductCustom() == null) {
            return 0L;
        }

        if (product.getProductCustom().getItems() == null || product.getProductCustom().getItems().isEmpty()) {
            return 0L;
        }
        try {
            return (long) CustomScentPricing.maxQuantity(product);
        } catch (org.springframework.web.server.ResponseStatusException invalidRecipe) {
            return 0L;
        }
    }

    @Override
    public List<FactoryVariantRes> getProductMil(Long productId) {
        access.product(productRepository.findById(productId).orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND_PRODUCT)));
        List<ProductMil> productMil = productMilRepository.findByProductId(productId);
        List<FactoryVariantRes> variantRes =  new ArrayList<>();
        for(ProductMil p: productMil){
            Product productName = productRepository.findById(productId).orElseThrow(()->new AppException(ErrorCode.NOT_FOUND));
            variantRes.add(new FactoryVariantRes(p.getId(),productName.getName(),p.getMil(),p.getPrice(),p.getBasePrice(),p.getStockQuantity(),p.isActive()));
        }
        return variantRes;
    }

    @Override
    @Transactional
    public FactoryProductModalResponse createProduct(FactoryProductModalRequest request, String email) {
            User user = userRepository.findByEmail(email).orElseThrow(()->new AppException(ErrorCode.NOT_FOUND));
        Category category = categoryRepository.findById(request.categoryId()).orElseThrow(()->new AppException(ErrorCode.NOT_FOUND));

        ProductType type = request.type() != null ? request.type() : ProductType.NORMAL;
        ProductStatus status = type == ProductType.NORMAL ? ProductStatus.DRAFT
                : request.status() != null ? request.status() : ProductStatus.ACTIVE;

        Product p = Product.builder()
                    .factory(user.getFactory())
                    .name(request.name())
                    .category(category)
                    .productType(type)
                    .status(status)
                    .description(request.description())
                    .mixingPricePerMl(type == ProductType.NORMAL ? CustomScentPricing.validateMixingPrice(request.mixingPricePerMl()) : null)
                    .mixingStockMl(type == ProductType.NORMAL ? CustomScentPricing.validateMixingStock(request.mixingStockMl()) : null)
                    .build();

        if (type == ProductType.CUSTOM) {
            ProductCustom pc = ProductCustom.builder()
                    .name(request.name())
                    .factory(user.getFactory())
                    .notes(request.description())
                    .price(0.0)
                    .totalVolumeMl(0.0)
                    .bottleType("Tiêu chuẩn")
                    .build();
            ProductCustom savedPc = productCustomRepository.save(pc);
            p.setProductCustom(savedPc);
        }

        Product saved = productRepository.save(p);

        List<String> urls = request.imageUrls() == null
                ? List.of()
                : Arrays.asList(request.imageUrls());

        List<ProductImage> images = new ArrayList<>();
        for (int i = 0; i < urls.size(); i++) {
            images.add(ProductImage.builder()
                    .product(saved)
                    .imageUrl(urls.get(i))
                    .isThumbnail(i == 0)
                    .build());
        }
        productImageRepository.saveAll(images);

        return FactoryProductModalResponse.builder()
                .id(saved.getId())
                .name(saved.getName())
                .categoryId(category.getId())
                .type(saved.getProductType())
                .status(saved.getStatus())
                .description(saved.getDescription())
                .imageUrls(request.imageUrls())
                .mixingPricePerMl(saved.getMixingPricePerMl())
                .mixingStockMl(saved.getMixingStockMl())
                .build();
    }

    @Override
    // imageid
    public void updateThumbnail(Long id, Long productId) {
        access.product(productRepository.findById(productId).orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND_PRODUCT)));
        List<ProductImage> productImage = productImageRepository.findByProductId(productId);
        if (productImage.stream().noneMatch(image -> image.getId().equals(id))) throw new AppException(ErrorCode.NOT_FOUND);
        productImage.forEach((p)->p.setThumbnail(p.getId().equals(id)));
        productImageRepository.saveAll(productImage);
    }

    @Override
    @Transactional
    public void deleteThumbnail(Long id) {
        ProductImage image = productImageRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND));
        access.image(image);
        if(image.isThumbnail()){
            throw new AppException(ErrorCode.CANNOT_DELETE_THUMBNAIL);
        }
        productImageRepository.delete(image);    }

    @Override
    @Transactional
    public void updateFactoryProductMil(Long milId, FactoryVariantRequest request) {
        ProductMil productMil = productMilRepository.findById(milId).orElseThrow(()->new AppException(ErrorCode.NOT_FOUND));
        access.variant(productMil);
        ProductPublication.validateVariant(request.mil(), request.price(), request.basePrice(), request.stockQuantity());
        productMil.setBasePrice(request.basePrice());
        productMil.setMil(request.mil());
        productMil.setStockQuantity(request.stockQuantity());
        productMil.setPrice(request.price());
        productMilRepository.save(productMil);
    }

    @Override
    @Transactional(readOnly = true)
    public FactoryProductEditRes getProductEdit(Long productId) {
        Product p = productRepository.findById(productId).orElseThrow(()->new AppException(ErrorCode.NOT_FOUND_PRODUCT));
        access.product(p);
        String category = p.getCategory() == null ? "" : p.getCategory().getName();

        List<String> imageUrls = productImageRepository.findByProductId(productId).stream()
                .map(ProductImage::getImageUrl).filter(java.util.Objects::nonNull).toList();
        return new FactoryProductEditRes(p.getId(), p.getName(), category, p.getProductType(), p.getStatus(),
                p.getDescription(), p.getMixingPricePerMl(), imageUrls, p.getMixingStockMl());
    }

    @Override
    @Transactional
    public void changeStatusProductMils(Long milId) {
        ProductMil productMil = productMilRepository.findById(milId).orElseThrow(()->new AppException(ErrorCode.NOT_FOUND));
        access.variant(productMil);
        productMil.setActive(!productMil.isActive());
    }

    @Override
    @Transactional
    public void updateProductEdit(Long id, FactoryProductEditRequest request) {
        Product p = productRepository.findById(id).orElseThrow(()->new AppException(ErrorCode.NOT_FOUND_PRODUCT));
        access.product(p);
        if (request.mixingStockMl() != null) {
            p = productRepository.lockById(id).orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND_PRODUCT));
        }
        ProductType type = request.type() != null ? request.type() : p.getProductType();
        var mixingPrice = type != ProductType.CUSTOM ? CustomScentPricing.validateMixingPrice(request.mixingPricePerMl()) : null;
        var mixingStock = type != ProductType.CUSTOM ? CustomScentPricing.validateMixingStock(
                request.mixingStockMl() == null ? p.getMixingStockMl() : request.mixingStockMl()) : null;
        p.setMixingPricePerMl(mixingPrice);
        p.setMixingStockMl(mixingStock);
        p.setDescription(request.description());
        if (request.category() != null && !request.category().isBlank()) {
            Category category = categoryRepository.findByName(request.category());
            if (category == null) throw new AppException(ErrorCode.NOT_FOUND_CATEGORY);
            p.setCategory(category);
        }
        p.setName(request.name());
        p.setProductType(type);

        if (request.imageUrls() != null && type != ProductType.CUSTOM) syncProductImages(p, request.imageUrls());
        productRepository.save(p);
    }

    private void syncProductImages(Product product, String[] requestedUrls) {
        var urls = new java.util.LinkedHashSet<String>();
        for (String url : requestedUrls) {
            if (url != null && !url.isBlank()) urls.add(url.trim());
        }
        List<ProductImage> current = productImageRepository.findByProductId(product.getId());
        String thumbnail = current.stream().filter(ProductImage::isThumbnail).map(ProductImage::getImageUrl)
                .filter(urls::contains).findFirst().orElse(urls.stream().findFirst().orElse(null));
        List<ProductImage> kept = new ArrayList<>();
        for (String url : urls) {
            ProductImage image = current.stream().filter(i -> url.equals(i.getImageUrl())).findFirst()
                    .orElseGet(() -> ProductImage.builder().product(product).imageUrl(url).build());
            image.setThumbnail(url.equals(thumbnail));
            kept.add(image);
        }
        productImageRepository.deleteAll(current.stream().filter(image -> kept.stream().noneMatch(k -> k == image)).toList());
        productImageRepository.saveAll(kept);
        product.setProductImages(kept);
    }

    @Override
    @Transactional
    public void changeStatusProducts(Long id, ChangeStatusProduct req) {
        Product product = productRepository.findById(id).orElseThrow(()->new AppException(ErrorCode.NOT_FOUND_PRODUCT));
        access.product(product);
        if (req.status() == null) throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.BAD_REQUEST, "Vui lòng chọn trạng thái sản phẩm");
        if (req.status() == ProductStatus.ACTIVE) ProductPublication.requireReadyToPublish(product);
        product.setStatus(req.status());
    }

    @Override
    public void DeleteProduct(Long id) {
        access.product(productRepository.findById(id).orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND_PRODUCT)));
        Product product = productRepository.findById(id).orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND_PRODUCT));
        product.setStatus(ProductStatus.INACTIVE);
        productRepository.save(product);
    }

    @Override
    @Transactional
    public FactoryCustomRecipeDto getCustomRecipe(Long productId) {
        Product p = productRepository.findById(productId)
                .orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND_PRODUCT));
        access.product(p);

        // Nếu sản phẩm CUSTOM chưa có ProductCustom, tự tạo và liên kết
        if (p.getProductType() == ProductType.CUSTOM && p.getProductCustom() == null) {
            ProductCustom pc = ProductCustom.builder()
                    .name(p.getName())
                    .factory(p.getFactory())
                    .notes(p.getDescription())
                    .price(p.getPrice() != null ? p.getPrice() : 0.0)
                    .totalVolumeMl(0.0)
                    .bottleType("Tiêu chuẩn")
                    .build();
            ProductCustom savedPc = productCustomRepository.save(pc);
            p.setProductCustom(savedPc);
            productRepository.save(p);
        }

        ProductCustom pc = p.getProductCustom();
        if (pc == null) {
            return new FactoryCustomRecipeDto(null, null, null, "", List.of());
        }

        List<ProductCustomItem> items = productCustomItemRepository.findByProductCustomId(pc.getId());
        List<FactoryCustomRecipeDto.Item> itemDtos = items.stream().map(item ->
                new FactoryCustomRecipeDto.Item(
                        item.getId(),
                        item.getProduct() != null ? item.getProduct().getId() : null,
                        item.getProduct() != null ? item.getProduct().getName() : "",
                        item.getPercentage(),
                        item.getVolumeM1(),
                        item.getNote()
                )
        ).toList();

        return new FactoryCustomRecipeDto(pc.getId(), pc.getBottleType(), pc.getLabelDesign(), pc.getNotes(), itemDtos);
    }

    @Override
    @Transactional
    public FactoryCustomRecipeDto saveCustomRecipe(Long productId, FactoryCustomRecipeSaveRequest request) {
        Product p = productRepository.findById(productId)
                .orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND_PRODUCT));
        access.product(p);

        // Đảm bảo ProductCustom tồn tại
        if (p.getProductCustom() == null) {
            ProductCustom pc = ProductCustom.builder()
                    .name(p.getName())
                    .factory(p.getFactory())
                    .notes(request.notes())
                    .price(p.getPrice() != null ? p.getPrice() : 0.0)
                    .totalVolumeMl(0.0)
                    .bottleType("Tiêu chuẩn")
                    .build();
            ProductCustom savedPc = productCustomRepository.save(pc);
            p.setProductCustom(savedPc);
            productRepository.save(p);
        }

        ProductCustom pc = p.getProductCustom();
        double recipeVolume = pc.getTotalVolumeMl() != null && pc.getTotalVolumeMl() > 0 ? pc.getTotalVolumeMl() : 30.0;
        if (!Double.isFinite(recipeVolume)) throw new AppException(ErrorCode.BAD_REQUEST);
        pc.setTotalVolumeMl(recipeVolume);
        if (request.bottleType() != null && !request.bottleType().isBlank()) {
            pc.setBottleType(request.bottleType());
        }
        if (request.labelDesign() != null) {
            pc.setLabelDesign(request.labelDesign());
        }
        pc.setNotes(request.notes());
        productCustomRepository.save(pc);

        // Xóa các items cũ trong product_custom_item
        productCustomItemRepository.deleteByProductCustomId(pc.getId());

        // Tạo các items mới
        List<ProductCustomItem> newItems = new ArrayList<>();
        List<String> scentDetails = new ArrayList<>();

        if (request.items() != null && !request.items().isEmpty()) {
            for (FactoryCustomRecipeSaveRequest.Item it : request.items()) {
                Product scentProduct = productRepository.findById(it.productId())
                        .orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND_PRODUCT));
                access.product(scentProduct);
                if (!CustomScentPricing.isMixingIngredient(scentProduct)) throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.BAD_REQUEST, "Nguyên liệu cần có giá/ml và tồn kho phối hợp lệ");
                if (it.percentage() == null || !Double.isFinite(it.percentage()) || it.percentage() <= 0 || it.percentage() > 100) {
                    throw new AppException(ErrorCode.BAD_REQUEST);
                }
                double volumeMl = it.volumeMl() == null ? java.math.BigDecimal.valueOf(recipeVolume)
                        .multiply(java.math.BigDecimal.valueOf(it.percentage()))
                        .divide(java.math.BigDecimal.valueOf(100), 4, java.math.RoundingMode.HALF_UP).doubleValue() : it.volumeMl();
                if (!Double.isFinite(volumeMl) || volumeMl <= 0) throw new AppException(ErrorCode.BAD_REQUEST);

                ProductCustomItem pci = ProductCustomItem.builder()
                        .productCustom(pc)
                        .product(scentProduct)
                        .percentage(it.percentage() != null ? it.percentage() : 0.0)
                        .volumeM1(volumeMl)
                        .note(it.note())
                        .build();
                newItems.add(pci);

                int pct = it.percentage() != null ? it.percentage().intValue() : 0;
                String noteSuffix = (it.note() != null && !it.note().isBlank()) ? " (" + it.note() + ")" : "";
                scentDetails.add(pct + "% " + scentProduct.getName() + noteSuffix);
            }
            productCustomItemRepository.saveAll(newItems);
        }

        // Cập nhật description tóm tắt công thức cho Product
        String formulaText = scentDetails.isEmpty() ? "" : "[Công thức phối hương]: " + String.join(" + ", scentDetails);
        String finalDesc = formulaText;
        if (request.notes() != null && !request.notes().isBlank()) {
            finalDesc = formulaText.isEmpty() ? request.notes() : formulaText + "\n" + request.notes();
        }
        p.setDescription(finalDesc);
        productRepository.save(p);

        List<FactoryCustomRecipeDto.Item> itemDtos = newItems.stream().map(item ->
                new FactoryCustomRecipeDto.Item(
                        item.getId(),
                        item.getProduct().getId(),
                        item.getProduct().getName(),
                        item.getPercentage(),
                        item.getVolumeM1(),
                        item.getNote()
                )
        ).toList();

        return new FactoryCustomRecipeDto(pc.getId(), pc.getBottleType(), pc.getLabelDesign(), pc.getNotes(), itemDtos);
    }

    @Override
    public List<FactoryStaffResponse> getStaffs(String email) {
        User user = userRepository.findByEmail(email).orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND));
        if (user.getFactory() == null) {
            throw new AppException(ErrorCode.NOT_FOUND_FACTORY);
        }
        Long factoryId = user.getFactory().getId();
        List<User> users = userRepository.findByFactoryIdOrderByIdDesc(factoryId);
        return users.stream().map(this::toStaffResponse).toList();
    }

    @Override
    public FactoryStaffResponse createStaff(String email, FactoryStaffCreateRequest request) {
        access.owner();
        User manager = userRepository.findByEmail(email).orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND));
        Factory factory = manager.getFactory();
        if (factory == null) {
            throw new AppException(ErrorCode.NOT_FOUND_FACTORY);
        }

        if (request.getEmail() == null || request.getEmail().isBlank()) {
            throw new AppException(ErrorCode.BAD_REQUEST);
        }
        String staffEmail = request.getEmail().trim().toLowerCase();
        if (userRepository.existsUserByEmail(staffEmail)) {
            throw new AppException(ErrorCode.EMAIL_EXISTED);
        }
        if (request.getPassword() == null || request.getPassword().length() < 6) {
            throw new AppException(ErrorCode.BAD_REQUEST);
        }

        Role staffRole = roleRepository.findByName(RoleName.STAFF.name())
                .orElseThrow(() -> new AppException(ErrorCode.ROLE_NOT_FOUND));
        Role factoryRole = roleRepository.findByName(RoleName.FACTORY.name())
                .orElseThrow(() -> new AppException(ErrorCode.ROLE_NOT_FOUND));

        User staff = User.builder()
                .fullname(request.getFullname() != null ? request.getFullname().trim() : "")
                .username(staffEmail)
                .email(staffEmail)
                .password(passwordEncoder.encode(request.getPassword()))
                .phone(request.getPhone() != null ? request.getPhone().trim() : null)
                .factory(factory)
                .factoryRole(FactoryRole.STAFF)
                .factoryPosition(request.getFactoryPosition() != null && !request.getFactoryPosition().isBlank()
                        ? request.getFactoryPosition().trim()
                        : "Nhân viên bán hàng")
                .status(request.getStatus() != null ? request.getStatus() : UserStatus.ACTIVE)
                .isVerify(true)
                .roles(new java.util.HashSet<>(Arrays.asList(staffRole, factoryRole)))
                .storeCredit(0.0)
                .build();

        User saved = userRepository.save(staff);
        return toStaffResponse(saved);
    }

    @Override
    public FactoryStaffResponse updateStaff(String email, Long staffId, FactoryStaffUpdateRequest request) {
        access.owner();
        User manager = userRepository.findByEmail(email).orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND));
        Factory factory = manager.getFactory();
        if (factory == null) {
            throw new AppException(ErrorCode.NOT_FOUND_FACTORY);
        }

        User staff = userRepository.findById(staffId).orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND));
        if (staff.getFactory() == null || !staff.getFactory().getId().equals(factory.getId())) {
            throw new AppException(ErrorCode.FORBIDDEN);
        }

        if (staff.getFactoryRole() == FactoryRole.OWNER) throw new AppException(ErrorCode.FORBIDDEN);
        if (request.getFullname() != null) {
            staff.setFullname(request.getFullname().trim());
        }
        if (request.getPhone() != null) {
            staff.setPhone(request.getPhone().trim());
        }
        if (request.getFactoryPosition() != null) {
            staff.setFactoryPosition(request.getFactoryPosition().trim());
        }
        if (request.getStatus() != null) {
            staff.setStatus(request.getStatus());
        }

        User saved = userRepository.save(staff);
        return toStaffResponse(saved);
    }

    @Override
    public void deleteStaff(String email, Long staffId) {
        access.owner();
        User manager = userRepository.findByEmail(email).orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND));
        Factory factory = manager.getFactory();
        if (factory == null) {
            throw new AppException(ErrorCode.NOT_FOUND_FACTORY);
        }

        User staff = userRepository.findById(staffId).orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND));
        if (staff.getFactory() == null || !staff.getFactory().getId().equals(factory.getId())) {
            throw new AppException(ErrorCode.FORBIDDEN);
        }

        if (staff.getFactoryRole() == FactoryRole.OWNER) {
            throw new AppException(ErrorCode.BAD_REQUEST);
        }

        staff.getRoles().removeIf(r -> r.getName().equals("FACTORY") || r.getName().equals("STAFF"));
        staff.setFactoryRole(null);
        staff.setFactory(null);
        staff.setStatus(UserStatus.INACTIVE);
        userRepository.save(staff);
    }

    private FactoryStaffResponse toStaffResponse(User u) {
        String initials = "";
        if (u.getFullname() != null && !u.getFullname().isBlank()) {
            String[] parts = u.getFullname().trim().split("\\s+");
            if (parts.length == 1) {
                initials = parts[0].substring(0, Math.min(2, parts[0].length())).toUpperCase();
            } else {
                initials = ("" + parts[parts.length - 2].charAt(0) + parts[parts.length - 1].charAt(0)).toUpperCase();
            }
        } else if (u.getEmail() != null && !u.getEmail().isBlank()) {
            initials = u.getEmail().substring(0, Math.min(2, u.getEmail().length())).toUpperCase();
        }

        String position = u.getFactoryPosition();
        if (position == null || position.isBlank()) {
            position = u.getFactoryRole() == FactoryRole.OWNER ? "Quản lý" : "Nhân viên bán hàng";
        }

        return FactoryStaffResponse.builder()
                .id(u.getId())
                .fullname(u.getFullname())
                .email(u.getEmail())
                .phone(u.getPhone())
                .factoryRole(u.getFactoryRole())
                .factoryPosition(position)
                .status(u.getStatus())
                .joinedAt(u.getCreatedAt())
                .avatar(initials)
                .build();
    }

    @Override
    public List<CustomBottleSampleResponse> getCustomBottleSamples() {
        Long factoryId = access.currentUser().getFactory().getId();
        return productImageRepository.findByIsCustomSample(true).stream()
                .filter(img -> img.getOwnerFactory() != null ? factoryId.equals(img.getOwnerFactory().getId())
                        : img.getProduct() == null || img.getProduct().getFactory() != null && factoryId.equals(img.getProduct().getFactory().getId()))
                .map(img -> CustomBottleSampleResponse.builder()
                        .id(img.getId())
                        .imageUrl(img.getImageUrl())
                        .isCustomSample(img.isCustomSample())
                        .isThumbnail(img.isThumbnail())
                        .productId(img.getProduct() != null ? img.getProduct().getId() : null)
                        .productName(img.getProduct() != null ? img.getProduct().getName() : null)
                        .uploadedAt(img.getUploadedAt())
                        .build())
                .toList();
    }

    @Override
    @Transactional
    public CustomBottleSampleResponse addCustomBottleSample(CustomBottleSampleRequest request) {
        if (request.getImageUrl() == null || request.getImageUrl().isBlank()) {
            throw new AppException(ErrorCode.BAD_REQUEST);
        }

        Product product = null;
        if (request.getProductId() != null) {
            product = productRepository.findById(request.getProductId()).orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND_PRODUCT));
            access.product(product);
        }

        ProductImage image = ProductImage.builder()
                .imageUrl(request.getImageUrl().trim())
                .isCustomSample(true)
                .isThumbnail(false)
                .uploadedAt(LocalDateTime.now())
                .product(product)
                .ownerFactory(access.currentUser().getFactory())
                .build();

        ProductImage saved = productImageRepository.save(image);

        return CustomBottleSampleResponse.builder()
                .id(saved.getId())
                .imageUrl(saved.getImageUrl())
                .isCustomSample(saved.isCustomSample())
                .isThumbnail(saved.isThumbnail())
                .productId(product != null ? product.getId() : null)
                .productName(product != null ? product.getName() : null)
                .uploadedAt(saved.getUploadedAt())
                .build();
    }

    @Override
    @Transactional
    public void deleteCustomBottleSample(Long id) {
        ProductImage image = productImageRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND));
        access.image(image);
        productImageRepository.delete(image);
    }

    @Override
    @Transactional
    public void deleteDefaultBottleLabel(Long id) {
        ProductImage image = productImageRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND));
        access.image(image);
        productImageRepository.delete(image);
    }

    @Override
    @Transactional
    public void deleteProductCustomLabelDesign(Long productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND_PRODUCT));
        access.product(product);
        ProductCustom pc = product.getProductCustom();
        if (pc != null) {
            pc.setLabelDesign(null);
            productCustomRepository.save(pc);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public FactoryProfileDto getFactoryProfile(String email) {
        User user = userRepository.findByEmail(email).orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND));
        if (user.getFactory() == null) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        Factory factory = user.getFactory();
        Long factoryId = factory.getId();

        Double avgRating = reviewRepository.findAverageRatingByFactoryId(factoryId);
        double rating = avgRating != null ? Math.round(avgRating * 10.0) / 10.0 : 5.0;
        long ratingCount = reviewRepository.countByFactoryId(factoryId);

        long totalOrders = orderRepository.countByFactoryId(factoryId, LocalDateTime.of(2000, 1, 1, 0, 0));
        long totalProducts = productRepository.countByFactoryId(factoryId);

        String avatarUrl = null;
        if (factory.getFactoryImages() != null && !factory.getFactoryImages().isEmpty()) {
            for (FactoryImage img : factory.getFactoryImages()) {
                if (img.isAvatar() && img.getImageUrl() != null && !img.getImageUrl().isBlank()) {
                    avatarUrl = img.getImageUrl();
                    break;
                }
            }
            if (avatarUrl == null && !factory.getFactoryImages().isEmpty()) {
                avatarUrl = factory.getFactoryImages().get(0).getImageUrl();
            }
        }

        boolean kycVerified = (factory.getIdentity() != null && !factory.getIdentity().isBlank())
                || (factory.getLicenseUrl() != null && !factory.getLicenseUrl().isBlank());

        String ownerName = factory.getFullNameRepre();
        if (ownerName == null || ownerName.isBlank()) {
            ownerName = factory.getAccountHolder();
        }
        if (ownerName == null || ownerName.isBlank()) {
            ownerName = user.getFullname();
        }

        return FactoryProfileDto.builder()
                .id(factory.getId())
                .code("WS-" + factory.getId())
                .name(factory.getName() != null ? factory.getName() : "Xưởng " + factory.getId())
                .owner(ownerName != null ? ownerName : "Chủ xưởng")
                .email(user.getEmail())
                .phone(factory.getShopPhone() != null ? factory.getShopPhone() : (user.getPhone() != null ? user.getPhone() : ""))
                .address(factory.getAddress() != null ? factory.getAddress() : "")
                .description(factory.getDescription() != null ? factory.getDescription() : "")
                .status(factory.getFactoryStatus() != null ? factory.getFactoryStatus().name() : "ACTIVE")
                .rating(rating)
                .ratingCount(ratingCount)
                .totalOrders(totalOrders)
                .totalProducts(totalProducts)
                .joinedAt(factory.getCreatedAt() != null ? factory.getCreatedAt() : (user.getCreatedAt() != null ? user.getCreatedAt() : LocalDateTime.now()))
                .taxCode(factory.getIdentity() != null ? factory.getIdentity() : "")
                .businessLicense(factory.getLicenseUrl() != null ? factory.getLicenseUrl() : "")
                .website(factory.getBrandAuthorizationUrl() != null ? factory.getBrandAuthorizationUrl() : "")
                .avatarUrl(avatarUrl)
                .kycVerified(kycVerified)
                .build();
    }

    @Override
    @Transactional
    public FactoryProfileDto updateFactoryProfile(String email, FactoryProfileUpdateRequest request) {
        User user = userRepository.findByEmail(email).orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND));
        if (user.getFactory() == null) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        Factory factory = user.getFactory();

        if (request.name() != null && !request.name().isBlank()) {
            factory.setName(request.name().trim());
        }
        if (request.owner() != null) {
            factory.setFullNameRepre(request.owner().trim());
        }
        if (request.phone() != null) {
            factory.setShopPhone(request.phone().trim());
        }
        if (request.address() != null) {
            factory.setAddress(request.address().trim());
        }
        if (request.description() != null) {
            factory.setDescription(request.description().trim());
        }
        if (request.taxCode() != null) {
            factory.setIdentity(request.taxCode().trim());
        }
        if (request.businessLicense() != null) {
            factory.setLicenseUrl(request.businessLicense().trim());
        }
        if (request.website() != null) {
            factory.setBrandAuthorizationUrl(request.website().trim());
        }

        if (request.avatarUrl() != null && !request.avatarUrl().isBlank()) {
            List<FactoryImage> images = factoryImageRepository.findByFactoryId(factory.getId());
            boolean updated = false;
            for (FactoryImage img : images) {
                if (img.isAvatar()) {
                    img.setImageUrl(request.avatarUrl().trim());
                    factoryImageRepository.save(img);
                    updated = true;
                    break;
                }
            }
            if (!updated) {
                FactoryImage newAvatar = FactoryImage.builder()
                        .factory(factory)
                        .imageUrl(request.avatarUrl().trim())
                        .isAvatar(true)
                        .isBanner(false)
                        .build();
                factoryImageRepository.save(newAvatar);
            }
        }

        factoryRepository.save(factory);
        return getFactoryProfile(email);
    }
}

