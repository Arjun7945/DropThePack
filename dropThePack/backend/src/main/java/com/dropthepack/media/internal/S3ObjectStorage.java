package com.dropthepack.media.internal;

import com.dropthepack.shared.config.DtpProperties;
import java.net.URI;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

/** AWS S3, Cloudflare R2 or MinIO (set DTP_S3_ENDPOINT for the last two). */
@Component
@ConditionalOnProperty(name = "dtp.integrations.storage", havingValue = "s3")
class S3ObjectStorage implements ObjectStorage {

    private final S3Client s3;
    private final S3Presigner presigner;
    private final DtpProperties.Storage cfg;

    S3ObjectStorage(DtpProperties props) {
        this.cfg = props.storage();
        StaticCredentialsProvider creds = StaticCredentialsProvider.create(
                AwsBasicCredentials.create(cfg.accessKey(), cfg.secretKey()));
        S3Configuration s3cfg = S3Configuration.builder().pathStyleAccessEnabled(cfg.endpoint() != null && !cfg.endpoint().isBlank()).build();
        var clientBuilder = S3Client.builder().region(Region.of(cfg.region())).credentialsProvider(creds).serviceConfiguration(s3cfg);
        var presignerBuilder = S3Presigner.builder().region(Region.of(cfg.region())).credentialsProvider(creds).serviceConfiguration(s3cfg);
        if (cfg.endpoint() != null && !cfg.endpoint().isBlank()) {
            clientBuilder.endpointOverride(URI.create(cfg.endpoint()));
            presignerBuilder.endpointOverride(URI.create(cfg.endpoint()));
        }
        this.s3 = clientBuilder.build();
        this.presigner = presignerBuilder.build();
    }

    @Override
    public String presignPut(String key, String contentType, long sizeBytes) {
        PutObjectRequest put = PutObjectRequest.builder().bucket(cfg.bucket()).key(key).contentType(contentType).build();
        return presigner.presignPutObject(PutObjectPresignRequest.builder()
                .signatureDuration(cfg.urlTtl()).putObjectRequest(put).build()).url().toString();
    }

    @Override
    public String presignGet(String key) {
        GetObjectRequest get = GetObjectRequest.builder().bucket(cfg.bucket()).key(key).build();
        return presigner.presignGetObject(GetObjectPresignRequest.builder()
                .signatureDuration(cfg.urlTtl()).getObjectRequest(get).build()).url().toString();
    }

    @Override
    public Optional<Long> sizeOf(String key) {
        try {
            return Optional.of(s3.headObject(HeadObjectRequest.builder().bucket(cfg.bucket()).key(key).build()).contentLength());
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return Optional.empty();
            }
            throw e;
        }
    }
}
