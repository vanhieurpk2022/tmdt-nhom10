package com.nhom10.tmdt.model;

import com.nhom10.tmdt.enums.FactoryRole;
import com.nhom10.tmdt.enums.UserStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Entity
@Table(name="user")
@Getter
@Setter
@ToString
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;
    private String fullname;
    private String username;
    @com.fasterxml.jackson.annotation.JsonIgnore
    @ToString.Exclude
    private String password;
    private String email;
    private String phone;
    private String birthday;
    private String gender;

    @Column(name="preferred_area")
    private String preferredArea;

    @Enumerated(EnumType.STRING)
    @Builder.Default
    @Column(nullable = false)
    private UserStatus  status = UserStatus.ACTIVE;

    @Column(name="created_at")
    @CreationTimestamp
    private LocalDateTime createdAt;

    // Danh sách địa chỉ giao hàng của người dùng
    @OneToMany(mappedBy = "user", cascade = {CascadeType.ALL})
    private List<Address> address;

    @OneToOne(mappedBy = "user",cascade = CascadeType.ALL)
    private Cart cart;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name="factory_id", nullable = true)
    private Factory factory;

    @OneToMany(mappedBy = "user", cascade = CascadeType.ALL)
    @org.springframework.data.rest.core.annotation.RestResource(exported = false)
    @com.fasterxml.jackson.annotation.JsonIgnore
    private List<Order> orders;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name="user_role", joinColumns = @JoinColumn(name="user_id"),
    inverseJoinColumns = @JoinColumn(name="role_id"))
    @Builder.Default
    private Set<Role> roles = new HashSet<>();

    @OneToMany(mappedBy = "user")
    private List<Review> reviews;

    @OneToMany(mappedBy = "user")
    private List<WishList> wishLists;

    @Column(name = "email_verified", nullable = false)
    @Builder.Default
    private boolean isVerify = false;

    @Column(name="code_active")
    @com.fasterxml.jackson.annotation.JsonIgnore
    @ToString.Exclude
    private String codeActive;

    @Column(name="avatar_url", columnDefinition = "TEXT")
    private String avatarUrl;

    @Column(name="cskh_note", columnDefinition = "TEXT")
    private String cskhNote;

    @Column(name="store_credit")
    @Builder.Default
    private Double storeCredit = 0.0;

    @Enumerated(EnumType.STRING)
    @Column(name = "factory_role")
    private FactoryRole factoryRole;

    @Column(name = "factory_position")
    private String factoryPosition;

    @Column(name="verify_code_expires_at")
    private LocalDateTime verifyCodeExpiresAt;
}
