package cl.duoc.louaraya.identity;

import cl.duoc.louaraya.common.ApiFailure;
import cl.duoc.louaraya.common.Bearer;
import cl.duoc.louaraya.common.Profile;
import cl.duoc.louaraya.common.JpegPhoto;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

@Service
class IdentityService implements ApplicationRunner {
    record Login(String alias, String password) {}
    record Registration(String name, String alias, String password, Integer avatar, String contact, String avatarPhoto) {}
    record Session(String token, Profile profile) {}
    record RecoveryCode(String code) {}
    record PasswordReset(String alias, String recoveryCode, String newPassword) {}
    private record Credentials(long id, String hash) {}

    private static final String PROFILE_COLUMNS = """
        p.id, p.name, p.alias, p.role, p.avatar, p.contact, p.notifications_enabled, p.preferred_category, p.avatar_image_reference
        """;
    private static final Pattern ALIAS = Pattern.compile("[a-z0-9._-]{3,40}");
    private static final Pattern RECOVERY_CODE = Pattern.compile("[A-Za-z0-9_-]{32}");
    private static final Set<String> CATEGORIES = Set.of("INTERIOR_DECORATION", "WEDDINGS", "FESTIVALS", "TRAVEL");

    private final JdbcClient db;
    private final SecureRandom random = new SecureRandom();
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(11);
    private final String dummyHash = passwords.encode("comprobacion-sin-cuenta");
    private final long sessionSeconds;
    private final String demoPassword;

    IdentityService(JdbcClient db, @Value("${louaraya.session-hours}") long sessionHours,
                    @Value("${louaraya.demo-password}") String demoPassword) {
        this.db = db;
        this.sessionSeconds = Math.multiplyExact(sessionHours, 3600);
        this.demoPassword = demoPassword;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (demoPassword.isBlank()) {
            return;
        }
        validatePassword(demoPassword);
        seed(1L, "Cliente de demostración", "cliente.demo", Profile.Role.CLIENT, 0);
        seed(2L, "Administración de Lou Araya", "admin.demo", Profile.Role.ADMIN, 1);
        seed(3L, "Segundo cliente", "cliente2.demo", Profile.Role.CLIENT, 2);
        seed(null, "Encargado de catálogo", "catalogo.demo", Profile.Role.CATALOG_MANAGER, 3);
        seed(null, "Encargado de bodega", "bodega.demo", Profile.Role.STOCK_MANAGER, 4);
    }

    private void seed(Long id, String name, String alias, Profile.Role role, int avatar) {
        boolean exists = db.sql("SELECT count(*) FROM profiles WHERE id = :id OR alias = :alias")
                .param("id", id).param("alias", alias).query(Integer.class).single() > 0;
        if (exists) {
            return;
        }

        var insert = db.sql("""
                INSERT INTO profiles (id, name, alias, password_hash, role, avatar, contact)
                VALUES (%s, :name, :alias, :hash, :role, :avatar, '')
                """.formatted(id == null ? "DEFAULT" : ":id"));
        if (id != null) {
            insert.param("id", id);
        }
        insert.param("name", name).param("alias", alias).param("hash", passwords.encode(demoPassword))
                .param("role", role.name()).param("avatar", avatar).update();
    }

    @Transactional
    public Session login(Login input) {
        String alias = normalizeAlias(input.alias());
        String password = input.password();
        if (password == null || password.length() > 100 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw invalidCredentials();
        }
        Credentials credentials = db.sql("SELECT id, password_hash FROM profiles WHERE alias = :alias FOR UPDATE")
                .param("alias", alias)
                .query((row, n) -> new Credentials(row.getLong(1), row.getString(2)))
                .optional().orElse(null);
        if (!passwords.matches(password, credentials == null ? dummyHash : credentials.hash()) || credentials == null) {
            throw invalidCredentials();
        }
        return issue(profileById(credentials.id()));
    }

    @Transactional
    public Session register(Registration input) {
        String alias = validateAlias(input.alias());
        String name = validateName(input.name());
        String password = validatePassword(input.password());
        String contact = validateContact(input.contact());
        int avatar = validateAvatar(input.avatar() == null ? 0 : input.avatar());

        try {
            var key = new org.springframework.jdbc.support.GeneratedKeyHolder();
            db.sql("""
                    INSERT INTO profiles (name, alias, password_hash, role, avatar, contact)
                    VALUES (:name, :alias, :hash, 'CLIENT', :avatar, :contact)
                    """)
                    .param("name", name).param("alias", alias).param("hash", passwords.encode(password))
                    .param("avatar", avatar).param("contact", contact).update(key, "id");
            long id = key.getKey().longValue();
            if (input.avatarPhoto() != null) savePhoto(id, input.avatarPhoto());
            return issue(profileById(id));
        } catch (DuplicateKeyException conflict) {
            throw ApiFailure.field("alias", "Ese nombre de usuario ya está registrado.");
        }
    }

