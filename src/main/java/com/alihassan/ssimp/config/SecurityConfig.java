package com.alihassan.ssimp.config;

import com.alihassan.ssimp.model.User;
import com.alihassan.ssimp.repository.UserRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

@Configuration
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, UserRepository userRepository)
            throws Exception {

        http
            .authorizeHttpRequests(authorize -> authorize
                .requestMatchers(
                    "/login",
                    "/login/**",
                    "/register",
                    "/error",
                    "/css/**",
                    "/js/**"
                ).permitAll()
                .requestMatchers("/admin/**").access(activeRole(userRepository, User.Role.ADMIN))
                .requestMatchers("/agent/**").access(activeRole(userRepository, User.Role.AGENT))
                .requestMatchers("/user/**").access(activeRole(userRepository, User.Role.USER))
                .anyRequest().authenticated()
            )
            .formLogin(form -> form
                .loginPage("/login")
                .loginProcessingUrl("/login")
                .defaultSuccessUrl("/", true)
                .failureHandler((request, response, exception) -> {
                    String area = request.getParameter("loginArea");
                    if (!"agent".equals(area) && !"admin".equals(area)) {
                        area = "user";
                    }
                    response.sendRedirect(request.getContextPath()
                            + "/login/" + area + "?error");
                })
                .permitAll()
            )
            .exceptionHandling(exceptions -> exceptions
                .authenticationEntryPoint((request, response, exception) -> {
                    String path = request.getRequestURI()
                            .substring(request.getContextPath().length());
                    String loginPage = "/login";
                    if (path.startsWith("/agent/")) {
                        loginPage = "/login/agent";
                    } else if (path.startsWith("/user/")) {
                        loginPage = "/login/user";
                    } else if (path.startsWith("/admin/")) {
                        loginPage = "/login/admin";
                    }
                    response.sendRedirect(request.getContextPath() + loginPage);
                })
            )
            .logout(logout -> logout
                .logoutSuccessUrl("/login?logout")
                .permitAll()
            );

        return http.build();
    }

    private AuthorizationManager<RequestAuthorizationContext> activeRole(
            UserRepository userRepository, User.Role role) {
        return (authentication, context) -> {
            var signedIn = authentication.get();
            boolean allowed = signedIn != null && signedIn.isAuthenticated()
                    && signedIn.getAuthorities().stream().anyMatch(authority ->
                            authority.getAuthority().equals("ROLE_" + role.name()))
                    && userRepository.findByEmail(signedIn.getName())
                            .filter(User::isActive)
                            .filter(account -> account.getRole() == role)
                            .isPresent();
            return new AuthorizationDecision(allowed);
        };
    }
}
