package za.co.tms.jwt;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.servlet.handler.HandlerMappingIntrospector;

import jakarta.servlet.http.HttpServletResponse;
import za.co.tms.service.AppUserService;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class JwtSecurityConfig {

    private final JwtAuthenticationFilter authenticationFilter;
    private final AppUserService appUserService;

    @Autowired
    public JwtSecurityConfig(JwtAuthenticationFilter authenticationFilter, @Lazy AppUserService appUserService) {
        this.authenticationFilter = authenticationFilter;
        this.appUserService = appUserService;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity httpSecurity, HandlerMappingIntrospector introspector) throws Exception {

        httpSecurity
            .cors(cors -> {})
            .csrf(csrf -> csrf.disable())
            .securityContext(context -> context.requireExplicitSave(false))
            .authorizeHttpRequests(auth -> auth
                // Public endpoints
                .requestMatchers("/auth/welcome", "/auth/register", "/auth/addNewUser", "/auth/generateToken").permitAll()
                .requestMatchers("/contact-us/**").permitAll()
                .requestMatchers("/tenants/**").permitAll()
                .requestMatchers("/api/gallery/active", "/api/gallery/image/**").permitAll()
                .requestMatchers("/api/advertised-units/**").permitAll()
                .requestMatchers("/faqs/**").permitAll()
 .requestMatchers("/api/testimonials/active").permitAll()
                .requestMatchers("/swagger-ui/**", "/v3/api-docs/**").permitAll()
                .requestMatchers("/actuator/**").permitAll()
                .requestMatchers("/house-rules/current/download", "/house-rules/*/download").permitAll()
                // Role-based access
                .requestMatchers("/auth/user/profile/avatar/**").permitAll()
                // Payments: a logged-in tenant may only read their OWN payments and rent status.
                // Everything else (record, delete, mark-paid/failed, resend-confirmation, all/tenant
                // lookups) is administrative and restricted to ADMIN. The more specific tenant
                // matchers MUST precede the broad admin lock below.
                .requestMatchers("/api/payments/my-payments", "/api/payments/my-rent-status")
                    .hasAnyAuthority("ROLE_ADMIN", "ROLE_TENANT")
                .requestMatchers("/api/payments/**").hasAuthority("ROLE_ADMIN")
                // Expenses and profit figures are administrative only.
                .requestMatchers("/api/expenses/**").hasAuthority("ROLE_ADMIN")
                .requestMatchers("/auth/user/**").hasAnyAuthority("ROLE_ADMIN", "ROLE_USER", "ROLE_TENANT", "ROLE_CARETAKER")
                .requestMatchers("/auth/admin/**").hasAuthority("ROLE_ADMIN")
                .anyRequest().authenticated()
            )
            // A request that reaches a protected endpoint without a valid authentication (no token,
            // or an expired/invalid one that JwtAuthenticationFilter could not decode) must get 401,
            // not Spring's default 403. The front end treats 401 as "session expired" and sends the
            // user to the login page; 403 is kept for authenticated users lacking permission.
            .exceptionHandling(ex -> ex.authenticationEntryPoint((request, response, authException) -> {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType("application/json");
                response.getWriter().write("{\"error\":\"Authentication required or session expired.\"}");
            }))
            .sessionManagement(sess -> sess
                .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
            )
            .authenticationProvider(authenticationProvider())
            .addFilterBefore(authenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return httpSecurity.build();
    }

    @Bean
    public AuthenticationProvider authenticationProvider() {
        var authenticationProvider = new DaoAuthenticationProvider();
        authenticationProvider.setUserDetailsService(appUserService);
        authenticationProvider.setPasswordEncoder(passwordEncoder());
        return authenticationProvider;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public BCryptPasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
