package org.merra.config;

import java.util.Arrays;

import org.aopalliance.intercept.MethodInvocation;
import org.merra.enums.OrganizationRole;
import org.merra.security.OrganizationPrivilege;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.expression.method.DefaultMethodSecurityExpressionHandler;
import org.springframework.security.access.expression.method.MethodSecurityExpressionHandler;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.access.hierarchicalroles.RoleHierarchyImpl;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.authorization.DefaultAuthorizationManagerFactory;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.data.repository.query.SecurityEvaluationContextExtension;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity(securedEnabled = true, jsr250Enabled = true)
public class SecurityConfig {

    @Value("${app.frontend.url}")
    private String frontendUrl;

    private final AuthEntrypointJwt unAuthorizedHandler;
    private final CustomUserDetailsService customUserDetailsService;
    private final TokenFilter tokenFilter;
    private final OrganizationSecurityFilter organizationSecurityFilter;

    public SecurityConfig(
            AuthEntrypointJwt unAuthorizedHandler,
            TokenFilter tokenFilter,
            OrganizationSecurityFilter organizationSecurityFilter,
            CustomUserDetailsService customUserDetailsService) {
        this.unAuthorizedHandler = unAuthorizedHandler;
        this.customUserDetailsService = customUserDetailsService;
        this.tokenFilter = tokenFilter;
        this.organizationSecurityFilter = organizationSecurityFilter;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration builder) throws Exception {
        return builder.getAuthenticationManager();
    }

