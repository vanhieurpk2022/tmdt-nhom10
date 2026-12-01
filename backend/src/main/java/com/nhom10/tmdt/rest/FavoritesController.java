package com.nhom10.tmdt.rest;

import com.nhom10.tmdt.dto.ApiResponse;
import com.nhom10.tmdt.dto.product.ProductCardResponse;
import com.nhom10.tmdt.model.WishList;
import com.nhom10.tmdt.repo.*;
import com.nhom10.tmdt.service.imp.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.security.Principal;
import java.util.List;

@RestController @RequestMapping("/favorites") @RequiredArgsConstructor
public class FavoritesController {
    private final WishListRepository favorites;
    private final UserRepository users;
    private final ProductRepository products;
    private final ProductService catalog;

    @GetMapping @Transactional(readOnly = true)
    public ApiResponse<List<ProductCardResponse>> list(Principal principal) {
        String email = requireEmail(principal);
        return new ApiResponse<>(200, "Sản phẩm yêu thích", catalog.toCards(
                favorites.findByUserEmailOrderByIdDesc(email).stream()
                        .map(WishList::getProduct).filter(RecommendationEligibility::isPublic).distinct().toList()));
    }

    @PutMapping("/{id}") @Transactional
    public ApiResponse<ProductCardResponse> add(@PathVariable Long id, Principal principal) {
        String email = requireEmail(principal);
        // Khóa theo người dùng để hai lần bấm/hoặc hai tab không tạo bản ghi trùng.
        var user = users.lockByEmail(email).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        var product = products.findById(id).filter(RecommendationEligibility::isPublic)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm đang mở bán"));
        if (!favorites.existsByUserEmailAndProductId(email, id)) {
            favorites.save(WishList.builder().user(user).product(product).build());
        }
        return new ApiResponse<>(200, "Đã lưu sản phẩm yêu thích", catalog.toCard(product));
    }

    @DeleteMapping("/{id}") @Transactional
    public ApiResponse<Void> remove(@PathVariable Long id, Principal principal) {
        String email = requireEmail(principal);
        users.lockByEmail(email).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        favorites.deleteByUserEmailAndProductId(email, id);
        return new ApiResponse<>(200, "Đã bỏ yêu thích");
    }

    private String requireEmail(Principal principal) {
        if (principal == null || principal.getName() == null || principal.getName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập để lưu sản phẩm yêu thích");
        }
        return principal.getName();
    }
}