    Profile profile(String authorization) {
        String digest = digest(Bearer.require(authorization));
        return db.sql("SELECT " + PROFILE_COLUMNS + """
                 FROM profiles p JOIN sessions s ON s.profile_id = p.id
                 WHERE s.token_hash = :token AND s.expires_at > :now
                """)
                .param("token", digest).param("now", Instant.now().getEpochSecond())
                .query(Profile.class).optional().orElseThrow(ApiFailure::unauthorized);
    }

    @Transactional
    public void logout(String authorization) {
        db.sql("DELETE FROM sessions WHERE token_hash = :token")
                .param("token", digest(Bearer.require(authorization))).update();
    }

    @Transactional
    public RecoveryCode generateRecoveryCode(String authorization) {
        long id = profile(authorization).id();
        db.sql("SELECT id FROM profiles WHERE id = :id FOR UPDATE")
                .param("id", id).query(Long.class).optional().orElseThrow(ApiFailure::unauthorized);
        profile(authorization);

        String code = randomToken(24);
        db.sql("UPDATE profiles SET recovery_code_hash = :hash WHERE id = :id")
                .param("hash", digest(code)).param("id", id).update();
        return new RecoveryCode(code);
    }

    @Transactional
    public void resetPassword(PasswordReset input) {
        String alias = normalizeAlias(input.alias());
        String code = input.recoveryCode() == null ? "" : input.recoveryCode().trim();
        if (!ALIAS.matcher(alias).matches() || !RECOVERY_CODE.matcher(code).matches()) {
            throw invalidRecoveryCode();
        }
        String password = validatePassword(input.newPassword(), "newPassword");
        String recoveryHash = digest(code);
        long id = db.sql("""
                SELECT id FROM profiles WHERE alias = :alias AND recovery_code_hash = :recoveryHash FOR UPDATE
                """)
                .param("alias", alias).param("recoveryHash", recoveryHash).query(Long.class)
                .optional().orElseThrow(IdentityService::invalidRecoveryCode);

        int changed = db.sql("""
                UPDATE profiles SET password_hash = :hash, recovery_code_hash = NULL
                WHERE id = :id AND recovery_code_hash = :recoveryHash
                """)
                .param("hash", passwords.encode(password)).param("id", id).param("recoveryHash", recoveryHash).update();
        if (changed == 0) {
            throw invalidRecoveryCode();
        }
        db.sql("DELETE FROM sessions WHERE profile_id = :id").param("id", id).update();
    }

    @Transactional
    public Profile update(String authorization, JsonNode updates) {
        Profile current = profile(authorization);
        if (!updates.isObject()) {
            throw ApiFailure.badRequest("El perfil no es válido.");
        }
        String name = updates.has("name") ? validateName(text(updates, "name")) : current.name();
        String alias = updates.has("alias") ? validateAlias(text(updates, "alias")) : current.alias();
        String contact = updates.has("contact") ? validateContact(text(updates, "contact")) : current.contact();
        int avatar = current.avatar();
        if (updates.has("avatar")) {
            JsonNode field = updates.get("avatar");
            if (!field.isIntegralNumber() || !field.canConvertToInt()) {
                throw ApiFailure.field("avatar", "Elige un avatar válido.");
            }
            avatar = validateAvatar(field.intValue());
        }
        boolean notifications = current.notificationsEnabled();
        if (updates.has("notificationsEnabled")) {
            JsonNode field = updates.get("notificationsEnabled");
            if (!field.isBoolean()) {
                throw ApiFailure.badRequest("La preferencia de avisos no es válida.");
            }
            notifications = field.booleanValue();
        }
        String category = current.preferredCategory();
        if (updates.has("preferredCategory")) {
            category = text(updates, "preferredCategory");
            if (category != null && !CATEGORIES.contains(category)) {
                throw ApiFailure.field("preferredCategory", "Selecciona una categoría válida.");
            }
        }

        try {
            db.sql("""
                    UPDATE profiles SET name = :name, alias = :alias, avatar = :avatar, contact = :contact,
                        notifications_enabled = :notifications, preferred_category = :category WHERE id = :id
                    """)
                    .param("name", name).param("alias", alias).param("avatar", avatar).param("contact", contact)
                    .param("notifications", notifications).param("category", category).param("id", current.id()).update();
        } catch (DuplicateKeyException conflict) {
            throw ApiFailure.field("alias", "Ese nombre de usuario ya está registrado.");
        }
        if (updates.path("replaceAvatarPhoto").asBoolean(false)) {
            JsonNode photo = updates.get("avatarPhoto");
            if (photo == null || photo.isNull()) {
                db.sql("UPDATE profiles SET avatar_image = NULL, avatar_image_reference = NULL WHERE id = :id")
                        .param("id", current.id()).update();
            } else {
                if (!photo.isTextual()) throw ApiFailure.badRequest("La foto de perfil no es válida.");
                savePhoto(current.id(), photo.textValue());
            }
        }
        return profileById(current.id());
    }

