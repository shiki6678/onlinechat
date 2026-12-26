package org.example.onlinechat.config;

import com.aliyun.oss.*;
import com.aliyun.oss.common.auth.CredentialsProviderFactory;
import com.aliyun.oss.common.auth.EnvironmentVariableCredentialsProvider;
import com.aliyun.oss.common.comm.SignVersion;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.common.exception.ExternalServiceException;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Set;
import java.util.UUID;

@Component
public class AliOSSUtils {

    private static final String ENDPOINT = "https://oss-cn-beijing.aliyuncs.com";
    private static final String BUCKET_NAME = "heavyrain";
    private static final String REGION = "cn-beijing";

    public String uploadAvatar(MultipartFile avatar) {
        if (avatar.isEmpty()) {
            throw new BusinessException(ErrorCode.AVATAR_EMPTY);
        }
        if (avatar.getSize() > 2L * 1024 * 1024) {
            throw new BusinessException(ErrorCode.UPLOAD_TOO_LARGE);
        }
        String contentType = avatar.getContentType();
        if (contentType == null
                || !Set.of("image/jpeg", "image/png", "image/webp", "image/gif")
                .contains(contentType)) {
            throw new BusinessException(ErrorCode.AVATAR_TYPE_UNSUPPORTED);
        }
        return upload(avatar);
    }

    public String upload(MultipartFile file) {
        OSS ossClient = null;

        try {
            EnvironmentVariableCredentialsProvider credentialsProvider =
                    CredentialsProviderFactory.newEnvironmentVariableCredentialsProvider();

            ClientBuilderConfiguration config = new ClientBuilderConfiguration();
            config.setSignatureVersion(SignVersion.V4);

            ossClient = OSSClientBuilder.create()
                    .endpoint(ENDPOINT)
                    .credentialsProvider(credentialsProvider)
                    .clientConfiguration(config)
                    .region(REGION)
                    .build();

            try (InputStream inputStream = file.getInputStream()) {
                String originalFilename = file.getOriginalFilename();
                String extension = "";
                if (originalFilename != null && originalFilename.contains(".")) {
                    extension = originalFilename.substring(originalFilename.lastIndexOf("."));
                }
                String objectName = "avatar/" + UUID.randomUUID().toString().replace("-", "") + extension;

                ossClient.putObject(BUCKET_NAME, objectName, inputStream);

                return "https://" + BUCKET_NAME + "." + ENDPOINT.split("//")[1] + "/" + objectName;
            }
        } catch (com.aliyuncs.exceptions.ClientException
                 | OSSException
                 | ClientException
                 | IOException e) {
            throw new ExternalServiceException(ErrorCode.FILE_UPLOAD_FAILED);
        } finally {
            if (ossClient != null) {
                ossClient.shutdown();
            }
        }
    }
}
