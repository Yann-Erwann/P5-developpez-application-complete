package com.openclassrooms.mddapi.identity.internal;

import java.time.Clock;
import java.time.Duration;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Ticker;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.autoconfigure.security.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.util.matcher.AndRequestMatcher;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.session.web.http.DefaultCookieSerializer;

@Configuration(proxyBeanMethods = false)
class SessionSecurity {
    @Bean
    PasswordEncoder passwordEncoder() {
        return Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    }

    @Bean
    Clock sessionClock() {
        return Clock.systemUTC();
    }

    @Bean
    RequestBudget registrationAttempts() {
        return new RequestBudget(Ticker.systemTicker(), 10, 60);
    }

    @Bean
    CookieSerializer cookieSerializer() {
        var cookie = new DefaultCookieSerializer();
        cookie.setCookiePath("/");
        cookie.setUseSecureCookie(true);
        cookie.setUseHttpOnlyCookie(true);
        cookie.setSameSite("Lax");
        cookie.setCookieMaxAge(Math.toIntExact(SessionLifetime.MAXIMUM.toSeconds()));
        return cookie;
    }

    @Bean
    SecurityContextLogoutHandler logoutHandler() {
        return new SecurityContextLogoutHandler();
    }

    @Bean
    @Order(1)
    SecurityFilterChain probeSecurity(HttpSecurity http) throws Exception {
        return http.securityMatcher("/actuator", "/actuator/**")
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            // Writes are denied below. A rejected probe must not allocate a JDBC session for a CSRF token.
            .csrf(csrf -> csrf.ignoringRequestMatchers("/actuator", "/actuator/**"))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.GET, "/actuator/health/liveness", "/actuator/health/readiness").permitAll()
                .requestMatchers(new AndRequestMatcher(EndpointRequest.to("prometheus"),
                    request -> HttpMethod.GET.matches(request.getMethod()))).permitAll()
                .anyRequest().denyAll())
            .build();
    }

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, AccountDetailsService accounts, PasswordEncoder encoder,
            ObjectMapper json, Clock clock, AccountRepository repository, SecurityContextLogoutHandler logout,
            @Value("${spring.session.timeout}") Duration authenticatedIdleTimeout) throws Exception {
        var provider = new DaoAuthenticationProvider(accounts);
        provider.setPasswordEncoder(encoder);
        var problems = new ApiProblems(json);
        var login = new JsonLoginFilter(new ProviderManager(provider), json, problems, new RequestBudget(Ticker.systemTicker(), 10, 60));
        var csrf = new HttpSessionCsrfTokenRepository();
        var contexts = new HttpSessionSecurityContextRepository();
        var lifetime = new SessionLifetime(clock, repository, logout);
        login.setSecurityContextRepository(contexts);
        login.setSessionAuthenticationStrategy(new CompositeSessionAuthenticationStrategy(List.of(
                new ChangeSessionIdAuthenticationStrategy(), new CsrfAuthenticationStrategy(csrf))));
        login.setAuthenticationSuccessHandler((request, response, authentication) -> {
            var session = request.getSession();
            session.setMaxInactiveInterval(Math.toIntExact(authenticatedIdleTimeout.toSeconds()));
            lifetime.start(session);
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
        });
        login.setAuthenticationFailureHandler((request, response, exception) -> problems.write(response,
                exception instanceof AuthenticationServiceException ? HttpStatus.SERVICE_UNAVAILABLE : HttpStatus.UNAUTHORIZED));

        return http.securityContext(context -> context.securityContextRepository(contexts))
            .csrf(config -> config.csrfTokenRepository(csrf).csrfTokenRequestHandler(new HeaderCsrfTokenHandler()))
            .requestCache(cache -> cache.disable())
            .logout(config -> config.disable())
            .authorizeHttpRequests(auth -> auth
                .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                .requestMatchers(HttpMethod.GET, "/api/csrf").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/users").permitAll()
                .anyRequest().authenticated())
            .exceptionHandling(errors -> errors
                .authenticationEntryPoint((request, response, cause) -> problems.write(response, HttpStatus.UNAUTHORIZED))
                .accessDeniedHandler((request, response, cause) -> problems.write(response, HttpStatus.FORBIDDEN)))
            .addFilterBefore(new AnonymousSessionFilter(new RequestBudget(Ticker.systemTicker(), 120, 600), problems),
                    CsrfFilter.class)
            .addFilterAfter(lifetime, SecurityContextHolderFilter.class)
            .addFilterAt(login, UsernamePasswordAuthenticationFilter.class)
            .build();
    }
}
