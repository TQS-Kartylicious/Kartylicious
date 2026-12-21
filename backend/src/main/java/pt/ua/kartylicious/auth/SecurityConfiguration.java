package pt.ua.kartylicious.auth;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import pt.ua.kartylicious.registration.port.UserAccountRepository;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfiguration {

  private final UserAccountRepository userAccountRepository;

  public SecurityConfiguration(UserAccountRepository userAccountRepository) {
    this.userAccountRepository = userAccountRepository;
  }

  @Bean
  @Order(1)
  @ConditionalOnProperty(name = "monitoring.scrape.enabled", havingValue = "true")
  SecurityFilterChain prometheusSecurityFilterChain(
      HttpSecurity http,
      @Value("${monitoring.scrape.username}") String username,
      @Value("${monitoring.scrape.password}") String password)
      throws Exception {
    var monitoringUser =
        User.withUsername(username)
            .password("{noop}" + password)
            .roles("PROMETHEUS")
            .build();
    var userDetailsService = new InMemoryUserDetailsManager(monitoringUser);
    http.securityMatcher("/actuator/prometheus")
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .userDetailsService(userDetailsService)
        .authorizeHttpRequests(authorize -> authorize.anyRequest().authenticated())
        .httpBasic(Customizer.withDefaults());
    return http.build();
  }

  @Bean
  @Order(2)
  SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
    Converter<Jwt, ? extends AbstractAuthenticationToken> jwtAuthenticationConverter =
        jwt -> {
          try {
            var account =
                userAccountRepository
                    .findById(UUID.fromString(jwt.getSubject()))
                    .orElseThrow(
                        () -> new InvalidBearerTokenException("Authentication required"));
            if (!account.active()) {
              throw new InvalidBearerTokenException("Authentication required");
            }
            return new JwtAuthenticationToken(
                jwt,
                java.util.List.of(
                    new SimpleGrantedAuthority("ROLE_" + account.role().name())),
                account.username());
          } catch (IllegalArgumentException exception) {
            throw new InvalidBearerTokenException("Authentication required", exception);
          }
        };

    http.csrf(csrf -> csrf.disable()) // NOSONAR - Stateless bearer auth is not cookie/session based.
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .formLogin(form -> form.disable())
        .httpBasic(basic -> basic.disable())
        .authorizeHttpRequests(
            authorize ->
                authorize
                    .requestMatchers(
                        "/api/registration",
                        "/api/auth/login",
                        "/actuator/health",
                        "/actuator/prometheus",
                        "/swagger-ui.html",
                        "/swagger-ui/**",
                        "/v3/api-docs",
                        "/v3/api-docs/**")
                    .permitAll()
                    .requestMatchers("/api/admin/**")
                    .hasRole("ADMIN")
                    .anyRequest()
                    .authenticated())
        .oauth2ResourceServer(
            resource ->
                resource
                    .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter))
                    .authenticationEntryPoint(
                        (request, response, exception) -> {
                          response.setStatus(401);
                          response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                          response
                              .getWriter()
                              .write("{\"message\":\"Authentication required\"}");
                        }))
        .exceptionHandling(
            exceptions ->
                exceptions.accessDeniedHandler(
                    (request, response, exception) -> {
                      response.setStatus(403);
                      response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                      response.getWriter().write("{\"message\":\"Access denied\"}");
                    }));

    return http.build();
  }
}
