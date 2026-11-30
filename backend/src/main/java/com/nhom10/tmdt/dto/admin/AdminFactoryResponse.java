package com.nhom10.tmdt.dto.admin;

import com.nhom10.tmdt.enums.FactoryStatus;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

public final class AdminFactoryResponse {
    private AdminFactoryResponse() {}
    public record Summary(Long id, String name, String address, String representative, String phone,
                          String ownerName, String ownerEmail, String avatarUrl, Integer typeFactory,
                          FactoryStatus status, long productCount, long orderCount, LocalDateTime createdAt) {}
    public record Stats(long total, long active, long pending, long unavailable) {}
    public record Page(List<Summary> content, int page, int size, long totalElements, int totalPages, Stats stats) {}
    public record Document(String label, String url) {}
    public record History(Long id, FactoryStatus previousStatus, FactoryStatus status, String reason,
                          String changedBy, Instant createdAt) {}
    public record Detail(Summary summary, String description, String identity, String bankName,
                         String accountNumber, String accountHolder, long staffCount, Double customServiceFee,
                         LocalDateTime updatedAt, List<Document> documents, List<FactoryStatus> nextStatuses,
                         List<History> history) {}
}
