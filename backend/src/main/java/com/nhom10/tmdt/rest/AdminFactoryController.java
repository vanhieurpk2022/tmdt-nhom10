package com.nhom10.tmdt.rest;

import com.nhom10.tmdt.dto.ApiResponse;
import com.nhom10.tmdt.dto.admin.*;
import com.nhom10.tmdt.dto.admin.AdminFactoryResponse.*;
import com.nhom10.tmdt.enums.FactoryStatus;
import com.nhom10.tmdt.service.admin.AdminFactoryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;

@RestController @RequiredArgsConstructor @RequestMapping("/admin/factories")
public class AdminFactoryController {
    private final AdminFactoryService service;
    @GetMapping public ApiResponse<Page> list(@RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "10") int size, @RequestParam(required = false) String search,
        @RequestParam(required = false) FactoryStatus status, @RequestParam(defaultValue = "newest") String sort) {
        return new ApiResponse<>(200,"Lấy danh sách xưởng thành công",service.list(page,size,search,status,sort));
    }
    @GetMapping("/{id}") public ApiResponse<Detail> get(@PathVariable Long id) {
        return new ApiResponse<>(200,"Lấy hồ sơ xưởng thành công",service.get(id));
    }
    @PutMapping("/{id}") public ApiResponse<Detail> update(@PathVariable Long id,@Valid @RequestBody AdminFactoryUpdateRequest request) {
        return new ApiResponse<>(200,"Đã cập nhật thông tin xưởng",service.update(id,request));
    }
    @PatchMapping("/{id}/status") public ApiResponse<Detail> status(@PathVariable Long id,
        @Valid @RequestBody AdminFactoryStatusRequest request, Principal principal) {
        return new ApiResponse<>(200,"Đã cập nhật trạng thái xưởng",service.changeStatus(id,request,principal.getName()));
    }
}
