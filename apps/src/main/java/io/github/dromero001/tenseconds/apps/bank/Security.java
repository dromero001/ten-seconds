package io.github.dromero001.tenseconds.apps.bank;

import io.github.dromero001.tenseconds.apps.bank.People.Role;
import io.github.dromero001.tenseconds.postgres.Database;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;

/** Who may ask for what. A session cookie the page cannot read, and a token that only the page can. */
@Configuration(proxyBeanMethods = false)
class Security {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    People people(Database database, PasswordEncoder passwords) {
        return new People(database, passwords);
    }

    @Bean
    UserDetailsService userDetails(People people) {
        return username -> people.find(username).map(p -> User.withUsername(p.username()).password(p.passwordHash())
                .roles(p.role().name()).build()).orElseThrow(() -> new UsernameNotFoundException("nobody"));
    }

    @Bean
    AuthenticationManager authenticationManager(UserDetailsService users, PasswordEncoder passwords) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(users);
        provider.setPasswordEncoder(passwords);
        return new ProviderManager(provider);
    }

    @Bean
    SecurityContextRepository sessions() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    CsrfTokenRepository csrfTokens() {
        return new HttpSessionCsrfTokenRepository();
    }

    @Bean
    OneTimeCodes oneTimeCodes(Clock clock) {
        return new OneTimeCodes(clock);
    }

    @Bean
    SignInAttempts signInAttempts(Clock clock) {
        return new SignInAttempts(clock);
    }

    @Bean
    SignIns signIns(Database database) {
        return new SignIns(database);
    }

    @Bean
    SecurityFilterChain rules(HttpSecurity http, SecurityContextRepository sessions, CsrfTokenRepository csrf) throws Exception {
        // the page talks to its own bank and to nobody else
        String policy = "default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self' data:; base-uri 'self'; form-action 'none'; "
                + "frame-ancestors 'none'; connect-src 'self'";
        return http
                .authorizeHttpRequests(r -> r
                        .requestMatchers("/interbank/**", "/api/session", "/api/bank").permitAll()
                        .requestMatchers("/api/operations/**").hasRole(Role.OPERATOR.name())
                        .requestMatchers("/api/**").hasRole(Role.CUSTOMER.name())
                        .anyRequest().permitAll())
                .csrf(c -> c.csrfTokenRepository(csrf).ignoringRequestMatchers("/interbank/**"))
                .securityContext(c -> c.securityContextRepository(sessions))
                .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .headers(h -> h.contentSecurityPolicy(p -> p.policyDirectives(policy)))
                .requestCache(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .build();
    }
}
