package bg.tues.garmin;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.web.webauthn.api.Bytes;
import org.springframework.security.web.webauthn.api.ImmutablePublicKeyCredentialUserEntity;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialUserEntity;
import org.springframework.security.web.webauthn.management.PublicKeyCredentialUserEntityRepository;
import org.springframework.stereotype.Repository;

/** Shows the accounts to the passkey library. The user name of a passkey is the email. */
@Repository
public class PasskeyUsers implements PublicKeyCredentialUserEntityRepository {

    private static final String SELECT = "SELECT passkey_user_id, email, coalesce(first_name, email) FROM users WHERE ";

    private final JdbcClient jdbc;

    public PasskeyUsers(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public PublicKeyCredentialUserEntity findById(Bytes id) {
        return find("passkey_user_id = ?", id.toBase64UrlString());
    }

    @Override
    public PublicKeyCredentialUserEntity findByUsername(String email) {
        return find("lower(email) = lower(?)", email);
    }

    private PublicKeyCredentialUserEntity find(String condition, String value) {
        return jdbc.sql(SELECT + condition).param(value)
                .query((row, number) -> ImmutablePublicKeyCredentialUserEntity.builder()
                        .id(Bytes.fromBase64(row.getString(1)))
                        .name(row.getString(2))
                        .displayName(row.getString(3))
                        .build())
                .optional().orElse(null);
    }

    @Override
    public void save(PublicKeyCredentialUserEntity user) {
        throw new UnsupportedOperationException("Every account already has an id for passkeys");
    }

    @Override
    public void delete(Bytes id) {
        throw new UnsupportedOperationException("Delete the account instead");
    }
}
