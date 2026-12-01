package com.nhom10.tmdt.model;

import com.nhom10.tmdt.enums.FactoryStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.Instant;

@Entity @Table(name = "factory_status_history")
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class FactoryStatusHistory {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "factory_id", nullable = false) private Factory factory;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.VARCHAR) @Column(name = "previous_status", length = 32) private FactoryStatus previousStatus;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.VARCHAR) @Column(nullable = false, length = 32) private FactoryStatus status;
    @Column(nullable = false, length = 500) private String reason;
    @Column(name = "changed_by", nullable = false) private String changedBy;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
}
