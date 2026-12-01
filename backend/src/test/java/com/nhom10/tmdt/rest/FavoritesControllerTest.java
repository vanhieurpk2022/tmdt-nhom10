package com.nhom10.tmdt.rest;

import com.nhom10.tmdt.config.GlobalExceptionHandler;
import com.nhom10.tmdt.dto.product.ProductCardResponse;
import com.nhom10.tmdt.enums.*;
import com.nhom10.tmdt.model.*;
import com.nhom10.tmdt.repo.*;
import com.nhom10.tmdt.service.imp.ProductService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.security.Principal;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class FavoritesControllerTest {
    final WishListRepository favorites = mock(WishListRepository.class);
    final UserRepository users = mock(UserRepository.class);
    final ProductRepository products = mock(ProductRepository.class);
    final ProductService catalog = mock(ProductService.class);
    final User user = User.builder().id(7L).email("favorites@example.test").build();
    final Principal principal = user::getEmail;
    MockMvc mvc;

    @BeforeEach void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new FavoritesController(favorites, users, products, catalog))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        when(users.lockByEmail(user.getEmail())).thenReturn(Optional.of(user));
    }

    Product product(long id, int stock) {
        return Product.builder().id(id).name("Tinh dầu kiểm thử " + id).productType(ProductType.NORMAL)
                .status(ProductStatus.ACTIVE).factory(Factory.builder().id(1L).factoryStatus(FactoryStatus.ACTIVE).build())
                .productMils(List.of(ProductMil.builder().mil(10).price(90000.0).basePrice(100000.0)
                        .stockQuantity(stock).isActive(true).build())).build();
    }

    ProductCardResponse card(Product product) {
        return new ProductCardResponse(product.getId(), product.getName(), "", "Xưởng thử", 90000.0, 4.5, 0L, "Còn hàng", null);
    }

    @Test void requiresAuthenticationForAllFavoriteActions() throws Exception {
        mvc.perform(get("/favorites")).andExpect(status().isUnauthorized());
        mvc.perform(put("/favorites/1")).andExpect(status().isUnauthorized());
        mvc.perform(delete("/favorites/1")).andExpect(status().isUnauthorized());
        verifyNoInteractions(favorites, products, catalog);
    }

    @Test void addUsesCurrentAccountAndReturnsSavedProduct() throws Exception {
        Product product = product(42, 5);
        when(products.findById(42L)).thenReturn(Optional.of(product));
        when(catalog.toCard(product)).thenReturn(card(product));
        mvc.perform(put("/favorites/42").principal(principal).param("userId", "999"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value(42));
        var saved = ArgumentCaptor.forClass(WishList.class);
        verify(favorites).save(saved.capture());
        assertSame(user, saved.getValue().getUser());
        assertSame(product, saved.getValue().getProduct());
        var order = inOrder(users, favorites);
        order.verify(users).lockByEmail(user.getEmail());
        order.verify(favorites).existsByUserEmailAndProductId(user.getEmail(), 42L);
    }

    @Test void repeatedAddDoesNotCreateDuplicateRows() throws Exception {
        Product product = product(42, 5);
        when(products.findById(42L)).thenReturn(Optional.of(product));
        when(catalog.toCard(product)).thenReturn(card(product));
        AtomicBoolean saved = new AtomicBoolean();
        when(favorites.existsByUserEmailAndProductId(user.getEmail(), 42L)).thenAnswer(call -> saved.get());
        when(favorites.save(any())).thenAnswer(call -> { saved.set(true); return call.getArgument(0); });
        mvc.perform(put("/favorites/42").principal(principal)).andExpect(status().isOk());
        mvc.perform(put("/favorites/42").principal(principal)).andExpect(status().isOk());
        verify(favorites, times(1)).save(any());
        verify(users, times(2)).lockByEmail(user.getEmail());
    }

    @Test void rejectsMissingDraftCustomAndLockedFactoryProducts() throws Exception {
        List<Product> hidden = List.of(product(1, 3), product(2, 3), product(3, 3), product(4, 3));
        hidden.get(0).setStatus(ProductStatus.DRAFT);
        hidden.get(1).setProductType(ProductType.CUSTOM);
        hidden.get(2).getFactory().setFactoryStatus(FactoryStatus.SUSPENDED);
        hidden.get(3).setProductMils(List.of());
        for (Product product : hidden) {
            when(products.findById(product.getId())).thenReturn(Optional.of(product));
            mvc.perform(put("/favorites/" + product.getId()).principal(principal)).andExpect(status().isNotFound());
        }
        mvc.perform(put("/favorites/999").principal(principal)).andExpect(status().isNotFound());
        verify(favorites, never()).save(any());
    }

    @Test void soldOutPublishedProductsCanBeSavedForLater() throws Exception {
        Product product = product(42, 0);
        when(products.findById(42L)).thenReturn(Optional.of(product));
        when(catalog.toCard(product)).thenReturn(card(product));
        mvc.perform(put("/favorites/42").principal(principal)).andExpect(status().isOk());
        verify(favorites).save(any());
    }

    @Test void listingIsAccountScopedAndHidesUnavailableProductsWithoutDuplicatingCards() throws Exception {
        Product visible = product(42, 3), hidden = product(43, 3);
        hidden.getFactory().setFactoryStatus(FactoryStatus.SUSPENDED);
        when(favorites.findByUserEmailOrderByIdDesc(user.getEmail())).thenReturn(List.of(
                WishList.builder().product(visible).build(), WishList.builder().product(hidden).build(),
                WishList.builder().product(visible).build()));
        when(catalog.toCards(List.of(visible))).thenReturn(List.of(card(visible)));
        mvc.perform(get("/favorites").principal(principal).param("email", "other@example.test"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(42));
        verify(favorites).findByUserEmailOrderByIdDesc(user.getEmail());
        verify(catalog).toCards(List.of(visible));
    }

    @Test void removeOnlyTouchesCurrentAccountAndCanBeRepeated() throws Exception {
        mvc.perform(delete("/favorites/42").principal(principal).param("userId", "999")).andExpect(status().isOk());
        mvc.perform(delete("/favorites/42").principal(principal)).andExpect(status().isOk());
        verify(favorites, times(2)).deleteByUserEmailAndProductId(user.getEmail(), 42L);
        verifyNoInteractions(products, catalog);
    }

    @Test void deletedAccountCannotChangeFavorites() throws Exception {
        when(users.lockByEmail(user.getEmail())).thenReturn(Optional.empty());
        mvc.perform(put("/favorites/42").principal(principal)).andExpect(status().isUnauthorized());
        mvc.perform(delete("/favorites/42").principal(principal)).andExpect(status().isUnauthorized());
        verifyNoInteractions(favorites, products, catalog);
    }
}
