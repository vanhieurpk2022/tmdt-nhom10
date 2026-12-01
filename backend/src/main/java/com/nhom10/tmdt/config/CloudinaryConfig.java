package com.nhom10.tmdt.config;

import com.cloudinary.Cloudinary;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.util.ObjectUtils;

import java.util.HashMap;
import java.util.Map;

@Configuration
public class CloudinaryConfig {

    @Value("${cloudinary.cloud-name}")
    private String cloudName;
    @Value("${cloudinary.api-key}")
    private String apiKey;
    @Value("${cloudinary.api-secret}")
    private String apiSecret;

    @Bean
    @Primary
    public Cloudinary cloudinary() {
        return new Cloudinary(configuration());
    }

    @Bean("facebookAvatarCloudinary")
    public Cloudinary facebookAvatarCloudinary() {
        Map<String, Object> config = configuration();
        // SDK HTTP5 dùng timeout theo giây ở cấu hình client, không phải trong upload options.
        config.put("timeout", 5);
        return new Cloudinary(config);
    }

    private Map<String, Object> configuration() {
        Map<String, Object> config = new HashMap<>();
        config.put("cloud_name",cloudName);
        config.put("api_key",apiKey);
        config.put("api_secret", apiSecret);

        return config;
    }

}
