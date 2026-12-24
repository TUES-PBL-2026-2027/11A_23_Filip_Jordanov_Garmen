package bg.tues.garmin;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Encrypts API keys with AES-256-GCM. The secret is only in the private .env file. */
@Component
public class KeyVault {

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecureRandom random = new SecureRandom();
    private final SecretKeySpec secret;

    public KeyVault(@Value("${kinora.encryption-key}") String encryptionKey) {
        byte[] bytes = Base64.getDecoder().decode(encryptionKey.strip());
        if (bytes.length != 32) {
            throw new IllegalStateException("ENCRYPTION_KEY is missing or wrong in .env. Start the app with ./start.sh.");
        }
        this.secret = new SecretKeySpec(bytes, "AES");
    }

    /** The result starts with a random nonce, so the same key never looks the same twice. */
    public byte[] encrypt(String text) {
        byte[] nonce = new byte[NONCE_BYTES];
        random.nextBytes(nonce);
        byte[] encrypted = run(Cipher.ENCRYPT_MODE, nonce, text.getBytes(StandardCharsets.UTF_8));
        byte[] result = Arrays.copyOf(nonce, NONCE_BYTES + encrypted.length);
        System.arraycopy(encrypted, 0, result, NONCE_BYTES, encrypted.length);
        return result;
    }

    public String decrypt(byte[] data) {
        byte[] nonce = Arrays.copyOf(data, NONCE_BYTES);
        byte[] encrypted = Arrays.copyOfRange(data, NONCE_BYTES, data.length);
        return new String(run(Cipher.DECRYPT_MODE, nonce, encrypted), StandardCharsets.UTF_8);
    }

    private byte[] run(int mode, byte[] nonce, byte[] input) {
        try {
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(mode, secret, new GCMParameterSpec(TAG_BITS, nonce));
            return cipher.doFinal(input);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not read or write an encrypted API key", e);
        }
    }
}
