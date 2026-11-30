package com.nhom10.tmdt.service.user;

import com.cloudinary.Cloudinary;
import com.cloudinary.Uploader;
import com.nhom10.tmdt.config.CloudinaryConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FacebookAvatarServiceTest {
    @Mock Cloudinary cloudinary;
    @Mock Uploader uploader;
    @InjectMocks FacebookAvatarService service;

    private static final String FRESH = "https://platform-lookaside.fbsbx.com/platform/profilepic/?hash=fresh";
    private static final String STORED = "https://res.cloudinary.com/demo/image/upload/v1/users/7/facebook-avatar.jpg";

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "folder", "oilia");
    }

    @Test
    void expiredFacebookLinkIsReplacedWithStoredImage() throws Exception {
        when(cloudinary.uploader()).thenReturn(uploader);
        when(uploader.upload(eq(FRESH), anyMap())).thenReturn(Map.of("secure_url", STORED));

        String result = service.resolve(7L, "https://scontent.fbcdn.net/avatar.jpg?expired=true", FRESH);

        assertEquals(STORED, result);
        verify(uploader).upload(eq(FRESH), argThat(options ->
                "oilia/users/7".equals(options.get("folder")) && "facebook-avatar".equals(options.get("public_id"))));
    }

    @Test
    void customAvatarSurvivesLaterFacebookLogin() {
        String custom = "https://res.cloudinary.com/demo/image/upload/custom-avatar.jpg";
        assertEquals(custom, service.resolve(7L, custom, FRESH));
        verifyNoInteractions(cloudinary);
    }

    @Test
    void storedFacebookCopyDoesNotGetUploadedAgainOnEveryLogin() {
        assertEquals(STORED, service.resolve(7L, STORED, FRESH));
        verifyNoInteractions(cloudinary);
    }

    @Test
    void storageOutageStillRefreshesTheTemporaryLink() throws Exception {
        when(cloudinary.uploader()).thenReturn(uploader);
        when(uploader.upload(eq(FRESH), anyMap())).thenThrow(new IOException("storage unavailable"));
        assertEquals(FRESH, service.resolve(7L, "https://scontent.fbcdn.net/old.jpg", FRESH));
    }

    @Test
    void avatarStorageHasASeparateFiveSecondTimeout() {
        CloudinaryConfig config = new CloudinaryConfig();
        ReflectionTestUtils.setField(config, "cloudName", "demo");
        ReflectionTestUtils.setField(config, "apiKey", "test-key");
        ReflectionTestUtils.setField(config, "apiSecret", "test-secret");
        assertEquals(5, config.facebookAvatarCloudinary().config.timeout);
    }

    @Test
    void untrustedRemoteAddressIsNeverImported() {
        assertEquals(null, service.resolve(7L, null, "https://facebook.com.example.invalid/avatar.jpg"));
        assertEquals(null, service.resolve(7L, null, "http://127.0.0.1/avatar.jpg"));
        verifyNoInteractions(cloudinary);
    }
}
