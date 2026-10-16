package org.example.onlinechat.config;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;

import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.Map;

public class JwtUtils {
    public static final  String JWT_SECRET = "aGVhdnlyYWlub25saW5lY2hhdHNoaWtpNjY3ZGlja2dsYXNzcHVzc3lnbGFzc3llcw==";
    public static final  Long JWT_EXPIRATION_TIME = 86_400_000L;

    public static String getJwtSecret(Map<String, Object> map) {
        byte[] keyBytes = Decoders.BASE64.decode(JWT_SECRET);
        SecretKey key = Keys.hmacShaKeyFor(keyBytes);
        return Jwts.builder()
                .signWith(key, SignatureAlgorithm.HS256)
                .addClaims(map)
                .setExpiration(new Date(System.currentTimeMillis()+JWT_EXPIRATION_TIME))
                .compact();
    }
    public static Claims ParserJWT(String token) {
        byte[] keyBytes = Decoders.BASE64.decode(JWT_SECRET);
        SecretKey key = Keys.hmacShaKeyFor(keyBytes);
        return Jwts.parserBuilder()
                .setSigningKey(key)
                .build()
                .parseClaimsJws(token)
                .getBody();
    }

}
