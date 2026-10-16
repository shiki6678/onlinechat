package org.example.onlinechat.config;

import com.aliyun.oss.*;
import com.aliyun.oss.common.auth.CredentialsProviderFactory;
import com.aliyun.oss.common.auth.EnvironmentVariableCredentialsProvider;
import com.aliyun.oss.common.comm.SignVersion;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

@Component
public class AliOSSUtils {

    private static final String ENDPOINT = "https://oss-cn-beijing.aliyuncs.com";
    private static final String BUCKET_NAME = "heavyrain";
    private static final String REGION = "cn-beijing";

    public String upload(MultipartFile file) throws IOException {
        // 在 try 块外部声明 credentialsProvider
        EnvironmentVariableCredentialsProvider credentialsProvider;
        try {
            credentialsProvider = CredentialsProviderFactory.newEnvironmentVariableCredentialsProvider();
        } catch (com.aliyuncs.exceptions.ClientException e) {
            throw new RuntimeException("读取OSS访问凭证失败，请检查环境变量 OSS_ACCESS_KEY_ID 和 OSS_ACCESS_KEY_SECRET 是否已正确设置", e);
        }

        ClientBuilderConfiguration config = new ClientBuilderConfiguration();
        config.setSignatureVersion(SignVersion.V4);

        OSS ossClient = OSSClientBuilder.create()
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

        } catch (OSSException oe) {
            // OSS 服务端返回的错误（如权限不足、Bucket 不存在等）
            throw new RuntimeException("OSS服务端错误，ErrorCode: " + oe.getErrorCode()
                    + "，ErrorMessage: " + oe.getErrorMessage(), oe);
        } catch (ClientException ce) {
            // 客户端与 OSS 通信时的错误（如网络不可用）
            throw new RuntimeException("与OSS通信失败：" + ce.getMessage(), ce);
        } finally {
            if (ossClient != null) {
                ossClient.shutdown();
            }
        }
    }
}