    @Bean
    public AuthenticationProvider authenticationProvider() {
        DaoAuthenticationProvider authProvider = new DaoAuthenticationProvider(customUserDetailsService);
        /* Tell AuthenticationProvider which UserDetailService to use */
        /*
         * Fetch information about the user
         * Provide a password on encoder
         */
        authProvider.setPasswordEncoder(passwordEncoder());
        return authProvider;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /*
     * This bean is used for method level security expressions.
     */
    @Bean
    public SecurityEvaluationContextExtension securityEvaluationContextExtension() {
        return new SecurityEvaluationContextExtension();
    }

    /*
     * The typical reason to do this is to keep the filter as a Spring-managed bean
     * (so it can be injected or referenced) but avoid double-registration: the
     * filter can
     * instead be inserted explicitly into the Spring Security filter chain
     * (for example via addFilterBefore/addFilterAfter), giving precise control over
     * ordering and execution context.
     * Gotchas: disabling registration means the servlet container won’t run the
     * filter unless it’s
     * manually added elsewhere; ensure the TempTokenFilter bean is still injected
     * into your Security
     * configuration and added to the Security filter chain, otherwise it will never
     * execute.
     */
    @Bean
    public FilterRegistrationBean<TokenFilter> registrationMain(TokenFilter filter) {
        FilterRegistrationBean<TokenFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public FilterRegistrationBean<OrganizationSecurityFilter> registrationOrganizationSecurityFilter(
            OrganizationSecurityFilter filter) {
        FilterRegistrationBean<OrganizationSecurityFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public static RoleHierarchy roleHierarchy() {
        return RoleHierarchyImpl.withRolePrefix("")
                .role(OrganizationRole.ADMINISTRATOR.toAuthority()).implies(
                        OrganizationRole.STANDARD.toAuthority(),
                        OrganizationPrivilege.ORG_SETTINGS_WRITE,
                        OrganizationPrivilege.ORG_MEMBERS_MANAGE,
                        OrganizationPrivilege.ORG_INVITATIONS_MANAGE,
                        OrganizationPrivilege.ORG_NETWORK_KEY_MANAGE)
                .role(OrganizationRole.STANDARD.toAuthority()).implies(
                        OrganizationRole.SALES_AND_PURCHASES.toAuthority(),
                        OrganizationPrivilege.ORG_INVOICE_REMINDERS_READ,
                        OrganizationPrivilege.ORG_INVOICE_REMINDERS_MANAGE,
                        OrganizationPrivilege.ORG_LINE_ITEMS_MANAGE,
                        OrganizationPrivilege.ACCOUNT_WRITE,
                        OrganizationPrivilege.CONTACT_WRITE,
                        OrganizationPrivilege.JOURNAL_WRITE)
                .role(OrganizationRole.SALES_AND_PURCHASES.toAuthority()).implies(
                        OrganizationRole.SALES.toAuthority(),
                        OrganizationRole.PURCHASES.toAuthority(),
                        OrganizationRole.DRAFT_SALES_AND_PURCHASES.toAuthority())
                .role(OrganizationRole.SALES.toAuthority()).implies(
                        OrganizationRole.VIEWER.toAuthority(),
                        OrganizationPrivilege.SALES_DRAFT,
                        OrganizationPrivilege.SALES_APPROVE,
                        OrganizationPrivilege.SALES_VOID,
                        OrganizationPrivilege.SALES_DELETE,
                        OrganizationPrivilege.CONTACT_CUSTOMER_WRITE)
                .role(OrganizationRole.PURCHASES.toAuthority()).implies(
                        OrganizationRole.VIEWER.toAuthority(),
                        OrganizationPrivilege.PURCHASES_DRAFT,
                        OrganizationPrivilege.PURCHASES_APPROVE,
                        OrganizationPrivilege.PURCHASES_VOID,
                        OrganizationPrivilege.PURCHASES_DELETE,
                        OrganizationPrivilege.CONTACT_SUPPLIER_WRITE)
                .role(OrganizationRole.DRAFT_SALES_AND_PURCHASES.toAuthority()).implies(
                        OrganizationRole.VIEWER.toAuthority(),
                        OrganizationPrivilege.SALES_DRAFT,
                        OrganizationPrivilege.PURCHASES_DRAFT)
                .role(OrganizationRole.VIEWER.toAuthority()).implies(
                        OrganizationPrivilege.ROLE_IDLE,
                        OrganizationPrivilege.ORG_READ,
                        OrganizationPrivilege.ORG_LINE_ITEMS_READ,
                        OrganizationPrivilege.ACCOUNT_READ,
                        OrganizationPrivilege.CONTACT_READ,
                        OrganizationPrivilege.SALES_READ,
                        OrganizationPrivilege.PURCHASES_READ,
                        OrganizationPrivilege.JOURNAL_READ,
                        OrganizationPrivilege.TAX_READ)
                .role(OrganizationPrivilege.ROLE_USER).implies(
                        OrganizationPrivilege.ROLE_IDLE)
                .build();
    }

    @Bean
    public static MethodSecurityExpressionHandler methodSecurityExpressionHandler(RoleHierarchy roleHierarchy) {
        DefaultAuthorizationManagerFactory<MethodInvocation> authorizationManagerFactory = new DefaultAuthorizationManagerFactory<>();
        authorizationManagerFactory.setRoleHierarchy(roleHierarchy);

        DefaultMethodSecurityExpressionHandler expressionHandler = new DefaultMethodSecurityExpressionHandler();
        expressionHandler.setAuthorizationManagerFactory(authorizationManagerFactory);
        return expressionHandler;
    }

    @Bean
    public UrlBasedCorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(Arrays.asList(frontendUrl));
        configuration.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(Arrays.asList("*"));
        configuration.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    /**
     * This security filter chain method is used for the apis.
     * 
     * @param http - accepts {@linkplain HttpSecurity} object.
     * @return - {@linkplain SecurityFilterChain} object.
     * @throws Exception
     */
    @Bean
    public SecurityFilterChain apiFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(customizer -> customizer
                        /*
                         * Allows all HTTP OPTIONS requests to any path without authentication.
                         * This is important for CORS preflight requests, which browsers send before
                         * actual API calls.
                         */
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(
                                "/",
                                "/error",
                                "/api/main/utilities/**",
                                "/actuator/**",
                                "/api/auth/**",
                                "/api/tokens/**",
                                "/api/business/organization/invitation/verify",
                                "/api/business/organization/invitation/register-and-accept",
                                "/swagger-ui/**",
                                "/api-docs/**",
                                "/v3/api-docs/**")
                        .permitAll()
                        .requestMatchers(
                                "/api/metadata/**",
                                "/api/account/user/**",
                                "/api/organization/affiliations/**",
                                "/api/business/organization/user/**",
                                "/api/notifications/**")
                        .hasRole("IDLE")
                        .requestMatchers(HttpMethod.POST,
                                "/api/business/organization/new",
                                "/api/business/organization/select/**",
                                "/api/business/organization/invitation/accept")
                        .hasRole("IDLE")
                        .requestMatchers(HttpMethod.GET,
                                "/api/business/organization/nameCheck")
                        .hasRole("IDLE")
                        .requestMatchers("/api/business/**")
                        .hasRole(OrganizationRole.VIEWER.name())
                        .anyRequest().authenticated())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(customizer -> customizer
                        .authenticationEntryPoint(unAuthorizedHandler)
                        .accessDeniedHandler((request, response, ex) -> {
                            response.setStatus(HttpStatus.FORBIDDEN.value());
                            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                            response.getWriter().write("{\"success\":false,\"message\":\"Access denied\"}");
                        }))
                .authenticationProvider(authenticationProvider())
                .addFilterBefore(tokenFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterAfter(organizationSecurityFilter, TokenFilter.class);
        return http.build();
    }

}
