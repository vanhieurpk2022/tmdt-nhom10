package com.nhom10.tmdt.service.admin;

import com.nhom10.tmdt.dto.admin.AdminFactoryStatusRequest;
import com.nhom10.tmdt.dto.admin.FactoryRegisterResponse;
import com.nhom10.tmdt.dto.factory.FactoryUpdateRoleRequest;
import com.nhom10.tmdt.enums.FactoryStatus;
import com.nhom10.tmdt.model.Factory;
import com.nhom10.tmdt.model.FactoryImage;
import com.nhom10.tmdt.repo.FactoryImageRepository;
import com.nhom10.tmdt.repo.FactoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
@RequiredArgsConstructor
public class AdminServiceImp implements AdminService{

    private final FactoryRepository factoryRepository;
    private final FactoryImageRepository factoryImageRepository;
    private final AdminFactoryService factoryManagement;

    @Override
    public List<FactoryRegisterResponse> factoryRegister() {
        List<Factory> factories =factoryRepository.findByFactoryStatus(FactoryStatus.PENDING);

        return factories.stream().map(factory -> {
            String avatarUrl = factoryImageRepository.findByFactoryId(factory.getId())
                    .stream()
                    .filter(FactoryImage::isAvatar)
                    .map(FactoryImage::getImageUrl)
                    .findFirst()
                    .orElse(null);

            return FactoryRegisterResponse.builder()
                    .id(factory.getId())
                    .name(factory.getName())
                    .address(factory.getAddress())
                    .factoryStatus(factory.getFactoryStatus())
                    .avatarUrl(avatarUrl)
                    .identity(factory.getIdentity())
                    .licenseUrl(factory.getLicenseUrl())
                    .originInvoiceUrl(factory.getOriginInvoiceUrl())
                    .tcssDocUrl(factory.getTccsDocUrl())
                    .build();
        }).toList();
    }

    @Override
    public void FactoryUpdateRole(FactoryUpdateRoleRequest request) {
        if (request.factoryStatus() != FactoryStatus.ACTIVE && request.factoryStatus() != FactoryStatus.REJECTED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Vui lòng chọn duyệt hoặc từ chối hồ sơ");
        }
        String actor = SecurityContextHolder.getContext().getAuthentication().getName();
        factoryManagement.changeStatus(request.id(),new AdminFactoryStatusRequest(
            request.factoryStatus(),FactoryStatus.PENDING,
            request.factoryStatus() == FactoryStatus.ACTIVE ? "Phê duyệt hồ sơ xưởng từ tổng quan" : "Từ chối hồ sơ xưởng từ tổng quan"),actor);
    }
}