    private void savePhoto(long id, String encoded) {
        byte[] bytes = JpegPhoto.fromBase64(encoded);
        db.sql("UPDATE profiles SET avatar_image = :photo, avatar_image_reference = :reference WHERE id = :id")
                .param("photo", bytes).param("reference", "avatar:" + JpegPhoto.digest(bytes))
                .param("id", id).update();
    }

    byte[] profilePhoto(String authorization) {
        return db.sql("SELECT avatar_image FROM profiles WHERE id = :id AND avatar_image IS NOT NULL")
                .param("id", profile(authorization).id()).query((row, number) -> row.getBytes(1)).optional()
                .orElseThrow(() -> ApiFailure.notFound("El perfil no tiene una foto disponible."));
    }

    private Profile profileById(long id) {
        return db.sql("SELECT " + PROFILE_COLUMNS + " FROM profiles p WHERE id = :id")
                .param("id", id).query(Profile.class).single();
    }

    private Session issue(Profile profile) {
        String token = randomToken(32);
        long now = Instant.now().getEpochSecond();
        db.sql("DELETE FROM sessions WHERE expires_at <= :now").param("now", now).update();
        db.sql("INSERT INTO sessions (token_hash, profile_id, expires_at) VALUES (:hash, :profile, :expires)")
                .param("hash", digest(token)).param("profile", profile.id()).param("expires", now + sessionSeconds).update();
        return new Session(token, profile);
    }

    private String randomToken(int bytes) {
        byte[] entropy = new byte[bytes];
        random.nextBytes(entropy);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(entropy);
    }

    private static String digest(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static ApiFailure invalidCredentials() {
        return new ApiFailure(HttpStatus.UNAUTHORIZED, "El nombre de usuario o la contraseña no coinciden.");
    }

    private static ApiFailure invalidRecoveryCode() {
        return ApiFailure.badRequest("El nombre de usuario o el código de recuperación no son válidos.");
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value.isNull()) {
            return null;
        }
        if (!value.isTextual()) {
            throw ApiFailure.field(field, "El campo no es válido.");
        }
        return value.textValue();
    }

    private static String normalizeAlias(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private static String validateAlias(String value) {
        String alias = normalizeAlias(value);
        if (!ALIAS.matcher(alias).matches()) {
            throw ApiFailure.field("alias", "Usa entre 3 y 40 letras sin tildes, números, puntos o guiones.");
        }
        return alias;
    }

    private static String validateName(String value) {
        String name = value == null ? "" : value.trim();
        if (name.length() < 2 || name.length() > 80) {
            throw ApiFailure.field("name", "Escribe un nombre de entre 2 y 80 caracteres.");
        }
        return name;
    }

    private static String validateContact(String value) {
        String contact = value == null ? "" : value.trim();
        if (contact.length() > 100) {
            throw ApiFailure.field("contact", "El contacto admite hasta 100 caracteres.");
        }
        return contact;
    }

    private static int validateAvatar(int value) {
        if (value < 0 || value >= 8) {
            throw ApiFailure.field("avatar", "Elige un avatar válido.");
        }
        return value;
    }

    private static String validatePassword(String value) {
        return validatePassword(value, "password");
    }

    private static String validatePassword(String value, String field) {
        if (value == null || value.length() < 8 || value.length() > 20
                || value.getBytes(StandardCharsets.UTF_8).length > 72
                || value.chars().noneMatch(Character::isUpperCase)
                || value.chars().noneMatch(Character::isDigit)
                || value.chars().noneMatch(c -> !Character.isLetterOrDigit(c) && !Character.isWhitespace(c))) {
            throw ApiFailure.field(field, "Usa entre 8 y 20 caracteres con una mayúscula, un número y un símbolo.");
        }
        return value;
    }
}
