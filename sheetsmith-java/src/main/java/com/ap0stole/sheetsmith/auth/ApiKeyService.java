package com.ap0stole.sheetsmith.auth;

import com.ap0stole.sheetsmith.domain.dto.ApiKeyDto;
import com.ap0stole.sheetsmith.domain.entity.ApiKey;
import com.ap0stole.sheetsmith.domain.entity.User;
import com.ap0stole.sheetsmith.domain.exception.ApiException;
import com.ap0stole.sheetsmith.domain.exception.ErrorCode;
import com.ap0stole.sheetsmith.repository.ApiKeyRepository;
import com.ap0stole.sheetsmith.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/** Keys a person gives to programs that act for them. Each is shown once and can be withdrawn. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ApiKeyService {

    static final String PREFIX = "ssk_";
    private static final int KEY_BYTES = 32;
    private static final int MAX_PER_USER = 20;

    private final ApiKeyRepository keys;
    private final UserRepository users;
    private final CurrentUser currentUser;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    @Transactional
    public ApiKeyDto create(String name) {
        User owner = currentUser.id().flatMap(users::findById)
                .orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_ERROR,
                        "Keys belong to accounts, and this instance runs without them. No key is needed."));
        if (keys.countByUserId(owner.getId()) >= MAX_PER_USER) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "That is " + MAX_PER_USER + " keys already. Delete one first.");
        }
        byte[] raw = new byte[KEY_BYTES];
        random.nextBytes(raw);
        String key = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        ApiKey saved = keys.save(new ApiKey(null, owner, name.strip(), key.substring(0, PREFIX.length() + 5), hash(key),
                LocalDateTime.now(clock), null));
        log.info("User {} created API key {}", owner.getId(), saved.getId());
        return dto(saved, key);
    }

    @Transactional(readOnly = true)
    public List<ApiKeyDto> list() {
        return currentUser.id().map(id -> keys.findByUserIdOrderByCreatedAtDesc(id).stream()
                .map(key -> dto(key, null)).toList()).orElse(List.of());
    }

    @Transactional
    public void delete(Long id) {
        Long me = currentUser.id().orElse(null);
        keys.findById(id).filter(key -> key.getUser().getId().equals(me)).ifPresent(keys::delete);
    }

    /** Who the key acts for, or nobody when it is not one of ours. */
    @Transactional
    public Optional<AuthenticatedUser> authenticate(String presented) {
        if (!presented.startsWith(PREFIX)) {
            return Optional.empty();
        }
        return keys.findByKeyHash(hash(presented)).map(key -> {
            LocalDateTime now = LocalDateTime.now(clock);
            // To the hour: a workflow that runs every second should not write a row every second.
            if (key.getLastUsedAt() == null || key.getLastUsedAt().isBefore(now.minusHours(1))) {
                key.setLastUsedAt(now);
            }
            return new AuthenticatedUser(key.getUser().getId(), key.getUser().getName(), true);
        });
    }

    private static ApiKeyDto dto(ApiKey key, String plain) {
        return new ApiKeyDto(key.getId(), key.getName(), key.getPrefix(), key.getCreatedAt(), key.getLastUsedAt(), plain);
    }

    private static String hash(String key) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every JVM", e);
        }
    }
}
