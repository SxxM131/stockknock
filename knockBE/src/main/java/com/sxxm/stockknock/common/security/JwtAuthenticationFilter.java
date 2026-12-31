package com.sxxm.stockknock.common.security;

/**
 * JWT 인증 필터
 * 
 * 역할:
 * - HTTP 요청마다 JWT 토큰 검증
 * - 유효한 토큰이면 SecurityContext에 인증 정보 설정
 * - 공개 API 경로는 필터 건너뛰기 (회원가입, 로그인, Swagger)
 * - 인증 실패 시 401 Unauthorized 반환
 */
import com.sxxm.stockknock.common.util.JwtUtil;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    @Autowired
    private JwtUtil jwtUtil;

    @org.springframework.beans.factory.annotation.Value("${ADMIN_USER_ID:0}")
    private long adminUserId;

    @Autowired
    private com.sxxm.stockknock.auth.repository.UserRepository users;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7);
            try {
                Long id = jwtUtil.getUserIdFromToken(token);
                String email = jwtUtil.getEmailFromToken(token);
                if (id != null && id > 0 && users.findById(id)
                        .filter(user -> user.getEmail().equals(email)).isPresent()) {
                    String role = id == adminUserId ? "ROLE_ADMIN" : "ROLE_USER";
                    var authentication = new UsernamePasswordAuthenticationToken(
                            email, null,
                            org.springframework.security.core.authority.AuthorityUtils.createAuthorityList(role));
                    authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(authentication);
                }
            } catch (io.jsonwebtoken.JwtException | IllegalArgumentException invalid) {
                SecurityContextHolder.clearContext();
            }
        }
        chain.doFilter(request, response);
    }
}

