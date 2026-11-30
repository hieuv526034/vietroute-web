package vn.vietroute.auth.service;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;
import vn.vietroute.auth.dto.UserDTO;
import vn.vietroute.auth.entity.User;
import vn.vietroute.common.config.application.AppSettings;
import vn.vietroute.common.constant.ApplicationConstants.SystemActor;
import vn.vietroute.common.constant.ErrorCode;
import vn.vietroute.common.exception.BusinessException;

/** Ký/xác minh bằng Nimbus của Spring Security; không tự cài đặt thuật toán JWT. */
@Service
public class JwtService {

    private final AppSettings settings;

    private final Clock clock;

    private final JwtEncoder encoder;

    private final NimbusJwtDecoder decoder;

    public JwtService(AppSettings settings, Clock clock) {
        this.settings = settings;
        this.clock = clock;
        encoder = new NimbusJwtEncoder(new ImmutableSecret<>(settings.getJwtKey()));
        decoder = NimbusJwtDecoder.withSecretKey(settings.getJwtKey()).macAlgorithm(MacAlgorithm.HS256).build();
        OAuth2TokenValidator<Jwt> audience = token ->
            token.getAudience().contains(settings.getJwtAudience())
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
        // Nimbus kiểm chữ ký/thời hạn; bộ validator bổ sung issuer và audience đúng ứng dụng.
        decoder.setJwtValidator(
            new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(settings.getJwtIssuer()),
                audience
            )
        );
    }

    /** Vai trò trong JWT phục vụ mô tả; filter vẫn đọc DB để áp dụng khóa/thu hồi quyền ngay. */
    public UserDTO issue(User user) {
        return issue(user, false);
    }

    /** Cấp JWT với thời hạn mở rộng khi người dùng chọn ghi nhớ đăng nhập. */
    public UserDTO issue(User user, boolean rememberMe) {
        // Chặn cả lời gọi nội bộ: system không bao giờ được cấp JWT dù có lỗi ở caller.
        if (user.getId() == SystemActor.ID) {
            throw new BusinessException(ErrorCode.TOKEN_INVALID);
        }
        Instant now = Instant.now(clock);
        Duration lifetime = settings.getAccessTokenLifetime();
        if (rememberMe && lifetime.compareTo(Duration.ofDays(7)) < 0) {
            lifetime = Duration.ofDays(7);
        }
        Instant expires = now.plus(lifetime);
        JwtClaimsSet claims = JwtClaimsSet.builder()
            .issuer(settings.getJwtIssuer())
            .subject(user.getId().toString())
            .audience(List.of(settings.getJwtAudience()))
            .issuedAt(now)
            .notBefore(now)
            .expiresAt(expires)
            .id(UUID.randomUUID().toString())
            .claim("username", user.getUsername())
            .claim("roles", user.getRoles().stream().sorted().toList())
            .claim("tokenVersion", user.getTokenVersion())
            .build();
        String token = encoder
            .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
            .getTokenValue();
        UserDTO result = new UserDTO();
        result.setAccessToken(token);
        result.setTokenType("Bearer");
        result.setExpiresAt(expires);
        result.setUser(UserDTO.from(user));
        return result;
    }

    /** Chặn token quá dài, xác minh bằng Nimbus rồi bắt buộc đủ exp/iat/jti trước khi filter đọc tài khoản. */
    public Jwt decode(String token) {
        if (token.length() > 8192) {
            throw new BadJwtException("Token exceeds the supported size");
        }
        Jwt decoded = decoder.decode(token);
        if (decoded.getExpiresAt() == null || decoded.getIssuedAt() == null || decoded.getId() == null) {
            throw new BadJwtException("Required token claims are missing");
        }
        return decoded;
    }
}
