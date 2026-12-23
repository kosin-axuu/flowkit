package cn.axuu.flowkit.admin.security;

import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.config.AdminProperties;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

/**
 * 密码传输加密（M11）：浏览器 WebCrypto RSA-OAEP(SHA-256) 公钥加密 -> 本服务私钥解密。
 * 模式 flowkit.security.login-encryption=rsa-oaep(默认,强制密文)|plain(仅限开发调试)。
 * 密钥：默认启动生成 2048 位（重启轮换，前端持旧公钥解密失败会提示刷新重试）；
 * 多实例/重启不变配 flowkit.security.rsa-private-key 为 PKCS#8 PEM 即固定。
 */
@Service
public class PasswordCrypto {
    private static final String TRANSFORMATION = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding";
    private final AdminProperties props;
    private RSAPrivateKey privateKey;
    private String publicSpkiB64;

    public PasswordCrypto(AdminProperties props) {
        this.props = props;
    }

    @PostConstruct
    public void init() {
        try {
            String pem = props.getSecurity().getRsaPrivateKey();
            if (pem != null && !pem.isBlank()) {
                String body = pem.replace("-----BEGIN PRIVATE KEY-----", "")
                        .replace("-----END PRIVATE KEY-----", "")
                        .replaceAll("\\s", "");
                privateKey = (RSAPrivateKey) KeyFactory.getInstance("RSA")
                        .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(body)));
            } else {
                KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
                kpg.initialize(2048);
                var pair = kpg.generateKeyPair();
                privateKey = (RSAPrivateKey) pair.getPrivate();
                publicSpkiB64 = Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());
                return;
            }
            // 固定私钥模式：从私钥模数/公钥指数重建公钥 SPKI（PKCS#8 RSAPrivateCrtKey）
            if (privateKey instanceof java.security.interfaces.RSAPrivateCrtKey crt) {
                RSAPublicKey pub = (RSAPublicKey) KeyFactory.getInstance("RSA")
                        .generatePublic(new java.security.spec.RSAPublicKeySpec(crt.getModulus(), crt.getPublicExponent()));
                publicSpkiB64 = Base64.getEncoder().encodeToString(pub.getEncoded());
            }
        } catch (Exception e) {
            throw new IllegalStateException("RSA 登录密钥初始化失败: " + e.getMessage(), e);
        }
    }

    public boolean enforced() {
        return !"plain".equalsIgnoreCase(props.getSecurity().getLoginEncryption());
    }

    /**
     * 前端取公钥：SPKI DER 的 base64（WebCrypto importKey('spki') 直接可用）。
     */
    public String publicKeySpkiBase64() {
        return publicSpkiB64;
    }

    /**
     * 口令入站统一入口：rsa-oaep 模式下必须解出合法密文，明文/坏包一律业务拒绝。
     */
    public String open(String value) {
        if (!enforced())
            return value;
        if (value == null || value.isBlank())
            throw new BizException("密码密文为空");
        byte[] ct;
        try {
            ct = Base64.getDecoder().decode(value);
        } catch (IllegalArgumentException e) {
            throw new BizException("密码必须经 RSA-OAEP(SHA-256) 加密传输，拒绝明文");
        }
        if (ct.length != privateKey.getModulus().bitLength() / 8)
            throw new BizException("密码必须经 RSA-OAEP(SHA-256) 加密传输，拒绝明文；若已是密文则公钥已轮换，请刷新页面重试");
        try {
            Cipher c = Cipher.getInstance("RSA/ECB/OAEPPadding"); // 铁坑：JDK 具名套件 MGF1 默认 SHA-1，WebCrypto/Node 用 SHA-256，必须显式对齐
            c.init(Cipher.DECRYPT_MODE, privateKey, new javax.crypto.spec.OAEPParameterSpec("SHA-256", "MGF1", java.security.spec.MGF1ParameterSpec.SHA256, javax.crypto.spec.PSource.PSpecified.DEFAULT));
            return new String(c.doFinal(ct), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new BizException("密码解密失败（公钥已轮换或密文损坏），请刷新页面后重新输入");
        }
    }
}