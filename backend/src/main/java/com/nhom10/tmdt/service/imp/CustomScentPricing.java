package com.nhom10.tmdt.service.imp;

import com.nhom10.tmdt.dto.customscent.CreateCustomScentRequest;
import com.nhom10.tmdt.model.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.math.BigDecimal;
import java.math.RoundingMode;

@Service
public class CustomScentPricing {
    @Value("${custom-scent.bottle-fee:20000}") private double bottleFee = 20000;
    @Value("${custom-scent.labor-fee:15000}") private double laborFee = 15000;

    public record Quote(double price, int stockQuantity, double ingredientCost, double bottleFee, double serviceFee) {}

    public static BigDecimal validateMixingPrice(BigDecimal price) {
        if (price == null) return null;
        BigDecimal normalized = price.stripTrailingZeros();
        if (price.signum() <= 0 || normalized.scale() > 4 || normalized.precision() - normalized.scale() > 15) {
            throw invalid("Giá phối hương/ml phải lớn hơn 0 và có tối đa 4 chữ số thập phân");
        }
        return price;
    }

    public static boolean isMixingIngredient(Product product) {
        return isConfiguredMixingProduct(product) && stockMl(product).signum() > 0;
    }

    public static boolean isConfiguredMixingProduct(Product product) {
        if (product == null || product.getId() == null || product.getProductType() == com.nhom10.tmdt.enums.ProductType.CUSTOM
                || product.getStatus() == com.nhom10.tmdt.enums.ProductStatus.INACTIVE
                || product.getStatus() == com.nhom10.tmdt.enums.ProductStatus.ARCHIVED) return false;
        if (product.getFactory() == null || product.getFactory().getId() == null
                || product.getFactory().getFactoryStatus() != null
                && product.getFactory().getFactoryStatus() != com.nhom10.tmdt.enums.FactoryStatus.ACTIVE) return false;
        return product.getMixingPricePerMl() != null && product.getMixingPricePerMl().signum() > 0
                && stockMl(product).signum() >= 0;
    }

    public static BigDecimal validateMixingStock(BigDecimal stock) {
        if (stock == null) return BigDecimal.ZERO;
        BigDecimal normalized = stock.stripTrailingZeros();
        if (stock.signum() < 0 || normalized.scale() > 4 || normalized.precision() - normalized.scale() > 15) {
            throw invalid("Kho phối/ml không được âm và có tối đa 4 chữ số thập phân");
        }
        return stock;
    }

    public static BigDecimal stockMl(Product product) {
        return product.getMixingStockMl() == null ? BigDecimal.ZERO : product.getMixingStockMl();
    }

    public Quote quote(List<Product> products, CreateCustomScentRequest request) {
        if (products == null || products.isEmpty() || request.items() == null
                || products.size() != request.items().size() || request.totalVolumeMl() == null
                || !Double.isFinite(request.totalVolumeMl()) || request.totalVolumeMl() <= 0) {
            throw invalid("Công thức phối hương chưa hợp lệ");
        }
        Map<Product, BigDecimal> required = new LinkedHashMap<>();
        double percentage = 0;
        BigDecimal ingredientCost = BigDecimal.ZERO;
        BigDecimal totalVolume = BigDecimal.ZERO;
        for (int i = 0; i < products.size(); i++) {
            Product p = products.get(i);
            var item = request.items().get(i);
            if (!isMixingIngredient(p) || p.getFactory() == null
                    || !Objects.equals(p.getFactory().getId(), request.factoryId())) throw invalid("Nguyên liệu không còn khả dụng tại xưởng đã chọn");
            BigDecimal volumeMl = requireVolume(item.volumeMl());
            double volume = volumeMl.doubleValue();
            double expectedVolume = request.totalVolumeMl() * item.percentage() / 100;
            if (!Double.isFinite(expectedVolume) || Math.abs(expectedVolume - volume) > 0.1) throw invalid("Dung tích nguyên liệu không hợp lệ");
            percentage += item.percentage();
            ingredientCost = ingredientCost.add(p.getMixingPricePerMl().multiply(volumeMl));
            totalVolume = totalVolume.add(volumeMl);
            required.merge(p, volumeMl, BigDecimal::add);
        }
        if (Math.abs(percentage - 100) > 0.01) throw invalid("Tổng tỷ lệ phối hương phải bằng 100%");
        if (totalVolume.compareTo(BigDecimal.valueOf(request.totalVolumeMl())) != 0) throw invalid("Tổng ml nguyên liệu phải bằng dung tích chai đã chọn");
        Double factoryFee = products.isEmpty() || products.getFirst().getFactory() == null ? null : products.getFirst().getFactory().getCustomServiceFee();
        double serviceFee = factoryFee == null ? laborFee : factoryFee;
        if (!Double.isFinite(serviceFee) || serviceFee < 0 || !Double.isFinite(bottleFee) || bottleFee < 0) throw invalid("Xưởng chưa cấu hình phí phối hương hợp lệ");
        double price = ingredientCost.add(BigDecimal.valueOf(bottleFee)).add(BigDecimal.valueOf(serviceFee))
                .setScale(0, RoundingMode.CEILING).doubleValue();
        int stock = availableQuantity(required);
        if (!Double.isFinite(price) || price <= 0 || stock <= 0) throw invalid("Không đủ nguyên liệu để phối dung tích đã chọn");
        return new Quote(price, stock, ingredientCost.doubleValue(), bottleFee, serviceFee);
    }

    public static Map<Product, BigDecimal> requirements(Product product) {
        if (product.getProductCustom() == null || product.getProductCustom().getItems() == null
                || product.getProductCustom().getItems().isEmpty()) throw invalid("Công thức chưa có đủ nguyên liệu để đặt hàng");
        Map<Product, BigDecimal> volumes = new LinkedHashMap<>();
        for (var item : product.getProductCustom().getItems()) {
            Product ingredient = item.getProduct();
            if (!isConfiguredMixingProduct(ingredient) || product.getFactory() == null
                    || !Objects.equals(ingredient.getFactory().getId(), product.getFactory().getId())) {
                throw invalid("Công thức cần được xưởng cập nhật nguyên liệu trước khi đặt hàng");
            }
            volumes.merge(ingredient, requireVolume(item.getVolumeM1()), BigDecimal::add);
        }
        return volumes;
    }

    public static int maxQuantity(Product product) {
        return availableQuantity(requirements(product));
    }

    private static int availableQuantity(Map<Product, BigDecimal> required) {
        if (required.isEmpty()) return 0;
        int stock = Integer.MAX_VALUE;
        for (var entry : required.entrySet()) {
            BigDecimal count = stockMl(entry.getKey()).divide(entry.getValue(), 0, RoundingMode.DOWN);
            stock = Math.min(stock, count.min(BigDecimal.valueOf(Integer.MAX_VALUE)).intValueExact());
        }
        return stock;
    }

    private static BigDecimal requireVolume(Double volume) {
        if (volume == null || !Double.isFinite(volume) || volume <= 0) throw invalid("Dung tích nguyên liệu không hợp lệ");
        BigDecimal result = BigDecimal.valueOf(volume);
        if (result.stripTrailingZeros().scale() > 4) throw invalid("Dung tích nguyên liệu chỉ nhận tối đa 4 chữ số thập phân");
        return result;
    }

    private static ResponseStatusException invalid(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
}
