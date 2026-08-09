package com.kenkwok.architect.example.configuration

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.web.SecurityFilterChain

@Configuration
class SecurityConfiguration {
	@Bean
	fun securityFilterChain(http: HttpSecurity): SecurityFilterChain {
		http.authorizeHttpRequests { requests ->
			requests
				.requestMatchers("/actuator/health", "/actuator/info")
				.permitAll()
				.anyRequest()
				.hasAuthority("SCOPE_ticket.write")
		}
		http.oauth2ResourceServer { resourceServer -> resourceServer.jwt { } }
		http.csrf { csrf -> csrf.disable() }
		return http.build()
	}
}
