package com.nhom10.tmdt.service.imp;

import com.nhom10.tmdt.dto.customscent.CreateCustomScentRequest;
import com.nhom10.tmdt.model.*;
import com.nhom10.tmdt.enums.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.*;

class CustomScentPricingTest {
    private final CustomScentPricing pricing = new CustomScentPricing();
    private Product ingredient() {
        var factory = Factory.builder().id(1L).factoryStatus(FactoryStatus.ACTIVE).build();
        var product = Product.builder().id(1L).factory(factory).productType(ProductType.NORMAL).status(ProductStatus.ACTIVE)
                .mixingPricePerMl(new BigDecimal("2000")).mixingStockMl(new BigDecimal("100")).build();
        product.setProductMils(List.of(ProductMil.builder().id(2L).product(product).mil(10).price(100000.0).isActive(true).stockQuantity(10).build()));
        return product;
    }
    private CreateCustomScentRequest request(double clientPrice) {
        return new CreateCustomScentRequest(1L, "Chai", null, 30.0, clientPrice, null, 1,
                List.of(new CreateCustomScentRequest.ScentTierItemRequest(1L, null, 100.0, 30.0)));
    }
    @Test void ignoresClientPriceAndUsesProductPricePerMl() {
        var quote = pricing.quote(List.of(ingredient()), request(1));
        assertEquals(95000, quote.price());
        assertEquals(60000, quote.ingredientCost());
        assertEquals(20000, quote.bottleFee());
        assertEquals(15000, quote.serviceFee());
        assertEquals(3, quote.stockQuantity());
    }
    @Test void refusesUnavailableIngredients() {
        var ingredient = ingredient();
        ingredient.setMixingStockMl(BigDecimal.ZERO);
        assertThrows(ResponseStatusException.class, () -> pricing.quote(List.of(ingredient), request(1)));
    }
    @Test void refusesIngredientsFromAnotherFactory() {
        var ingredient = ingredient();
        ingredient.getFactory().setId(9L);
        assertThrows(ResponseStatusException.class, () -> pricing.quote(List.of(ingredient), request(1)));
    }
    @Test void requirementsAggregateActualMlForTheSameIngredient() {
        var ingredient = ingredient();
        var custom = Product.builder().factory(ingredient.getFactory()).productType(ProductType.CUSTOM)
                .productCustom(ProductCustom.builder().items(List.of(
                        ProductCustomItem.builder().product(ingredient).volumeM1(7.5).build(),
                        ProductCustomItem.builder().product(ingredient).volumeM1(7.5).build())).build()).build();
        assertEquals(0, CustomScentPricing.requirements(custom).get(ingredient).compareTo(new BigDecimal("15")));
        assertEquals(6, CustomScentPricing.maxQuantity(custom));
    }
    @Test void variantPricesDoNotAffectThePerMlQuote() {
        var product = ingredient();
        var small = product.getProductMils().getFirst();
        var large = ProductMil.builder().id(3L).product(product).mil(50).price(250000.0).stockQuantity(10).isActive(true).build();
        product.setProductMils(List.of(small, large));
        var smallRequest = new CreateCustomScentRequest(1L, "Chai", null, 5.0, 0.0, null, 1,
                List.of(new CreateCustomScentRequest.ScentTierItemRequest(1L, null, 100.0, 5.0)));
        assertEquals(45000, pricing.quote(List.of(product), smallRequest).price());
        assertEquals(95000, pricing.quote(List.of(product), request(0)).price());
        small.setPrice(900000.0);
        large.setPrice(5000000.0);
        assertEquals(45000, pricing.quote(List.of(product), smallRequest).price());
        assertEquals(95000, pricing.quote(List.of(product), request(0)).price());
    }
    @Test void draftIngredientWithMixingStockDoesNotNeedAnyRetailVariant() {
        var product = ingredient();
        product.setProductMils(List.of());
        product.setStatus(ProductStatus.DRAFT);
        assertTrue(CustomScentPricing.isMixingIngredient(product));
        assertFalse(RecommendationEligibility.isPublic(product));
        var quote = pricing.quote(List.of(product), request(0));
        assertEquals(95000, quote.price());
        assertEquals(3, quote.stockQuantity());
    }

    @Test void retailProductWithoutMixingPriceCannotBeUsedForBlending() {
        var product = ingredient();
        product.setMixingPricePerMl(null);
        assertTrue(RecommendationEligibility.isAvailable(product));
        assertFalse(CustomScentPricing.isMixingIngredient(product));
        assertThrows(ResponseStatusException.class, () -> pricing.quote(List.of(product), request(1)));
    }

    @Test void sumsDifferentPerMlRatesWithoutRoundingQuantitiesToRetailBottles() {
        var first = ingredient();
        var second = ingredient();
        second.setId(3L);
        second.setMixingPricePerMl(new BigDecimal("4500"));
        second.getProductMils().getFirst().setId(4L);
        var request = new CreateCustomScentRequest(1L, "Chai", null, 30.0, 1.0, null, 1, List.of(
                new CreateCustomScentRequest.ScentTierItemRequest(1L, null, 100.0 / 3, 10.0),
                new CreateCustomScentRequest.ScentTierItemRequest(3L, null, 200.0 / 3, 20.0)));
        var quote = pricing.quote(List.of(first, second), request);
        assertEquals(110000, quote.ingredientCost());
        assertEquals(145000, quote.price());
    }

    @Test void fractionalRatesAndVolumesAreRoundedOnlyAtTheFinalVndTotal() {
        var product = ingredient();
        product.setMixingPricePerMl(new BigDecimal("1234.5"));
        var request = new CreateCustomScentRequest(1L, "Chai", null, 5.0, 1.0, null, 1, List.of(
                new CreateCustomScentRequest.ScentTierItemRequest(1L, null, 50.0, 2.5),
                new CreateCustomScentRequest.ScentTierItemRequest(1L, null, 50.0, 2.5)));
        assertEquals(41173, pricing.quote(List.of(product, product), request).price());
    }

    @Test void validatesOptionalMixingRateWithoutChangingRetailPrices() {
        assertNull(CustomScentPricing.validateMixingPrice(null));
        assertEquals(new BigDecimal("2500.1234"), CustomScentPricing.validateMixingPrice(new BigDecimal("2500.1234")));
        for (String value : new String[]{"0", "-1", "1.12345", "1000000000000000"}) {
            assertThrows(ResponseStatusException.class, () -> CustomScentPricing.validateMixingPrice(new BigDecimal(value)));
        }
    }

    @Test void mixingStockIsIndependentOfSoldOutOrDisabledRetailVariants() {
        var product = ingredient();
        product.getProductMils().getFirst().setStockQuantity(0);
        product.getProductMils().getFirst().setActive(false);
        assertEquals(3, pricing.quote(List.of(product), request(0)).stockQuantity());
        assertEquals(0, product.getProductMils().getFirst().getStockQuantity());
        assertEquals(0, CustomScentPricing.validateMixingStock(BigDecimal.ZERO).signum());
        assertThrows(ResponseStatusException.class, () -> CustomScentPricing.validateMixingStock(new BigDecimal("-1")));
    }
}
