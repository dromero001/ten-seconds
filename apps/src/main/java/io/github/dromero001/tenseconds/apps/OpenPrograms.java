package io.github.dromero001.tenseconds.apps;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;

/**
 * For the programs no customer talks to. They do not ask who is calling, except for the demonstration's controls and the fraud
 * check's questions, which need the secret the banks know: see the known limits in the design.
 */
@Configuration(proxyBeanMethods = false)
public class OpenPrograms {

    @Bean
    SecurityFilterChain everybody(HttpSecurity http) throws Exception {
        return http.csrf(AbstractHttpConfigurer::disable).authorizeHttpRequests(r -> r.anyRequest().permitAll()).build();
    }

    @Bean
    DemoControls demoControls(@Value("${controls.secret}") String secret) {
        return new DemoControls(secret);
    }
}
