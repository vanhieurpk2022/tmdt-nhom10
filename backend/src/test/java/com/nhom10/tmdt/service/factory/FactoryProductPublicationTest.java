package com.nhom10.tmdt.service.factory;

import com.nhom10.tmdt.dto.factory.*;
import com.nhom10.tmdt.dto.product.ProductCreateMilRequest;
import com.nhom10.tmdt.enums.*;
import com.nhom10.tmdt.model.*;
import com.nhom10.tmdt.repo.*;
import com.nhom10.tmdt.security.FactoryAccess;
import com.nhom10.tmdt.service.productmil.ProductMilServiceImp;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FactoryProductPublicationTest {
    @Mock FactoryAccess access;
    @Mock UserRepository users;
    @Mock CategoryRepository categories;
    @Mock ProductRepository products;
    @Mock ProductMilRepository variants;
    @Mock ProductImageRepository images;
    @Mock ProductCustomRepository recipes;
    @Mock ProductCustomItemRepository recipeItems;
    @InjectMocks FactoryDashboardServiceImp dashboard;

    @Test void creationIgnoresRequestedActiveStatusAndReturnsDraftIdForNextStep() {
        when(users.findByEmail("owner@example.invalid")).thenReturn(Optional.of(User.builder()
                .factory(Factory.builder().id(1L).build()).build()));
        when(categories.findById(1L)).thenReturn(Optional.of(Category.builder().id(1L).build()));
        when(products.save(any(Product.class))).thenAnswer(call -> {
            Product product = call.getArgument(0);
            product.setId(42L);
            return product;
        });
        var response = dashboard.createProduct(new FactoryProductModalRequest("Tinh dầu mới", 1L,
                ProductType.NORMAL, ProductStatus.ACTIVE, "Mô tả", new String[]{"/image.jpg"}, new BigDecimal("2500"), new BigDecimal("500")), "owner@example.invalid");
        assertEquals(ProductStatus.DRAFT, response.status());
        assertEquals(42L, response.id());
        assertEquals(new BigDecimal("2500"), response.mixingPricePerMl());
        assertEquals(new BigDecimal("500"), response.mixingStockMl());
        verifyNoInteractions(variants);
    }

    @Test void publishingChecksCurrentVariantsAndStockWithoutChangingStatusOnFailure() {
        Product product = Product.builder().id(42L).name("Tinh dầu mới").category(Category.builder().id(1L).build())
                .productType(ProductType.NORMAL).status(ProductStatus.DRAFT).productMils(List.of()).build();
        when(products.findById(42L)).thenReturn(Optional.of(product));
        assertThrows(ResponseStatusException.class, () -> dashboard.changeStatusProducts(42L, new ChangeStatusProduct(ProductStatus.ACTIVE)));
        assertEquals(ProductStatus.DRAFT, product.getStatus());
        ProductMil variant = ProductMil.builder().mil(10).basePrice(100000.0).price(90000.0).stockQuantity(0).isActive(true).build();
        product.setProductMils(List.of(variant));
        assertThrows(ResponseStatusException.class, () -> dashboard.changeStatusProducts(42L, new ChangeStatusProduct(ProductStatus.ACTIVE)));
        variant.setStockQuantity(5);
        dashboard.changeStatusProducts(42L, new ChangeStatusProduct(ProductStatus.ACTIVE));
        assertEquals(ProductStatus.ACTIVE, product.getStatus());
        dashboard.changeStatusProducts(42L, new ChangeStatusProduct(ProductStatus.INACTIVE));
        assertEquals(ProductStatus.INACTIVE, product.getStatus());
    }

    @Test void bothVariantWritePathsRejectInvalidDataBeforeSaving() {
        Product product = Product.builder().id(42L).build();
        ProductMil variant = ProductMil.builder().id(7L).product(product).mil(10).price(90000.0).build();
        when(products.findById(42L)).thenReturn(Optional.of(product));
        when(products.getReferenceById(42L)).thenReturn(product);
        ProductMilServiceImp service = new ProductMilServiceImp(access, variants, products, images);
        assertThrows(ResponseStatusException.class, () -> service.createProductMil(42L, new ProductCreateMilRequest(10, 0, 100000, 5)));
        when(variants.findById(7L)).thenReturn(Optional.of(variant));
        assertThrows(ResponseStatusException.class, () -> dashboard.updateFactoryProductMil(7L, new FactoryVariantRequest(10, 90000, 100000, -1)));
        assertEquals(90000.0, variant.getPrice());
        verify(variants, never()).save(any());
    }

    @Test void editingMixingRateDoesNotModifyAnyRetailVariantOrRetailPrice() {
        ProductMil variant = ProductMil.builder().id(7L).mil(50).basePrice(500000.0).price(450000.0).stockQuantity(20).build();
        Product product = Product.builder().id(42L).productType(ProductType.NORMAL).price(450000.0)
                .productMils(List.of(variant)).build();
        when(products.findById(42L)).thenReturn(Optional.of(product));
        dashboard.updateProductEdit(42L, new FactoryProductEditRequest(42L, "Tinh dầu", null, ProductType.NORMAL,
                "Mô tả", null, new BigDecimal("2800.5"), null));
        assertEquals(new BigDecimal("2800.5"), product.getMixingPricePerMl());
        assertEquals(450000.0, product.getPrice());
        assertEquals(500000.0, variant.getBasePrice());
        assertEquals(450000.0, variant.getPrice());
        assertEquals(20, variant.getStockQuantity());
        verifyNoInteractions(variants);
    }

    @Test void editFormLoadsExistingImageUrlsAndMixingRate() {
        Product product = Product.builder().id(42L).mixingPricePerMl(new BigDecimal("1500")).build();
        when(products.findById(42L)).thenReturn(Optional.of(product));
        when(images.findByProductId(42L)).thenReturn(List.of(ProductImage.builder().imageUrl("/old.jpg").build()));
        var response = dashboard.getProductEdit(42L);
        assertEquals(List.of("/old.jpg"), response.imageUrls());
        assertEquals(new BigDecimal("1500"), response.mixingPricePerMl());
    }

    @Test void editedImagesAreSynchronizedWithoutDuplicatingKeptImages() {
        Product product = Product.builder().id(42L).productType(ProductType.NORMAL).build();
        ProductImage cover = ProductImage.builder().id(1L).product(product).imageUrl("/cover.jpg").isThumbnail(true).build();
        ProductImage kept = ProductImage.builder().id(2L).product(product).imageUrl("/kept.jpg").build();
        when(products.findById(42L)).thenReturn(Optional.of(product));
        when(images.findByProductId(42L)).thenReturn(List.of(cover, kept));
        dashboard.updateProductEdit(42L, new FactoryProductEditRequest(42L, "Tinh dầu", null, ProductType.NORMAL,
                "Mô tả", new String[]{"/kept.jpg", "/new.jpg", "/kept.jpg"}, null, null));
        assertEquals(2, product.getProductImages().size());
        assertSame(kept, product.getProductImages().getFirst());
        assertTrue(kept.isThumbnail());
        assertEquals(1, product.getProductImages().stream().filter(ProductImage::isThumbnail).count());
        verify(images).deleteAll(List.of(cover));
        verifyNoInteractions(variants);
    }

    @Test void invalidMixingRateDoesNotWriteProductOrImages() {
        Product product = Product.builder().id(42L).productType(ProductType.NORMAL).mixingPricePerMl(new BigDecimal("2500")).build();
        when(products.findById(42L)).thenReturn(Optional.of(product));
        assertThrows(ResponseStatusException.class, () -> dashboard.updateProductEdit(42L,
                new FactoryProductEditRequest(42L, "Tinh dầu", null, ProductType.NORMAL, "Mô tả", null, new BigDecimal("-1"), null)));
        assertEquals(new BigDecimal("2500"), product.getMixingPricePerMl());
        verify(products, never()).save(any());
        verifyNoInteractions(variants, images);
    }

    @Test void updatingMlStockDoesNotChangeRetailBottleQuantities() {
        var bottle = ProductMil.builder().stockQuantity(20).mil(50).price(450000.0).build();
        var product = Product.builder().id(42L).productType(ProductType.NORMAL).productMils(List.of(bottle)).build();
        when(products.findById(42L)).thenReturn(Optional.of(product));
        when(products.lockById(42L)).thenReturn(Optional.of(product));
        dashboard.updateProductEdit(42L, new FactoryProductEditRequest(42L, "Tinh dầu", null, ProductType.NORMAL,
                "Mô tả", null, new BigDecimal("2000"), new BigDecimal("500.25")));
        assertEquals(new BigDecimal("500.25"), product.getMixingStockMl());
        assertEquals(20, bottle.getStockQuantity());
        assertEquals(450000.0, bottle.getPrice());
        verifyNoInteractions(variants);
    }

    @Test void factoryRecipeUsesIngredientMlWithoutRequiringRetailVariants() {
        var factory = Factory.builder().id(1L).build();
        var ingredient = Product.builder().id(1L).factory(factory).productType(ProductType.NORMAL).status(ProductStatus.DRAFT)
                .mixingPricePerMl(new BigDecimal("2000")).mixingStockMl(new BigDecimal("500")).build();
        var recipe = ProductCustom.builder().id(10L).totalVolumeMl(50.0).build();
        var product = Product.builder().id(42L).factory(factory).productType(ProductType.CUSTOM).productCustom(recipe).build();
        when(products.findById(42L)).thenReturn(Optional.of(product));
        when(products.findById(1L)).thenReturn(Optional.of(ingredient));
        var result = dashboard.saveCustomRecipe(42L, new FactoryCustomRecipeSaveRequest("Chai", null, "",
                List.of(new FactoryCustomRecipeSaveRequest.Item(1L, 100.0, null, ""))));
        assertEquals(50.0, result.items().getFirst().volumeMl());
        verifyNoInteractions(variants);
    }
}
