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

/** Assemble la sécurité de l’API MDD et la chaîne dédiée aux sondes et à la collecte interne. */
@Configuration(proxyBeanMethods = false)
class SessionSecurity {
    /** Configuration instanciée par Spring pour assembler les deux chaînes HTTP. */
    SessionSecurity() {}

    /**
     * Choisit le hachage utilisé par l’inscription, la connexion et le changement de mot de passe.
     * @return encodeur Argon2
     */
    @Bean
    PasswordEncoder passwordEncoder() {
        return Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    }

    /**
     * Fournit l’horloge des échéances absolues de session.
     * @return horloge UTC
     */
    @Bean
    Clock sessionClock() {
        return Clock.systemUTC();
    }

    /**
     * Attribue à l’inscription un budget distinct de celui de la connexion.
     * @return quotas par session et par adresse du pair sur une fenêtre de cinq minutes
     */
    @Bean
    RequestBudget registrationAttempts() {
        return new RequestBudget(Ticker.systemTicker(), 10, 60);
    }

    /**
     * Configure le cookie persistant de session pour les échanges HTTPS sur la même origine.
     * @return sérialiseur appliquant les attributs Secure, HttpOnly et SameSite=Lax
     */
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

    /**
     * Fournit le gestionnaire commun à la déconnexion, à l’expiration et à la révocation.
     * @return gestionnaire d’invalidation de la session et du contexte de sécurité
     */
    @Bean
    SecurityContextLogoutHandler logoutHandler() {
        return new SecurityContextLogoutHandler();
    }

    /**
     * Autorise la lecture anonyme des sondes de santé et du point de collecte Prometheus lorsqu’il est activé.
     * @param http constructeur de la chaîne dédiée à Actuator
     * @return chaîne sans session pour les routes d’exploitation
     * @throws Exception si Spring ne peut pas construire la chaîne
     */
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
                    request -> HttpMethod.GET.name().equals(request.getMethod()))).permitAll()
                .anyRequest().denyAll())
            .build();
    }

    /**
     * Assemble l’authentification JSON, la protection CSRF et les contrôles de durée de la session.
     * @param http constructeur de la chaîne de sécurité de l’API
     * @param accounts adaptateur de recherche des identifiants de connexion
     * @param encoder vérificateur des mots de passe
     * @param json convertisseur des formulaires et des réponses d’erreur
     * @param clock horloge utilisée pour dater la connexion
     * @param repository dépôt consulté pour détecter les identifiants révoqués
     * @param logout gestionnaire de fermeture des sessions
     * @param authenticatedIdleTimeout durée d’inactivité autorisée après connexion
     * @return chaîne HTTP appliquée aux routes applicatives
     * @throws Exception si Spring ne peut pas construire la chaîne
     */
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
