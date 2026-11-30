package com.nhom10.tmdt.service.user;

import com.nhom10.tmdt.config.JwtService;
import com.nhom10.tmdt.dto.user.UpdateProfileRequest;
import com.nhom10.tmdt.model.User;
import com.nhom10.tmdt.repo.FactoryRepository;
import com.nhom10.tmdt.repo.RoleRepository;
import com.nhom10.tmdt.repo.UserRepository;
import com.nhom10.tmdt.service.imp.EmailSevice;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserAvatarProfileTest {
    @Mock JwtService jwtService;
    @Mock UserRepository users;
    @Mock BCryptPasswordEncoder encoder;
    @Mock RoleRepository roles;
    @Mock FactoryRepository factories;
    @Mock EmailSevice email;
    @Mock FacebookAvatarService facebookAvatars;
    @InjectMocks UserServiceImp service;

    @Test
    void avatarOnlyUpdatePreservesPersonalFieldsAndSurvivesSessionReload() {
        User user = User.builder().id(7L).email("avatar@example.invalid").fullname("Khách hàng")
                .phone("0900000000").birthday("01/01/2000").gender("Nữ").preferredArea("TP.HCM")
                .avatarUrl("https://scontent.fbcdn.net/old.jpg").isVerify(true).build();
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(users.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        String avatar = "https://res.cloudinary.com/demo/image/upload/users/7/new.jpg";

        var profile = service.updateProfile(user.getEmail(), new UpdateProfileRequest(null, null, null, null, null, avatar));

        assertEquals(avatar, profile.avatarUrl());
        assertEquals("Khách hàng", profile.fullname());
        assertEquals("0900000000", profile.phone());
        assertEquals("01/01/2000", profile.birthday());
        assertEquals("Nữ", profile.gender());
        assertEquals("TP.HCM", profile.preferredArea());
        assertEquals(avatar, service.getUserByEmail(user.getEmail()).avatar());
        verify(users).save(user);
    }
}
