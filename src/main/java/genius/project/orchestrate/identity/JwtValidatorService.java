package genius.project.orchestrate.identity;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import genius.project.orchestrate.user.UserPrincipal;
import genius.project.orchestrate.user.UserRole;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtValidatorService {

    private final SecretKey signingKey;
    private final String issuer;

    public JwtValidatorService(@Value("${security.jwt.secret}") String secret,
                               @Value("${security.jwt.issuer}") String issuer) {
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.issuer = issuer;
    }

    public String extractUsername(String token) {
        return extractAllClaims(token).getSubject();
    }

    public boolean isTokenValid(String token, UserDetails userDetails) {
        Claims claims = extractAllClaims(token);
        String username = claims.getSubject();
        Date expiration = claims.getExpiration();
        return username.equals(userDetails.getUsername()) && expiration.after(new Date());
    }

    public UserPrincipal principalFrom(Claims claims) {
        String userId = claims.get(JwtService.USER_ID_CLAIM, String.class);
        String email = claims.getSubject();
        if (userId == null || email == null) {
            throw new IllegalArgumentException("Token has no user identity");
        }
        Object roles = claims.get(JwtService.ROLES_CLAIM);
        UserRole role = roles instanceof Collection<?> granted && granted.contains(UserPrincipal.ROLE_ADMIN)
                ? UserRole.ADMIN
                : UserRole.USER;
        return new UserPrincipal(UUID.fromString(userId), email,
                claims.get(JwtService.DISPLAY_NAME_CLAIM, String.class), null, true, role);
    }

    public Claims extractAllClaims(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                .requireIssuer(issuer)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}