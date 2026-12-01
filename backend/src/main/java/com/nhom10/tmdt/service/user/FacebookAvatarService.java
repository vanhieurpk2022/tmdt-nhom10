package com.nhom10.tmdt.service.user;

import com.cloudinary.Cloudinary;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.util.Map;
import java.util.Set;

@Service
@Slf4j
public class FacebookAvatarService {
    private static final Set<String> FACEBOOK_DOMAINS = Set.of("facebook.com", "fbcdn.net", "fbsbx.com");
    private final Cloudinary cloudinary;

    public FacebookAvatarService(@Qualifier("facebookAvatarCloudinary") Cloudinary cloudinary) {
        this.cloudinary = cloudinary;
    }

    @Value("${cloudinary.folder}")
    private String folder;

    public String resolve(Long userId, String currentAvatar, String facebookAvatar) {
        // Ảnh khách tự chọn được ưu tiên, kể cả khi đăng nhập lại bằng Facebook.
        if (currentAvatar != null && !currentAvatar.isBlank() && !isFacebookImage(currentAvatar)) {
            return currentAvatar;
        }
        if (userId == null || !isFacebookImage(facebookAvatar)) return currentAvatar;

        try {
            // Lưu một bản ổn định vì liên kết ảnh từ Facebook có thời hạn.
            var result = cloudinary.uploader().upload(facebookAvatar, Map.of(
                    "folder", folder + "/users/" + userId,
                    "public_id", "facebook-avatar",
                    "resource_type", "image",
                    "overwrite", true
            ));
            Object secureUrl = result.get("secure_url");
            if (secureUrl instanceof String url && url.startsWith("https://")) return url;
        } catch (Exception exception) {
            // Kho ảnh tạm lỗi không được làm đăng nhập thất bại. Không ghi URL có chữ ký vào log.
            log.warn("Could not store Facebook avatar for user {} ({})", userId, exception.getClass().getSimpleName());
        }
        return facebookAvatar;
    }

    private boolean isFacebookImage(String value) {
        if (value == null || value.isBlank()) return false;
        try {
            URI uri = URI.create(value);
            String host = uri.getHost();
            if (!"https".equalsIgnoreCase(uri.getScheme()) || host == null || uri.getUserInfo() != null) return false;
            String normalizedHost = host.toLowerCase(java.util.Locale.ROOT);
            return FACEBOOK_DOMAINS.stream().anyMatch(domain -> normalizedHost.equals(domain) || normalizedHost.endsWith("." + domain));
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }
}
