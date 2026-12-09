package com.finance.backend.receipts;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageOptions;

/**
 * GCS storage. Credentials: the JSON key in {@code app.storage.gcs.credentials-file} when set
 * (local development), otherwise Google's default credentials (the VM's attached service account).
 */
@Configuration
@ConditionalOnProperty(name = "app.storage.type", havingValue = "gcs")
public class GcsStorageConfig {

    @Bean
    Storage gcsStorage(@Value("${app.storage.gcs.credentials-file:}") String credentialsFile) throws IOException {
        if (!StringUtils.hasText(credentialsFile)) {
            return StorageOptions.getDefaultInstance().getService();
        }
        try (InputStream in = Files.newInputStream(Path.of(credentialsFile))) {
            return StorageOptions.newBuilder()
                    .setCredentials(GoogleCredentials.fromStream(in))
                    .build()
                    .getService();
        }
    }

    @Bean
    ReceiptStorage gcsReceiptStorage(Storage gcsStorage, @Value("${app.storage.bucket:}") String bucket) {
        if (!StringUtils.hasText(bucket)) {
            throw new IllegalStateException("app.storage.bucket (RECEIPTS_BUCKET) must be set when app.storage.type=gcs");
        }
        return new GcsReceiptStorage(gcsStorage, bucket);
    }
}
